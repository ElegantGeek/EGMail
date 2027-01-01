package com.elegantgeek.egmail.live

import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** 通知「打开链接」动作的中转 Activity：先收起实时提醒，再打开外部浏览器（避免 trampoline 限制）。 */
class LinkOpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent?.getStringExtra(EXTRA_URL).orEmpty()
        getSystemService(NotificationManager::class.java)?.cancel(VerificationNotifier.LIVE_NOTIF_ID)
        if (url.startsWith("http://", true) || url.startsWith("https://", true)) {
            runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        finish()
        overridePendingTransition(0, 0)
    }

    companion object {
        const val EXTRA_URL = "url"
    }
}
