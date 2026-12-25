package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.core.*
import java.time.LocalDate

class MauTest {
    private fun f(s: String) = Facts.of(listOf(Part(s)))
    @Test fun chonMauHopNoiDung() {
        assertEquals(Form.WARRANTY, Form.fit("Phiếu bảo hành\nHóa đơn số 12")); assertEquals(Form.PURCHASE, Form.fit("HOÁ ĐƠN bán hàng")); assertEquals(Form.TRIP, Form.fit("Đặt phòng khách sạn")); assertNull(Form.fit("đôi giày số 42")); assertNull(Form.of("la")); assertNull(Form.of(null))
    }
    @Test fun goiYDungOKhongDungLaiKhongDienPhanThieu() {
        val x = f("Tủ lạnh serial QW778899\nNgày mua 01/02/2026\nHạn bảo hành 01/02/2028\nTổng đài 1900 1234")
        assertEquals(mapOf("code" to "QW778899", "date" to "01/02/2026", "expires" to "01/02/2028", "phone" to "19001234"), Form.fill(Form.WARRANTY, emptyMap(), x).mapValues { it.value.value })
        assertFalse("ô đã điền thì không gợi ý đè", "code" in Form.fill(Form.WARRANTY, mapOf("code" to "ABC"), x))
        assertTrue("ngày thiếu năm không được điền sẵn", "expires" !in Form.fill(Form.WARRANTY, emptyMap(), f("Hạn bảo hành 01/02")))
        assertTrue("chỉ có ngày hết hạn thì không đem điền vào ngày mua", "date" !in Form.fill(Form.WARRANTY, emptyMap(), f("Hạn bảo hành 01/02/2028")))
        assertEquals("một thông tin không điền vào hai ô", 1, Form.fill(Form.TRIP, emptyMap(), f("Booking ABCD12")).size)
    }
    @Test fun nhacTruocChiKhiConKip() {
        val nay = LocalDate.of(2027, 1, 10); fun t(d: LocalDate) = Hint.before(d, nay).map { it.first }
        assertEquals(listOf("Trước 30 ngày", "Trước 7 ngày", "Đúng ngày"), t(nay.plusDays(60))); assertEquals(listOf("Trước 7 ngày", "Đúng ngày"), t(nay.plusDays(30))); assertEquals(listOf("Đúng ngày"), t(nay.plusDays(7))); assertTrue(t(nay).isEmpty()); assertTrue(t(nay.minusDays(1)).isEmpty())
    }
}
