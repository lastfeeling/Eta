package io.github.mangi.eta.agent.virtualdisplay

import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.view.Display
import android.view.Surface
import io.github.mangi.eta.agent.accessibility.AccessibilityProtectionProtocol
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.InvocationTargetException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.system.exitProcess
import org.json.JSONObject
import org.lsposed.hiddenapibypass.HiddenApiBypass

/**
 * 进程内 Surface 临时登记表。
 *
 * 当设备仅具 Root 而未挂载 system_server Hook 时，Eta 主进程将 ImageReader.surface
 * 以一次性随机 token 放入此表；特权子进程（UID 0 / 1000）通过受保护的 ContentProvider
 * 取出 Parcelable Surface 并在系统权限下创建受信任 VirtualDisplay。
 */
internal object VirtualDisplaySurfaceRegistry {
    private data class Entry(
        val surface: Surface,
        val createdAtMs: Long = System.currentTimeMillis(),
    )

    private val entries = ConcurrentHashMap<String, Entry>()
    private const val TOKEN_TTL_MS = 20_000L

    fun register(surface: Surface): String {
        pruneExpired()
        val token = UUID.randomUUID().toString()
        entries[token] = Entry(surface)
        return token
    }

    fun consume(token: String): Surface? {
        pruneExpired()
        val entry = entries.remove(token) ?: return null
        if (System.currentTimeMillis() - entry.createdAtMs > TOKEN_TTL_MS) return null
        return entry.surface.takeIf { it.isValid }
    }

    fun unregister(token: String) {
        entries.remove(token)
    }

    private fun pruneExpired() {
        val now = System.currentTimeMillis()
        entries.entries.removeIf { (_, entry) -> now - entry.createdAtMs > TOKEN_TTL_MS }
    }
}

/**
 * Root 特权虚拟屏桥接入口（由 app_process 启动）。
 *
 * 支持两种模式：
 * 1. action="hold_display"：通过 ContentProvider 取得 Eta 进程的 Surface，以系统身份创建
 *    TRUSTED VirtualDisplay，输出 ETA_VD_READY:<displayId> 后保持存活；stdin 断开即自动释放。
 * 2. action="move_to_main"：查找指定 displayId 或 packageName 的 RootTask 并调用
 *    IActivityTaskManager.moveRootTaskToDisplay 迁移至物理主屏（DEFAULT_DISPLAY）。
 */
internal object VirtualDisplayCommandMain {
    const val READY_PREFIX = "ETA_VD_READY:"
    const val RESULT_PREFIX = "ETA_VD_RESULT:"

    // 静态强引用持有 VirtualDisplay 与 Surface，防止 ART 局部栈帧优化在等待期间提前触发 GC finalize 销毁虚拟屏。
    @Volatile
    private var retainedVirtualDisplay: android.hardware.display.VirtualDisplay? = null

    @Volatile
    private var retainedSurface: Surface? = null

    private data class SurfaceAcquireResult(
        val surface: Surface? = null,
        val errorType: String = "",
        val detail: String = "",
    )

    private data class CreateDisplayResult(
        val display: android.hardware.display.VirtualDisplay? = null,
        val errorType: String = "",
        val detail: String = "",
    )

    @JvmStatic
    @Suppress("DEPRECATION")
    fun main(args: Array<String>) {
        try {
            val uid = Process.myUid()
            if (uid != Process.ROOT_UID && uid != Process.SYSTEM_UID) {
                println(
                    RESULT_PREFIX + JSONObject()
                        .put("ok", false)
                        .put("code", "ROOT_REQUIRED")
                        .put("uid", uid),
                )
                exitProcess(1)
            }
            exemptHiddenApis()
            if (Looper.getMainLooper() == null) Looper.prepareMainLooper()
            val reader = BufferedReader(InputStreamReader(System.`in`, Charsets.UTF_8))
            val firstLine = reader.readLine()?.trim().orEmpty()
            if (firstLine.isEmpty()) exitProcess(1)
            val request = JSONObject(firstLine)
            when (request.optString("action")) {
                "hold_display" -> holdVirtualDisplay(request, reader)
                "move_to_main" -> {
                    val result = moveTaskToMainDisplay(request)
                    println(RESULT_PREFIX + result.toString())
                    exitProcess(0)
                }
                else -> {
                    println(RESULT_PREFIX + JSONObject().put("ok", false).put("code", "UNKNOWN_ACTION"))
                    exitProcess(1)
                }
            }
        } catch (t: Throwable) {
            val root = unwrapCause(t)
            println(
                RESULT_PREFIX + JSONObject()
                    .put("ok", false)
                    .put("code", "BRIDGE_ERROR")
                    .put("type", root.javaClass.simpleName)
                    .apply {
                        root.message?.takeIf { it.isNotBlank() }?.let { put("detail", it.take(140)) }
                    },
            )
            exitProcess(1)
        }
    }

    private fun holdVirtualDisplay(request: JSONObject, reader: BufferedReader) {
        val userId = request.optInt("user_id", 0)
        val token = request.optString("surface_token")
        val width = request.optInt("width", 1080).coerceIn(320, 4096)
        val height = request.optInt("height", 2400).coerceIn(320, 4096)
        val densityDpi = request.optInt("density_dpi", 420).coerceIn(120, 960)

        val surfaceResult = acquireSurfaceFromApp(userId, token)
        val surface = surfaceResult.surface
        if (surface == null || !surface.isValid) {
            println(
                RESULT_PREFIX + JSONObject()
                    .put("ok", false)
                    .put("code", "SURFACE_UNAVAILABLE")
                    .put("uid", Process.myUid())
                    .apply {
                        if (surfaceResult.errorType.isNotBlank()) put("error_type", surfaceResult.errorType)
                        if (surfaceResult.detail.isNotBlank()) put("detail", surfaceResult.detail)
                    },
            )
            exitProcess(1)
        }

        // 优先切换至 SYSTEM_UID (1000) / SYSTEM_GID 以通过 DisplayManagerService 对 ADD_TRUSTED_DISPLAY 与 AppOps 的校验
        switchToSystemUidIfPossible()

        // Android 16/17 app_process 未经过 Zygote bindApplication，需先初始化 ApplicationSharedMemory 再触发 systemMain()
        ensureApplicationSharedMemoryInitialized()

        val createResult = createTrustedVirtualDisplay(surface, width, height, densityDpi)
        val virtualDisplay = createResult.display
        if (virtualDisplay == null) {
            surface.release()
            println(
                RESULT_PREFIX + JSONObject()
                    .put("ok", false)
                    .put("code", "CREATE_DISPLAY_FAILED")
                    .put("uid", Process.myUid())
                    .apply {
                        if (createResult.errorType.isNotBlank()) put("error_type", createResult.errorType)
                        if (createResult.detail.isNotBlank()) put("detail", createResult.detail)
                    },
            )
            exitProcess(1)
        }

        val displayId = virtualDisplay.display?.displayId ?: Display.INVALID_DISPLAY
        if (displayId <= 0) {
            runCatching { virtualDisplay.release() }
            surface.release()
            println(RESULT_PREFIX + JSONObject().put("ok", false).put("code", "INVALID_DISPLAY_ID"))
            exitProcess(1)
        }

        retainedVirtualDisplay = virtualDisplay
        retainedSurface = surface
        val displayFlags = virtualDisplay.display.flags
        if (!CanvasRoutingPolicy.hasRequiredDisplayFlags(displayFlags)) {
            releaseRetainedDisplay()
            println(
                RESULT_PREFIX + JSONObject()
                    .put("ok", false)
                    .put("code", "DISPLAY_ISOLATION_UNAVAILABLE")
                    .put("reason", "MISSING_DISPLAY_FLAGS")
                    .put("flags", "0x${Integer.toHexString(displayFlags)}")
                    .put("missing", CanvasRoutingPolicy.missingDisplayFlagsDescription(displayFlags))
                    .put("uid", Process.myUid()),
            )
            exitProcess(1)
        }
        val imePolicyResult = applyDisplayImePolicyHide(displayId)
        if (!imePolicyResult.ok) {
            releaseRetainedDisplay()
            val errorJson = JSONObject()
                .put("ok", false)
                .put("code", "DISPLAY_ISOLATION_UNAVAILABLE")
                .put("reason", imePolicyResult.reason)
                .put("uid", Process.myUid())
            imePolicyResult.actualPolicy?.let { errorJson.put("actual_policy", it) }
            imePolicyResult.errorType?.let { errorJson.put("error_type", it) }
            println(RESULT_PREFIX + errorJson)
            exitProcess(1)
        }

        println("$READY_PREFIX$displayId")
        System.out.flush()

        val mainHandler = android.os.Handler(Looper.getMainLooper())
        Thread({
            try {
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.trim() == "release") break
                }
            } catch (_: Throwable) {
                // 宿主关闭管道或取消任务
            } finally {
                mainHandler.post {
                    releaseRetainedDisplay()
                    exitProcess(0)
                }
            }
        }, "eta-vd-stdin-watcher").apply {
            isDaemon = true
            start()
        }

        try {
            Looper.loop()
        } finally {
            releaseRetainedDisplay()
        }
        exitProcess(0)
    }

    private fun releaseRetainedDisplay() {
        val vd = retainedVirtualDisplay
        val surf = retainedSurface
        retainedVirtualDisplay = null
        retainedSurface = null
        runCatching { vd?.release() }
        runCatching { surf?.release() }
    }

    private fun exemptHiddenApis() {
        runCatching {
            HiddenApiBypass.addHiddenApiExemptions(
                "Landroid/os/",
                "Landroid/view/",
                "Landroid/hardware/display/",
                "Landroid/app/",
                "Lcom/android/internal/os/",
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun switchToSystemUidIfPossible() {
        if (Process.myUid() == Process.ROOT_UID) {
            runCatching { android.system.Os.setgid(Process.SYSTEM_UID) }
            runCatching { android.system.Os.setuid(Process.SYSTEM_UID) }
        }
    }

    private fun applyDisplayImePolicyHide(displayId: Int): CanvasRoutingPolicy.ImePolicyCheckResult {
        if (!CanvasRoutingPolicy.isVirtualDisplay(displayId)) {
            return CanvasRoutingPolicy.ImePolicyCheckResult(ok = false, reason = "INVALID_DISPLAY_ID")
        }
        switchToSystemUidIfPossible()
        return try {
            val wms = resolveWindowManagerService()
            // DisplayContent 与 mDisplayImePolicyCache 在刚创建虚拟屏时可能存在短暂异步就绪窗口，短重试后再决定回退主屏。
            CanvasRoutingPolicy.applyDisplayImePolicyHide(
                wms = wms,
                displayId = displayId,
                retryDelaysMs = longArrayOf(20L, 40L, 80L, 160L),
            )
        } catch (exception: Exception) {
            val cause = unwrapCause(exception)
            CanvasRoutingPolicy.ImePolicyCheckResult(
                ok = false,
                reason = "WMS_LOOKUP_EXCEPTION",
                errorType = cause.javaClass.simpleName,
            )
        }
    }

    private fun resolveWindowManagerService(): Any? {
        // app_process 未经过 Zygote bindApplication，Android 16/17 上 WindowManagerGlobal.getWindowManagerService()
        // 可能因读取未初始化的 ApplicationSharedMemory 而抛出 IllegalStateException；优先直接获取 Binder 代理。
        val directProxy = runCatching {
            val smClass = Class.forName("android.os.ServiceManager")
            val binder = smClass.getMethod("getService", String::class.java)
                .invoke(null, android.content.Context.WINDOW_SERVICE) as? IBinder ?: return@runCatching null
            val stubClass = Class.forName("android.view.IWindowManager\$Stub")
            stubClass.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        }.getOrNull()
        if (directProxy != null) return directProxy

        ensureApplicationSharedMemoryInitialized()
        val wmgClass = Class.forName("android.view.WindowManagerGlobal")
        return wmgClass.getMethod("getWindowManagerService").invoke(null)
    }

    private fun ensureApplicationSharedMemoryInitialized() {
        runCatching {
            val cls = Class.forName("com.android.internal.os.ApplicationSharedMemory")
            val alreadyInitialized = runCatching {
                cls.getMethod("getInstance").invoke(null) != null
            }.getOrDefault(false)
            if (!alreadyInitialized) {
                val inst = cls.getMethod("create").invoke(null)
                cls.getMethod("setInstance", cls).invoke(null, inst)
            }
        }
    }

    private fun acquireSurfaceFromApp(userId: Int, surfaceToken: String): SurfaceAcquireResult {
        return try {
            val activityManager = Class.forName("android.app.ActivityManager")
                .getMethod("getService")
                .invoke(null)
                ?: return SurfaceAcquireResult(detail = "ActivityManager.getService returned null")
            val iActivityManager = Class.forName("android.app.IActivityManager")
            val iContentProvider = Class.forName("android.content.IContentProvider")
            val binderToken: IBinder = Binder()
            val holder = iActivityManager.getMethod(
                "getContentProviderExternal",
                String::class.java,
                Int::class.javaPrimitiveType,
                IBinder::class.java,
                String::class.java,
            ).invoke(
                activityManager,
                AccessibilityProtectionProtocol.HEALTH_AUTHORITY,
                userId,
                binderToken,
                "EtaVirtualDisplay",
            ) ?: return SurfaceAcquireResult(detail = "getContentProviderExternal returned null")

            try {
                val provider = holder.javaClass.getField("provider").get(holder)
                    ?: return SurfaceAcquireResult(detail = "ContentProviderHolder.provider is null")
                val callerPackage = if (Process.myUid() == Process.SYSTEM_UID) "android" else "root"
                val attribution = android.content.AttributionSource.Builder(Process.myUid())
                    .setPackageName(callerPackage)
                    .build()
                val extras = AccessibilityProtectionProtocol.request().apply {
                    putString(AccessibilityProtectionProtocol.EXTRA_SURFACE_TOKEN, surfaceToken)
                }
                val callMethod = iContentProvider.methods.firstOrNull {
                    it.name == "call" && it.parameterCount == 5
                } ?: return SurfaceAcquireResult(detail = "IContentProvider.call(5) not found")
                val reply = callMethod.invoke(
                    provider,
                    attribution,
                    AccessibilityProtectionProtocol.HEALTH_AUTHORITY,
                    AccessibilityProtectionProtocol.VIRTUAL_DISPLAY_SURFACE_METHOD,
                    null,
                    extras,
                ) as? Bundle ?: return SurfaceAcquireResult(detail = "provider.call returned null")
                reply.classLoader = Surface::class.java.classLoader
                val surface = reply.getParcelable(
                    AccessibilityProtectionProtocol.EXTRA_SURFACE,
                    Surface::class.java,
                )
                if (surface == null) {
                    SurfaceAcquireResult(detail = "bundle missing surface")
                } else {
                    SurfaceAcquireResult(surface = surface)
                }
            } finally {
                runCatching {
                    iActivityManager.getMethod(
                        "removeContentProviderExternalAsUser",
                        String::class.java,
                        IBinder::class.java,
                        Int::class.javaPrimitiveType,
                    ).invoke(
                        activityManager,
                        AccessibilityProtectionProtocol.HEALTH_AUTHORITY,
                        binderToken,
                        userId,
                    )
                }
            }
        } catch (t: Throwable) {
            val root = unwrapCause(t)
            SurfaceAcquireResult(
                errorType = root.javaClass.simpleName,
                detail = root.message.orEmpty().take(140),
            )
        }
    }

    @android.annotation.SuppressLint("WrongConstant")
    private fun createTrustedVirtualDisplay(
        surface: Surface,
        width: Int,
        height: Int,
        densityDpi: Int,
    ): CreateDisplayResult {
        return try {
            val activityThreadClass = Class.forName("android.app.ActivityThread")
            val thread = activityThreadClass.getMethod("systemMain").invoke(null)
            val systemContext = activityThreadClass.getMethod("getSystemContext")
                .invoke(thread) as android.content.Context
            val config = android.hardware.display.VirtualDisplayConfig.Builder(
                CanvasRoutingPolicy.VIRTUAL_DISPLAY_NAME,
                width,
                height,
                densityDpi,
            )
                .setSurface(surface)
                .setFlags(CanvasRoutingPolicy.TRUSTED_INTERACTIVE_FLAGS)
                .build()
            val dmgClass = Class.forName("android.hardware.display.DisplayManagerGlobal")
            val dmg = dmgClass.getMethod("getInstance").invoke(null)
            val createMethod = dmgClass.methods.firstOrNull {
                it.name == "createVirtualDisplay" &&
                    it.parameterCount >= 3 &&
                    it.parameterTypes[0] == android.content.Context::class.java &&
                    it.parameterTypes[2] == android.hardware.display.VirtualDisplayConfig::class.java
            }
            var firstError: Throwable? = null
            if (createMethod != null) {
                try {
                    val args = arrayOfNulls<Any?>(createMethod.parameterCount)
                    args[0] = systemContext
                    args[1] = null // MediaProjection
                    args[2] = config
                    val created = createMethod.invoke(dmg, *args) as? android.hardware.display.VirtualDisplay
                    if (created != null) return CreateDisplayResult(display = created)
                } catch (t: Throwable) {
                    firstError = unwrapCause(t)
                }
            }
            val dm = systemContext.getSystemService(android.hardware.display.DisplayManager::class.java)
            val fallback = try {
                dm?.createVirtualDisplay(config)
            } catch (t: Throwable) {
                if (firstError == null) firstError = unwrapCause(t)
                null
            }
            if (fallback != null) {
                CreateDisplayResult(display = fallback)
            } else {
                CreateDisplayResult(
                    errorType = firstError?.javaClass?.simpleName.orEmpty(),
                    detail = firstError?.message.orEmpty().take(140),
                )
            }
        } catch (t: Throwable) {
            val root = unwrapCause(t)
            CreateDisplayResult(
                errorType = root.javaClass.simpleName,
                detail = root.message.orEmpty().take(140),
            )
        }
    }

    private fun moveTaskToMainDisplay(request: JSONObject): JSONObject {
        val displayId = request.optInt("display_id", Display.INVALID_DISPLAY)
        val targetPackage = request.optString("package_name").trim()
        switchToSystemUidIfPossible()
        return VirtualDisplayTaskMover.moveVirtualTaskToMainDisplay(
            atmService = VirtualDisplayTaskMover.resolveActivityTaskManager(),
            virtualDisplayId = displayId,
            expectedPackage = targetPackage,
            focusAfterMove = true,
        ).toJson()
    }

    private fun unwrapCause(t: Throwable): Throwable =
        (t as? InvocationTargetException)?.cause ?: t
}
