package com.sellradar.ordernoti

import android.app.Notification
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** 휴대폰 알림을 받아서 감시 대상 앱이면 해석해서 저장합니다. */
class OrderListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            handle(sbn)
        } catch (_: Exception) {
            // 알림 하나 해석 실패로 서비스가 죽지 않게
        }
    }

    private fun handle(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName) return
        val n = sbn.notification
        // 묶음 요약 알림과 진행 중(음악, 다운로드 등) 알림은 무시
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return

        val label = appLabel(pkg)
        val watched = Prefs(this).watchedPackages
        val isWatched = if (watched.isEmpty()) OrderParser.looksLikeSellerApp(label, pkg) else pkg in watched
        if (!isWatched) return

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val text = big.ifEmpty { ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty() }
        val lines = ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.map { it.toString().trim() }?.filter { it.isNotEmpty() }.orEmpty()

        val db = Db.get(this)
        val time = sbn.postTime
        // 여러 건이 한 알림에 줄로 묶여 오면(InboxStyle) 줄마다 따로 기록
        val bodies = if (lines.size > 1) lines else listOf(text)
        var saved = false
        for (body in bodies) {
            if (title.isEmpty() && body.isEmpty()) continue
            val parsed = OrderParser.parse(label, pkg, title, body)
            if (db.insert(time, pkg, label, title, body, parsed) != null && parsed.isOrder) saved = true
        }
        if (saved) SheetSync.syncPendingAsync(this)
    }

    private fun appLabel(pkg: String): String = try {
        val pm = packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) {
        pkg
    }
}
