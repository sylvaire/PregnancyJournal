package cn.yunji.journal

import android.content.Context
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cn.yunji.journal.data.SecurityStore
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * D02: the journal window is marked secure so the system cannot capture it for the recent-tasks
 * thumbnail or screenshots; only an explicit visual-verification build disables that.
 */
@RunWith(AndroidJUnit4::class)
class PreconceptionPrivacyWindowTest {
    private val base=ApplicationProvider.getApplicationContext<Context>()
    private val settings get()=SecurityStore(base)
    private var scenario: ActivityScenario<MainActivity>?=null

    @Before fun unlockForWindowInspection() {
        settings.setLockEnabled(false)
        settings.setTimeoutMinutes(0)
    }
    @After fun close() {
        scenario?.close();scenario=null
        settings.setLockEnabled(false);settings.setTimeoutMinutes(0)
    }

    @Test fun windowIsSecureUnlessVisualVerificationIsExplicitlyRequested() {
        assertTrue("默认构建必须启用安全窗口",secureFlagRequired(false))
        assertFalse("仅显式截图验收构建才可关闭",secureFlagRequired(true))
        scenario=ActivityScenario.launch(MainActivity::class.java)
        scenario!!.onActivity {activity->
            val flags=activity.window.attributes.flags
            assertTrue("主界面未设置 FLAG_SECURE，最近任务可能截取敏感内容",
                flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        }
    }
}
