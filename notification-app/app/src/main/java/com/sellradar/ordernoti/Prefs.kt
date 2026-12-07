package com.sellradar.ordernoti

import android.content.Context

/** 설정값 (감시할 앱, 구글 시트 연동) */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** 비어 있으면 "자동": 판매자 앱으로 보이는 앱만 감시 */
    var watchedPackages: Set<String>
        get() = sp.getStringSet("watched", emptySet())!!.toSet()
        set(v) = sp.edit().putStringSet("watched", v).apply()

    /** 구글 시트 웹앱 URL (비우면 연동 안 함) */
    var sheetUrl: String
        get() = sp.getString("sheet_url", "")!!
        set(v) = sp.edit().putString("sheet_url", v.trim()).apply()

    var sheetToken: String
        get() = sp.getString("sheet_token", "")!!
        set(v) = sp.edit().putString("sheet_token", v.trim()).apply()
}
