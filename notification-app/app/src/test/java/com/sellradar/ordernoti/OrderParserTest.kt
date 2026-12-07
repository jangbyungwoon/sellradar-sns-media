package com.sellradar.ordernoti

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderParserTest {

    @Test fun smartstoreNewOrder() {
        val p = OrderParser.parse(
            "스마트스토어센터", "com.naver.smartstore", "신규주문 알림",
            "[무선 블루투스 이어폰] 2개 주문이 들어왔습니다. 결제금액 39,800원 주문번호 2026112612345"
        )
        assertTrue(p.isOrder)
        assertEquals("스마트스토어", p.shop)
        assertEquals("신규주문", p.type)
        assertEquals("무선 블루투스 이어폰", p.product)
        assertEquals(2, p.qty)
        assertEquals(39800L, p.amount)
        assertEquals("2026112612345", p.orderNo)
    }

    @Test fun coupangLabelsAndWonSign() {
        val p = OrderParser.parse("쿠팡 Wing", "com.coupang.wing", "주문 접수", "상품명: 텀블러 500ml / 수량 3 / 합계 ₩45,000")
        assertEquals("쿠팡", p.shop)
        assertEquals("신규주문", p.type)
        assertEquals("텀블러 500ml", p.product)
        assertEquals(3, p.qty)
        assertEquals(45000L, p.amount)
    }

    @Test fun cancelBeatsOrderKeyword() {
        val p = OrderParser.parse("스마트스토어센터", "x", "취소요청", "주문번호 2026112699999 고객이 취소를 요청했습니다.")
        assertEquals("취소", p.type)
        assertTrue(p.isOrder)
        assertEquals("2026112699999", p.orderNo)
    }

    @Test fun inquiryIsNotOrder() {
        val p = OrderParser.parse("스마트스토어센터", "x", "상품문의", "새 문의가 등록되었습니다.")
        assertEquals("문의", p.type)
        assertFalse(p.isOrder)
    }

    @Test fun chatMessageIsNotOrder() {
        val p = OrderParser.parse("카카오톡", "com.kakao.talk", "홍길동", "내일 점심 어때?")
        assertFalse(p.isOrder)
        assertFalse(OrderParser.looksLikeSellerApp("카카오톡", "com.kakao.talk"))
    }

    @Test fun appNameWithOrderWordDoesNotForceOrder() {
        val p = OrderParser.parse("주문관리", "x", "공지", "시스템 점검 안내")
        assertFalse(p.isOrder)
    }

    @Test fun xQuantity() {
        val p = OrderParser.parse("쿠팡 Wing", "x", "주문", "텀블러 x2 결제완료 12,000원")
        assertEquals(2, p.qty)
        assertEquals(12000L, p.amount)
    }

    @Test fun sellerAppDetection() {
        assertTrue(OrderParser.looksLikeSellerApp("스마트스토어센터", "com.naver.smartstore"))
        assertTrue(OrderParser.looksLikeSellerApp("쿠팡 Wing", "com.coupang.wing"))
        assertFalse(OrderParser.looksLikeSellerApp("유튜브", "com.google.android.youtube"))
    }
}
