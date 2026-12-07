package com.sellradar.ordernoti

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/**
 * 구글 시트 연동 (선택). notification-to-sheet/Code.gs 를 웹앱으로 배포한 URL 로
 * token/app/title/text 를 보냅니다. 실패한 건은 synced=0 으로 남아 다음에 다시 보냅니다.
 */
object SheetSync {
    private val executor = Executors.newSingleThreadExecutor()

    fun syncPendingAsync(ctx: Context, onDone: ((sent: Int, failed: Int) -> Unit)? = null) {
        val app = ctx.applicationContext
        executor.execute {
            val r = syncPending(app)
            onDone?.invoke(r.first, r.second)
        }
    }

    private fun syncPending(ctx: Context): Pair<Int, Int> {
        val prefs = Prefs(ctx)
        if (prefs.sheetUrl.isBlank()) return 0 to 0
        val db = Db.get(ctx)
        var sent = 0
        var failed = 0
        for (row in db.unsynced()) {
            if (post(prefs.sheetUrl, prefs.sheetToken, row)) {
                db.markSynced(row.id); sent++
            } else {
                failed++
                break // 네트워크 문제면 나머지도 실패할 테니 다음 기회에
            }
        }
        return sent to failed
    }

    private fun post(url: String, token: String, row: OrderRow): Boolean = try {
        val body = mapOf("token" to token, "app" to row.app, "title" to row.title, "text" to row.text)
            .entries.joinToString("&") { "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}" }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 20_000
            // Apps Script 는 실행 후 302 로 응답하므로 따라가지 않고 그대로 성공 처리
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val code = conn.responseCode
        conn.disconnect()
        code in 200..399
    } catch (e: Exception) {
        false
    }
}
