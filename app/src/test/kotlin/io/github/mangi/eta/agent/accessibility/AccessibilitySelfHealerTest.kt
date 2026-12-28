package io.github.mangi.eta.agent.accessibility

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AccessibilitySelfHealerTest {
    private lateinit var context: Context
    private lateinit var fullComponent: String
    private lateinit var shortOrCanonicalComponent: String

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        fullComponent = AccessibilitySelfHealer.serviceComponentName(context)
        shortOrCanonicalComponent = ComponentName(
            context.packageName,
            AgentAccessibilityService::class.java.name,
        ).flattenToShortString()
        context.getSharedPreferences(
            AccessibilitySelfHealer.PREFERENCES_NAME,
            Context.MODE_PRIVATE,
        ).edit().clear().commit()
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            null,
        )
        Settings.Secure.putInt(
            context.contentResolver,
            Settings.Secure.ACCESSIBILITY_ENABLED,
            0,
        )
        Settings.Global.putInt(
            context.contentResolver,
            AccessibilityProtectionProtocol.SETTING_NAME,
            0,
        )
    }

    @Test
    fun `detects release short component and case-varied full component forms`() {
        val releaseFull =
            "io.github.mangi.eta/io.github.mangi.eta.agent.accessibility.AgentAccessibilityService"
        val releaseShort =
            "io.github.mangi.eta/.agent.accessibility.AgentAccessibilityService"
        assertTrue(
            containsAccessibilityServiceFlexible(
                "com.other.app/.OtherService:$releaseShort",
                releaseFull,
            ),
        )
        assertTrue(
            containsAccessibilityServiceFlexible(
                "com.other.app/.OtherService:${releaseShort.uppercase()}",
                releaseFull,
            ),
        )

        Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "com.other.app/.OtherService:$shortOrCanonicalComponent",
        )
        assertTrue(AccessibilitySelfHealer.isServiceConfiguredInSecureSettings(context))

        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            fullComponent.uppercase(),
        )
        assertTrue(AccessibilitySelfHealer.isServiceConfiguredInSecureSettings(context))

        Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        assertFalse(AccessibilitySelfHealer.isServiceConfiguredInSecureSettings(context))
    }

    @Test
    fun `keep alive defaults off until user authorizes once and respects explicit disable`() {
        assertFalse(AccessibilitySelfHealer.isKeepAliveEnabled(context))

        AccessibilitySelfHealer.onAccessibilityObservedEnabled(context)
        assertTrue(AccessibilitySelfHealer.isKeepAliveEnabled(context))

        // 用户主动关闭“强制保持无障碍”后保持关闭，不强制回弹
        AccessibilitySelfHealer.setKeepAlivePreference(context, enabled = false, userAuthorized = false)
        assertFalse(AccessibilitySelfHealer.isKeepAliveEnabled(context))
        AccessibilitySelfHealer.onAccessibilityObservedEnabled(context)
        assertFalse(AccessibilitySelfHealer.isKeepAliveEnabled(context))

        // 用户重新开启“强制保持无障碍”后恢复保护
        AccessibilitySelfHealer.setKeepAlivePreference(context, enabled = true, userAuthorized = true)
        assertTrue(AccessibilitySelfHealer.isKeepAliveEnabled(context))
    }

    @Test
    fun `immediate restore recovers accessibility after background clear while preserving other services`() {
        shadowOf(RuntimeEnvironment.getApplication()).grantPermissions(
            Manifest.permission.WRITE_SECURE_SETTINGS,
        )

        // 模拟用户首次授权无障碍
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "li.songe.gkd/.A11yService:$shortOrCanonicalComponent",
        )
        assertTrue(AccessibilitySelfHealer.tryImmediateInProcessRestore(context, "initial_observe"))
        assertTrue(AccessibilitySelfHealer.isKeepAliveEnabled(context))

        // 模拟清后台 force-stop 导致系统移除了 Eta 无障碍条目（其他服务保留）
        Settings.Secure.putString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "li.songe.gkd/.A11yService",
        )
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
        assertFalse(AccessibilitySelfHealer.isServiceConfiguredInSecureSettings(context))

        // 模拟再次打开 Eta 时冷启动即时自愈
        assertTrue(AccessibilitySelfHealer.tryImmediateInProcessRestore(context, "cold_restart"))
        assertTrue(AccessibilitySelfHealer.isServiceConfiguredInSecureSettings(context))
        assertEquals(
            "li.songe.gkd/.A11yService:$fullComponent",
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ),
        )
        assertEquals(
            1,
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0),
        )
    }

    @Test
    fun `removeAccessibilityServiceFlexible strips short or case-varied Eta entry only`() {
        val releaseFull =
            "io.github.mangi.eta/io.github.mangi.eta.agent.accessibility.AgentAccessibilityService"
        val releaseShort =
            "io.github.mangi.eta/.agent.accessibility.AgentAccessibilityService"
        val raw = "li.songe.gkd/.A11yService:${releaseShort.uppercase()}:com.reader/.Reader"
        assertEquals(
            "li.songe.gkd/.A11yService:com.reader/.Reader",
            removeAccessibilityServiceFlexible(raw, releaseFull),
        )
    }
}
