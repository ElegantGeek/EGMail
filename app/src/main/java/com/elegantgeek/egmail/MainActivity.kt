package com.elegantgeek.egmail

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.live.LiveMonitor
import com.elegantgeek.egmail.live.VerificationNotifier
import com.elegantgeek.egmail.ui.EgMailRoot

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) LiveMonitor.startIfEnabled(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (!AppGraph.isReady) AppGraph.init(applicationContext)
        VerificationNotifier.ensureChannels(this)
        // 调试/验收入口：adb shell am start -n com.elegantgeek.egmail/.MainActivity --es egmail_test_live code|link|both
        intent?.getStringExtra(EXTRA_TEST_LIVE)?.let { kind ->
            if (kind.isNotBlank()) VerificationNotifier.postTest(this, kind)
        }
        val prefs = AppGraph.prefs
        if (prefs.liveMonitorEnabled && !VerificationNotifier.hasNotificationPermission(this) && !prefs.notifPrompted) {
            prefs.notifPrompted = true
            if (Build.VERSION.SDK_INT >= 33) {
                runCatching { notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
        val initialTab = intent?.getIntExtra(EXTRA_OPEN_TAB, 0) ?: 0
        setContent { EgMailRoot(initialTab = initialTab) }
    }

    override fun onStart() {
        super.onStart()
        if (VerificationNotifier.hasNotificationPermission(this)) LiveMonitor.startIfEnabled(this)
    }

    companion object {
        const val EXTRA_OPEN_TAB = "open_tab"
        const val EXTRA_TEST_LIVE = "egmail_test_live"
    }
}
