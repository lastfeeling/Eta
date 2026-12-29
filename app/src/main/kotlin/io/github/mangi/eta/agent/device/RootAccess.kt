package io.github.mangi.eta.agent.device

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import io.github.mangi.eta.core.AndroidAgentLogger
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull

internal enum class RootAccessStatus { UNKNOWN, UNAVAILABLE, NOT_GRANTED, GRANTED, DENIED, TIMED_OUT }

internal data class RootAccessState(
    val status: RootAccessStatus = RootAccessStatus.UNKNOWN,
    val suPresent: Boolean = false,
    val isChecking: Boolean = false,
) {
    val isGranted: Boolean get() = status == RootAccessStatus.GRANTED
}

/** Root 探测归 App 进程所有；读取能力不会执行 su 或弹出授权。 */
internal object RootAccess {
    private const val PREFERENCES = "eta_root_access"
    private const val AUTOMATIC_REQUEST_ATTEMPTED = "automatic_request_attempted"
    private const val LAST_GRANTED = "last_granted"
    private const val RETRY_COOLDOWN_MS = 5_000L
    private val DEFAULT_SU_PREFIX = listOf("su", "-mm", "-c")
    private val EXTRA_SU_PATHS = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/debug_ramdisk/su",
        "/su/bin/su",
        "/vendor/bin/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su",
        "/data/adb/magisk/su",
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutableState = MutableStateFlow(RootAccessState())
    val state: StateFlow<RootAccessState> = mutableState.asStateFlow()
    val isGranted: Boolean get() = mutableState.value.isGranted
    private var preferences: SharedPreferences? = null
    private var probeJob: Job? = null

    @Volatile
    private var activeSuPrefix: List<String> = DEFAULT_SU_PREFIX

    @Volatile
    private var lastAutoRetryAtElapsedMs: Long = 0L

    fun initialize(context: Context) {
        synchronized(this) {
            if (preferences != null) return
            preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        }
        refresh(context)
    }

    /** 首次发现 su 或临时 Root 激活时自动请求一次；拒绝后只有显式 request 才会再次申请。 */
    fun refresh(context: Context): Job = startProbe(context, explicit = false)

    fun request(context: Context): Job = startProbe(context, explicit = true)

    /**
     * 统一构造进入全局 mount namespace 的 su 参数序列（默认 `-mm` 置于 `-c` 之前）。
     * 若当前设备临时 Root / su 仅支持 `-M` 或普通 `-c`（或位于非常规路径），探测成功后自动切换为已验证前缀。
     */
    fun command(script: String): List<String> = activeSuPrefix + script

    fun processBuilder(script: String): ProcessBuilder = ProcessBuilder(command(script))

    /**
     * 工具或 Runtime 启动阶段等待探测完成；若此前已授过权（last_granted=true）或运行期间新激活了临时 Root
     * 但本次探测处于临时失败态，在冷却时间后自动复检一次，避免整次进程周期失灵。
     */
    fun awaitOrRetryIfPreviouslyGranted(context: Context, maxWaitMs: Long = 3_000L) {
        if (isGranted) return
        val prefs = preferences ?: context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .also { preferences = it }
        val activeJob = synchronized(this) {
            val currentJob = probeJob?.takeIf { it.isActive }
            if (currentJob != null) {
                currentJob
            } else {
                val status = mutableState.value.status
                val wasGranted = prefs.getBoolean(LAST_GRANTED, false)
                val now = SystemClock.elapsedRealtime()
                val elapsed = now - lastAutoRetryAtElapsedMs
                val newlyAvailableTempRoot = status == RootAccessStatus.UNAVAILABLE &&
                    !prefs.getBoolean(AUTOMATIC_REQUEST_ATTEMPTED, false) &&
                    elapsed >= RETRY_COOLDOWN_MS &&
                    suExists()
                if (shouldAutoRetryOnUse(status, wasGranted, elapsed) || newlyAvailableTempRoot) {
                    lastAutoRetryAtElapsedMs = now
                    startProbe(context, explicit = false)
                } else {
                    null
                }
            }
        }
        if (activeJob != null) {
            runBlocking {
                withTimeoutOrNull(maxWaitMs.coerceAtLeast(200L)) {
                    activeJob.join()
                }
            }
        }
    }

    /** 仅由执行器确认 su 拒绝后调用；普通命令失败不代表授权被撤销。 */
    fun markDenied() {
        preferences?.edit()?.putBoolean(LAST_GRANTED, false)?.apply()
        mutableState.value = mutableState.value.copy(status = RootAccessStatus.DENIED)
    }

    private fun startProbe(context: Context, explicit: Boolean): Job = synchronized(this) {
        probeJob?.takeIf { it.isActive }?.let { return@synchronized it }
        val prefs = preferences ?: context.applicationContext
            .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .also { preferences = it }
        mutableState.value = mutableState.value.copy(isChecking = true)
        scope.launch {
            try {
                val attempted = prefs.getBoolean(AUTOMATIC_REQUEST_ATTEMPTED, false)
                val wasGranted = prefs.getBoolean(LAST_GRANTED, false)
                val discoveredPaths = discoverExecutableSuPaths()
                val present = discoveredPaths.isNotEmpty()
                // KernelSU / SukiSU / APatch 临时 Root 可能对 stat() 隐藏 su 文件而仅拦截 execve("su")；
                // 因此在首次自动探测、显式申请或历史已授权时均直接尝试执行 su，而非被 File.isFile 拦截。
                if (!shouldRequestRoot(explicit, attempted, wasGranted)) {
                    mutableState.value = mutableState.value.copy(
                        status = if (mutableState.value.status == RootAccessStatus.UNKNOWN) {
                            if (present) RootAccessStatus.NOT_GRANTED else RootAccessStatus.UNAVAILABLE
                        } else {
                            mutableState.value.status
                        },
                        suPresent = present,
                    )
                    return@launch
                }
                // 先记住尝试，进程在授权弹窗期间退出也不会在下次启动再次打扰用户。
                if (!prefs.edit().putBoolean(AUTOMATIC_REQUEST_ATTEMPTED, true).commit()) {
                    mutableState.value = RootAccessState(RootAccessStatus.NOT_GRANTED, suPresent = present)
                    AndroidAgentLogger.warn("Root access probe outcome=preferences_unavailable")
                    return@launch
                }
                val (result, workingPrefix) = probeWithFallbackPrefixes(discoveredPaths)
                if (workingPrefix != null) {
                    activeSuPrefix = workingPrefix
                }
                val (status, nextLastGranted) = classifyRootProbeOutcome(
                    wasGranted = wasGranted,
                    result = result,
                )
                // 未找到任何可用 su（例如设备尚未激活临时 Root）属于环境不可用，而非用户拒绝；
                // 清除 attempted 标记，便于用户后续激活临时 Root 回到应用时自动识别，不再锁死。
                if (status == RootAccessStatus.UNAVAILABLE && !wasGranted && !present) {
                    prefs.edit().putBoolean(AUTOMATIC_REQUEST_ATTEMPTED, false).apply()
                }
                if (nextLastGranted != wasGranted) {
                    prefs.edit().putBoolean(LAST_GRANTED, nextLastGranted).apply()
                }
                if (status != RootAccessStatus.GRANTED) {
                    AndroidAgentLogger.warn(
                        "Root access probe outcome=${status.name.lowercase()} " +
                            "suPresent=$present exit=${result.exitCode} err=${result.errorCode.ifBlank { "none" }}",
                    )
                } else {
                    AndroidAgentLogger.info(
                        "Root access probe outcome=granted prefix=${activeSuPrefix.joinToString(" ")}",
                    )
                }
                mutableState.value = RootAccessState(
                    status = status,
                    suPresent = present || status == RootAccessStatus.GRANTED || status == RootAccessStatus.DENIED,
                )
            } finally {
                mutableState.value = mutableState.value.copy(isChecking = false)
            }
        }.also { probeJob = it }
    }

    private suspend fun probeWithFallbackPrefixes(
        discoveredPaths: List<String>,
    ): Pair<BoundedRootCommandExecutor.Result, List<String>?> {
        val prefixes = buildProbeSuPrefixes(
            currentPrefix = activeSuPrefix,
            discoveredPaths = discoveredPaths,
        )
        var lastResult = BoundedRootCommandExecutor.Result.failed("ROOT_UNAVAILABLE")
        for (prefix in prefixes) {
            val result = runInterruptible {
                BoundedRootCommandExecutor(
                    logger = AndroidAgentLogger,
                    rootAvailable = { true },
                    onRootDenied = {},
                    processStarter = { script ->
                        ProcessBuilder(prefix + script)
                            .redirectErrorStream(false)
                            .start()
                    },
                ).use {
                    it.execute("id -u", timeoutMillis = 30_000L, maxOutputBytes = 256)
                }
            }
            if (result.ok && result.stdout.trim() == "0") {
                return result to prefix
            }
            lastResult = result
            if (!shouldFallbackToNextSuPrefix(result)) {
                return result to null
            }
        }
        return lastResult to null
    }

    private fun discoverExecutableSuPaths(): List<String> {
        val pathDirs = System.getenv("PATH").orEmpty()
            .split(File.pathSeparatorChar)
            .filter(String::isNotBlank)
            .map { File(it, "su").absolutePath }
        return (pathDirs + EXTRA_SU_PATHS)
            .distinct()
            .filter { candidate ->
                runCatching { File(candidate).let { it.isFile && it.canExecute() } }.getOrDefault(false)
            }
    }

    private fun suExists(): Boolean = discoverExecutableSuPaths().isNotEmpty()
}

internal fun buildProbeSuPrefixes(
    currentPrefix: List<String> = listOf("su", "-mm", "-c"),
    discoveredPaths: List<String> = emptyList(),
): List<List<String>> {
    val ordered = linkedSetOf<List<String>>()
    if (currentPrefix.size >= 2) {
        ordered += currentPrefix
    }
    val binaries = buildList {
        add("su")
        discoveredPaths.forEach { path ->
            if (path.isNotBlank() && path != "su") add(path)
        }
    }.distinct()
    binaries.forEach { bin ->
        ordered += listOf(bin, "-mm", "-c")
        ordered += listOf(bin, "-M", "-c")
        ordered += listOf(bin, "-c")
    }
    return ordered.toList()
}

internal fun shouldFallbackToNextSuPrefix(result: BoundedRootCommandExecutor.Result): Boolean {
    if (result.ok && result.stdout.trim() == "0") return false
    if (result.timedOut) return false
    if (result.errorCode == "ROOT_UNAVAILABLE") return true
    if (result.rootGranted) return false
    val stderrLower = result.stderr.lowercase()
    val looksLikeFlagError = stderrLower.contains("invalid option") ||
        stderrLower.contains("unknown option") ||
        stderrLower.contains("unrecognized") ||
        stderrLower.contains("illegal option") ||
        stderrLower.contains("bad option") ||
        stderrLower.contains("usage:")
    if (looksLikeFlagError) return true
    val looksLikePolicyDenial = stderrLower.contains("permission denied") ||
        stderrLower.contains("access denied") ||
        stderrLower.contains("not allowed") ||
        stderrLower.contains("rejected") ||
        stderrLower.contains("refused") ||
        stderrLower.contains("unauthorized")
    return !looksLikePolicyDenial
}

internal fun shouldRequestRoot(explicit: Boolean, attempted: Boolean, wasGranted: Boolean): Boolean =
    explicit || !attempted || wasGranted

internal fun shouldAutoRetryOnUse(
    status: RootAccessStatus,
    wasGranted: Boolean,
    elapsedSinceLastRetryMs: Long,
    cooldownMs: Long = 5_000L,
): Boolean = wasGranted &&
    status != RootAccessStatus.GRANTED &&
    status != RootAccessStatus.DENIED &&
    elapsedSinceLastRetryMs >= cooldownMs

internal fun classifyRootProbeOutcome(
    wasGranted: Boolean,
    result: BoundedRootCommandExecutor.Result,
): Pair<RootAccessStatus, Boolean> {
    val granted = result.ok && result.stdout.trim() == "0"
    if (granted) return RootAccessStatus.GRANTED to true
    val status = when {
        result.errorCode == "ROOT_UNAVAILABLE" -> RootAccessStatus.UNAVAILABLE
        result.timedOut -> RootAccessStatus.TIMED_OUT
        result.errorCode == "ROOT_INPUT_FAILED" || result.errorCode == "ROOT_OUTPUT_FAILED" -> RootAccessStatus.UNAVAILABLE
        result.rootGranted -> RootAccessStatus.UNAVAILABLE
        else -> RootAccessStatus.DENIED
    }
    // 临时不可用或超时不擦除历史授权，仅在确认被拒绝时清除 last_granted。
    val keepLastGranted = wasGranted && status != RootAccessStatus.DENIED
    return status to keepLastGranted
}
