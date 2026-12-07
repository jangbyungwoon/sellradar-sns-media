package com.sellradar.ordernoti

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.flow.MutableStateFlow
import java.security.MessageDigest

data class OrderRow(
    val id: Long,
    val postedAt: Long,
    val pkg: String,
    val app: String,
    val shop: String,
    val type: String,
    val isOrder: Boolean,
    val product: String,
    val qty: Int?,
    val amount: Long?,
    val orderNo: String,
    val title: String,
    val text: String,
    val synced: Boolean,
)

data class DaySummary(
    val day: String,
    val shop: String,
    val newOrders: Int,
    val newAmount: Long,
    val cancels: Int,
    val returns: Int,
)

/** 알림 저장소 (기기 안 SQLite). 서비스와 화면이 같은 프로세스라서 [changes]로 변경을 알립니다. */
class Db private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "orders.db", null, 1) {

    companion object {
        @Volatile private var instance: Db? = null
        fun get(ctx: Context): Db = instance ?: synchronized(this) {
            instance ?: Db(ctx.applicationContext).also { instance = it }
        }

        /** 데이터가 바뀔 때마다 1씩 증가 */
        val changes = MutableStateFlow(0)

        private const val DEDUP_WINDOW_MS = 10 * 60 * 1000L

        fun dedupKey(pkg: String, title: String, text: String): String {
            val md = MessageDigest.getInstance("MD5").digest("$pkg|$title|$text".toByteArray())
            return md.joinToString("") { "%02x".format(it) }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE orders(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                posted_at INTEGER NOT NULL,
                pkg TEXT NOT NULL, app TEXT NOT NULL, shop TEXT NOT NULL,
                type TEXT NOT NULL, is_order INTEGER NOT NULL,
                product TEXT NOT NULL, qty INTEGER, amount INTEGER, order_no TEXT NOT NULL,
                title TEXT NOT NULL, text TEXT NOT NULL,
                dedup TEXT NOT NULL, synced INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL("CREATE INDEX idx_orders_time ON orders(posted_at)")
        db.execSQL("CREATE INDEX idx_orders_dedup ON orders(dedup)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    /** 저장하면 새 id, 10분 안에 같은 알림이 이미 있으면 null */
    @Synchronized
    fun insert(postedAt: Long, pkg: String, app: String, title: String, text: String, p: Parsed): Long? {
        val key = dedupKey(pkg, title, text)
        readableDatabase.rawQuery(
            "SELECT 1 FROM orders WHERE dedup=? AND posted_at>? LIMIT 1",
            arrayOf(key, (postedAt - DEDUP_WINDOW_MS).toString())
        ).use { if (it.moveToFirst()) return null }

        val v = ContentValues().apply {
            put("posted_at", postedAt); put("pkg", pkg); put("app", app); put("shop", p.shop)
            put("type", p.type); put("is_order", if (p.isOrder) 1 else 0)
            put("product", p.product); put("qty", p.qty); put("amount", p.amount); put("order_no", p.orderNo)
            put("title", title); put("text", text); put("dedup", key)
        }
        val id = writableDatabase.insert("orders", null, v)
        changes.value++
        return id
    }

    fun list(sinceMs: Long, includeNonOrders: Boolean, limit: Int = 500): List<OrderRow> {
        val where = buildString {
            append("posted_at>=?")
            if (!includeNonOrders) append(" AND is_order=1")
        }
        return readableDatabase.rawQuery(
            "SELECT * FROM orders WHERE $where ORDER BY posted_at DESC LIMIT $limit",
            arrayOf(sinceMs.toString())
        ).use { c -> generateSequence { if (c.moveToNext()) c.toRow() else null }.toList() }
    }

    fun unsynced(limit: Int = 50): List<OrderRow> =
        readableDatabase.rawQuery(
            "SELECT * FROM orders WHERE synced=0 AND is_order=1 ORDER BY posted_at LIMIT $limit", null
        ).use { c -> generateSequence { if (c.moveToNext()) c.toRow() else null }.toList() }

    fun unsyncedCount(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM orders WHERE synced=0 AND is_order=1", null)
            .use { it.moveToFirst(); it.getInt(0) }

    fun markSynced(id: Long) {
        writableDatabase.execSQL("UPDATE orders SET synced=1 WHERE id=?", arrayOf(id))
        changes.value++
    }

    fun delete(id: Long) {
        writableDatabase.delete("orders", "id=?", arrayOf(id.toString()))
        changes.value++
    }

    fun summary(days: Int = 31): List<DaySummary> {
        val since = System.currentTimeMillis() - days * 86_400_000L
        return readableDatabase.rawQuery(
            """SELECT date(posted_at/1000,'unixepoch','localtime') d, shop,
                SUM(type='신규주문'),
                SUM(CASE WHEN type='신규주문' THEN IFNULL(amount,0) ELSE 0 END),
                SUM(type='취소'), SUM(type='반품')
               FROM orders WHERE is_order=1 AND posted_at>=?
               GROUP BY d, shop ORDER BY d DESC, shop""",
            arrayOf(since.toString())
        ).use { c ->
            generateSequence {
                if (c.moveToNext()) DaySummary(
                    c.getString(0), c.getString(1), c.getInt(2), c.getLong(3), c.getInt(4), c.getInt(5)
                ) else null
            }.toList()
        }
    }

    private fun Cursor.toRow() = OrderRow(
        id = getLong(getColumnIndexOrThrow("id")),
        postedAt = getLong(getColumnIndexOrThrow("posted_at")),
        pkg = getString(getColumnIndexOrThrow("pkg")),
        app = getString(getColumnIndexOrThrow("app")),
        shop = getString(getColumnIndexOrThrow("shop")),
        type = getString(getColumnIndexOrThrow("type")),
        isOrder = getInt(getColumnIndexOrThrow("is_order")) == 1,
        product = getString(getColumnIndexOrThrow("product")),
        qty = getColumnIndexOrThrow("qty").let { if (isNull(it)) null else getInt(it) },
        amount = getColumnIndexOrThrow("amount").let { if (isNull(it)) null else getLong(it) },
        orderNo = getString(getColumnIndexOrThrow("order_no")),
        title = getString(getColumnIndexOrThrow("title")),
        text = getString(getColumnIndexOrThrow("text")),
        synced = getInt(getColumnIndexOrThrow("synced")) == 1,
    )
}
