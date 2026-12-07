package com.sellradar.ordernoti

/** 알림 한 건을 해석한 결과 */
data class Parsed(
    val isOrder: Boolean,
    val shop: String,
    val type: String,
    val product: String,
    val qty: Int?,
    val amount: Long?,
    val orderNo: String,
)

/**
 * 쇼핑몰 판매자 앱 알림 문구에서 주문 정보를 뽑아냅니다.
 * 앱마다 문구가 달라서 규칙 기반입니다. 안 맞는 앱이 있으면 여기 키워드/정규식을 고치면 됩니다.
 */
object OrderParser {

    /** 앱 이름/패키지명에 이 단어가 있으면 해당 쇼핑몰로 표시 */
    val SHOP_ALIASES: List<Pair<String, List<String>>> = listOf(
        "스마트스토어" to listOf("스마트스토어", "smartstore", "네이버 커머스", "sellercenter", "naver.commerce"),
        "쿠팡" to listOf("쿠팡", "coupang"),
        "11번가" to listOf("11번가", "11st"),
        "G마켓" to listOf("g마켓", "gmarket"),
        "옥션" to listOf("옥션", "auction"),
        "ESM" to listOf("esm"),
        "카페24" to listOf("카페24", "cafe24"),
        "아임웹" to listOf("아임웹", "imweb"),
        "토스쇼핑" to listOf("토스쇼핑"),
        "톡스토어" to listOf("톡스토어", "kakao.store", "talkstore"),
    )

    /** "감시할 앱"을 따로 고르지 않았을 때 자동으로 잡을 판매자 앱 키워드 */
    private val AUTO_SELLER_KEYWORDS = SHOP_ALIASES.flatMap { it.second } +
        listOf("셀러", "seller", "판매자", "wing", "파트너센터", "partner")

    /** 유형 판별 (위에서부터 먼저 걸리는 것으로 결정) */
    private val TYPE_RULES: List<Pair<String, List<String>>> = listOf(
        "취소" to listOf("취소요청", "주문취소", "취소 요청", "취소접수", "취소"),
        "반품" to listOf("반품"),
        "교환" to listOf("교환"),
        "구매확정" to listOf("구매확정", "구매 확정"),
        "배송" to listOf("발송", "배송", "출고"),
        "정산" to listOf("정산", "입금"),
        "문의" to listOf("문의", "질문", "리뷰"),
        "신규주문" to listOf(
            "신규주문", "신규 주문", "새 주문", "새로운 주문", "주문이 들어", "주문 접수", "주문접수",
            "결제완료", "결제 완료", "주문", "구매", "결제", "order",
        ),
    )

    val TYPES = TYPE_RULES.map { it.first }

    fun looksLikeSellerApp(appLabel: String, pkg: String): Boolean {
        val s = "$appLabel $pkg".lowercase()
        return AUTO_SELLER_KEYWORDS.any { s.contains(it.lowercase()) }
    }

    fun shopName(appLabel: String, pkg: String): String {
        val s = "$appLabel $pkg".lowercase()
        return SHOP_ALIASES.firstOrNull { (_, words) -> words.any { s.contains(it.lowercase()) } }?.first
            ?: appLabel.ifBlank { pkg }
    }

    private val AMOUNT_WON = Regex("""₩\s*([\d,]+)|(\d{1,3}(?:,\d{3})+|\d+)\s*원""")
    private val AMOUNT_LABEL = Regex("""(?:금액|결제|합계)\s*[:：]?\s*([\d,]{3,})""")
    private val QTY = Regex("""수량\s*[:：]?\s*(\d+)|(\d+)\s*(?:개|건)|(\d+)\s*ea\b|[x×]\s*(\d+)\b""", RegexOption.IGNORE_CASE)
    private val ORDER_NO = Regex("""주문\s*번호\s*[:：]?\s*([0-9A-Za-z-]{5,})""")
    private val PRODUCT_LABEL = Regex("""상품명?\s*[:：]\s*([^\n,/]+)""")
    private val PRODUCT_BRACKET = Regex("""\[([^\]]{2,60})]""")
    private val PRODUCT_QUOTE = Regex("""[‘'"“]([^’'"”]{2,60})[’'"”]""")

    fun parse(appLabel: String, pkg: String, title: String, text: String): Parsed {
        val all = listOf(appLabel, title, text).joinToString(" ")
        // 유형은 앱 이름을 빼고 제목+본문으로만 판단 (앱 이름의 "주문" 같은 단어 때문에 오판 방지)
        val body = "$title $text".lowercase()

        val type = TYPE_RULES.firstOrNull { (_, words) -> words.any { body.contains(it.lowercase()) } }?.first ?: "기타"
        val isOrder = type != "기타" && type != "문의"

        var amount: Long? = AMOUNT_WON.find(all)?.let { m ->
            (m.groupValues[1].ifEmpty { m.groupValues[2] }).replace(",", "").toLongOrNull()
        }
        if (amount == null) {
            amount = AMOUNT_LABEL.find(all)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
        }

        val qty = QTY.find(all)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull()
        val orderNo = ORDER_NO.find(all)?.groupValues?.get(1) ?: ""
        val product = (PRODUCT_LABEL.find(text) ?: PRODUCT_BRACKET.find(text) ?: PRODUCT_QUOTE.find(text))
            ?.groupValues?.get(1)?.trim() ?: ""

        return Parsed(isOrder, shopName(appLabel, pkg), type, product, qty, amount, orderNo)
    }
}
