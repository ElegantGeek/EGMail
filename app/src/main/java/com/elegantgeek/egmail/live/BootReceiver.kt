package com.elegantgeek.egmail.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.elegantgeek.egmail.core.AppGraph

/** 开机 / 应用更新后恢复实时监测前台服务（用户开启开关且已授权通知时）。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (!AppGraph.isReady) AppGraph.init(context)
        if (AppGraph.prefs.liveMonitorEnabled && VerificationNotifier.hasNotificationPermission(context)) {
            LiveMonitor.start(context)
        }
    }
}
