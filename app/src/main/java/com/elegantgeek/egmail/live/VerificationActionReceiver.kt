package com.elegantgeek.egmail.live

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.eglc.EglcLevel
import org.json.JSONObject

/** 实时提醒通知的快捷操作：一键复制验证码并收起通知。 */
class VerificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_COPY_CODE) return
        val code = intent.getStringExtra(EXTRA_CODE).orEmpty()
        if (code.isNotBlank()) {
            val cm = context.getSystemService(ClipboardManager::class.java)
            runCatching { cm?.setPrimaryClip(ClipData.newPlainText("code", code)) }
            val zh = runCatching { if (AppGraph.isReady) AppGraph.prefs.language == "zh" else true }.getOrDefault(true)
            Toast.makeText(context, if (zh) "已复制验证码" else "Code copied", Toast.LENGTH_SHORT).show()
            AppGraph.log(EglcLevel.Info, "live", "verification code copied", JSONObject().put("length", code.length).toString())
        }
        context.getSystemService(NotificationManager::class.java)?.cancel(VerificationNotifier.LIVE_NOTIF_ID)
    }

    companion object {
        const val ACTION_COPY_CODE = "com.elegantgeek.egmail.action.COPY_CODE"
        const val EXTRA_CODE = "code"
    }
}
