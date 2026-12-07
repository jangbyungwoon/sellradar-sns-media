package com.sellradar.ordernoti

import android.content.Context
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 전체 기록을 CSV(엑셀에서 한글 안 깨지게 BOM 포함)로 저장 */
object CsvExport {
    fun write(ctx: Context, uri: Uri): Int {
        val rows = Db.get(ctx).list(0L, includeNonOrders = true, limit = 100_000)
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.KOREA)
        fun esc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("﻿")
        sb.append("수신시각,쇼핑몰,앱,유형,주문여부,상품명,수량,금액,주문번호,알림제목,알림내용\n")
        for (r in rows) {
            sb.append(listOf(
                fmt.format(Date(r.postedAt)), r.shop, r.app, r.type, if (r.isOrder) "Y" else "N",
                r.product, r.qty?.toString() ?: "", r.amount?.toString() ?: "", r.orderNo, r.title, r.text,
            ).joinToString(",") { esc(it) }).append('\n')
        }
        ctx.contentResolver.openOutputStream(uri)?.use { it.write(sb.toString().toByteArray()) }
        return rows.size
    }
}
