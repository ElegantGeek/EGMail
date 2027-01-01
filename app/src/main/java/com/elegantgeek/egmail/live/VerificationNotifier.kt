package com.elegantgeek.egmail.live

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import com.elegantgeek.egmail.MainActivity
import com.elegantgeek.egmail.R
import com.elegantgeek.egmail.core.AppGraph
import com.elegantgeek.egmail.data.Account
import com.elegantgeek.egmail.data.Message
import com.elegantgeek.egmail.eglc.EglcLevel
import org.json.JSONObject

/**
 * 验证码 / 验证链接实时通知：
 * - Android 16+ 走 Live Updates（POST_PROMOTED_NOTIFICATIONS + setRequestPromotedOngoing +
 *   setShortCriticalText），状态栏胶囊 / Lunaris Bar / 流体云等入口按系统规则展示；
 * - 低版本降级为普通高优先级通知；
 * - 固定单通知 ID，新的验证提醒覆盖旧的，避免常驻通知堆积。
 */
object VerificationNotifier {
    const val CHANNEL_LIVE = "egmail_live_verify"
    const val CHANNEL_MONITOR = "egmail_live_monitor"
    const val LIVE_NOTIF_ID = 20000
    const val MONITOR_NOTIF_ID = 1001
    private const val REQ_OPEN_APP = 3001
    private const val REQ_OPEN_LINK = 3002
    private const val REQ_COPY_CODE = 3003

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val zh = runCatching { if (AppGraph.isReady) AppGraph.prefs.language == "zh" else true }.getOrDefault(true)
        val live = NotificationChannel(
            CHANNEL_LIVE,
            if (zh) "验证码实时提醒" else "Live verification alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = if (zh) "新邮件识别到验证码或验证链接时，在流体云 / 实时通知中展示并支持一键复制或打开"
            else "Shows verification codes and links in Live Updates with one-tap copy or open"
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val monitor = NotificationChannel(
            CHANNEL_MONITOR,
            if (zh) "邮件实时监测" else "Mail live monitor",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = if (zh) "后台常驻监测新邮件的状态通知" else "Ongoing status notification for background mail monitoring"
            setShowBadge(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(live)
        nm.createNotificationChannel(monitor)
    }

    fun hasNotificationPermission(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            return ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        }
        return ctx.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() != false
    }

    fun canPromote(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return runCatching { ctx.getSystemService(NotificationManager::class.java)?.canPostPromotedNotifications() == true }.getOrDefault(false)
    }

    /** 30 分钟内收到的邮件才提醒（避免首次同步 / 离线恢复时把旧验证码刷出来）。 */
    fun isRecent(dateMillis: Long): Boolean {
        val now = System.currentTimeMillis()
        return dateMillis >= now - 30 * 60_000L && dateMillis <= now + 10 * 60_000L
    }

    fun notifyMessage(ctx: Context, account: Account, msg: Message, requireRecent: Boolean = true): Boolean {
        if (!AppGraph.isReady) return false
        if (!AppGraph.prefs.verifyEnabled) return false
        if (msg.verificationCode.isBlank() && msg.links.isEmpty()) return false
        if (requireRecent && !isRecent(msg.dateMillis)) return false
        val zh = AppGraph.prefs.language == "zh"
        val content = LiveAlertContentBuilder.build(
            accountLabel = account.name.ifBlank { account.email },
            subject = msg.subject,
            code = msg.verificationCode,
            links = msg.links,
            zh = zh,
        ) ?: return false
        return post(ctx, content)
    }

    fun postTest(ctx: Context, kind: String) {
        ensureChannels(ctx)
        val zh = runCatching { AppGraph.prefs.language == "zh" }.getOrDefault(true)
        val content = when (kind) {
            "link" -> LiveAlertContentBuilder.build(
                accountLabel = if (zh) "Nia Launcher 测试" else "Nia Launcher test",
                subject = if (zh) "会员登录验证链接（测试）" else "Membership sign-in link (test)",
                code = null,
                links = listOf("https://example.com/verify?token=egmail-demo"),
                zh = zh,
            )
            "both" -> LiveAlertContentBuilder.build(
                accountLabel = if (zh) "EGMail 测试" else "EGMail test",
                subject = if (zh) "登录验证（测试）" else "Sign-in verification (test)",
                code = "482913",
                links = listOf("https://example.com/verify?token=egmail-demo"),
                zh = zh,
            )
            else -> LiveAlertContentBuilder.build(
                accountLabel = if (zh) "EGMail 测试" else "EGMail test",
                subject = if (zh) "登录验证码（测试）" else "Sign-in code (test)",
                code = "482913",
                links = emptyList(),
                zh = zh,
            )
        } ?: return
        post(ctx, content)
        AppGraph.log(EglcLevel.Info, "live", "test alert posted", JSONObject().put("kind", kind).toString())
    }

    private fun post(ctx: Context, content: LiveAlertContent): Boolean {
        ensureChannels(ctx)
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return false
        val zh = runCatching { AppGraph.prefs.language == "zh" }.getOrDefault(true)
        val builder = Notification.Builder(ctx, CHANNEL_LIVE)
            .setSmallIcon(R.drawable.ic_stat_egmail)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setStyle(Notification.BigTextStyle().bigText(content.text))
            .setOngoing(true)
            .setOnlyAlertOnce(false)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_MESSAGE)
            .setTimeoutAfter(content.timeoutMs)
            .setContentIntent(openAppIntent(ctx))
        if (Build.VERSION.SDK_INT >= 36) {
            builder.setShortCriticalText(content.shortText)
            if (canPromote(ctx)) builder.setRequestPromotedOngoing(true)
        }
        content.code?.let { code ->
            val i = Intent(ctx, VerificationActionReceiver::class.java)
                .setAction(VerificationActionReceiver.ACTION_COPY_CODE)
                .putExtra(VerificationActionReceiver.EXTRA_CODE, code)
            val pi = PendingIntent.getBroadcast(ctx, REQ_COPY_CODE, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val label = if (zh) "复制验证码" else "Copy code"
            builder.addAction(Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_stat_egmail), label, pi).build())
        }
        content.link?.let { link ->
            val view = Intent(ctx, LinkOpenActivity::class.java)
                .putExtra(LinkOpenActivity.EXTRA_URL, link)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            val pi = PendingIntent.getActivity(ctx, REQ_OPEN_LINK, view, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val label = if (zh) "打开链接" else "Open link"
            builder.addAction(Notification.Action.Builder(Icon.createWithResource(ctx, R.drawable.ic_stat_egmail), label, pi).build())
        }
        val ok = runCatching { nm.notify(LIVE_NOTIF_ID, builder.build()); true }.getOrElse { false }
        AppGraph.log(
            EglcLevel.Info, "live", "live alert posted",
            JSONObject()
                .put("ok", ok)
                .put("hasCode", content.code != null)
                .put("hasLink", content.link != null)
                .put("promotedAllowed", canPromote(ctx))
                .toString(),
        )
        return ok
    }

    private fun openAppIntent(ctx: Context): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_OPEN_TAB, 1)
        return PendingIntent.getActivity(ctx, REQ_OPEN_APP, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** 常驻前台服务通知（低优先级，不进入实时通知 / 流体云）。 */
    fun buildMonitorNotification(ctx: Context): Notification {
        ensureChannels(ctx)
        val zh = runCatching { if (AppGraph.isReady) AppGraph.prefs.language == "zh" else true }.getOrDefault(true)
        val stop = Intent(ctx, MailMonitorService::class.java).setAction(MailMonitorService.ACTION_STOP)
        val stopPi = PendingIntent.getService(ctx, 3004, stop, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(ctx, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_egmail)
            .setContentTitle(if (zh) "EGMail 实时监测中" else "EGMail live monitor on")
            .setContentText(if (zh) "新邮件验证码 / 验证链接会实时上岛并可一键操作" else "New verification codes and links appear as Live Updates")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setContentIntent(openAppIntent(ctx))
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(ctx, R.drawable.ic_stat_egmail),
                    if (zh) "停止监测" else "Stop monitor",
                    stopPi,
                ).build(),
            )
            .build()
    }
}
