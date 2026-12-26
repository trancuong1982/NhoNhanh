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
        assertEquals(mapOf("serial" to "QW778899", "bought" to "01/02/2026", "expires" to "01/02/2028", "support" to "19001234"), Form.fill(Form.WARRANTY, emptyMap(), x).mapValues { it.value.value })
        assertFalse("ô đã điền thì không gợi ý đè", "serial" in Form.fill(Form.WARRANTY, mapOf("serial" to "ABC"), x))
        assertTrue("ngày thiếu năm không được điền sẵn", "expires" !in Form.fill(Form.WARRANTY, emptyMap(), f("Hạn bảo hành 01/02")))
        assertTrue("chỉ có ngày hết hạn thì không đem điền vào ngày mua", "bought" !in Form.fill(Form.WARRANTY, emptyMap(), f("Hạn bảo hành 01/02/2028")))
        assertEquals("một thông tin không điền vào hai ô", 1, Form.fill(Form.TRIP, emptyMap(), f("Booking ABCD12")).size)
    }
    @Test fun chiOCungYNghiaMoiChungKey() {
        val chung = Form.entries.flatMap { f -> f.slots.map { it.key to f } }.groupBy({ it.first }, { it.second }).filterValues { it.size > 1 }
        assertEquals(mapOf("item" to setOf(Form.PURCHASE, Form.WARRANTY), "bought" to setOf(Form.PURCHASE, Form.WARRANTY), "expires" to setOf(Form.WARRANTY, Form.PAPER)), chung.mapValues { it.value.toSet() })
        assertTrue("key cũ dùng chung khác nghĩa không được quay lại", Form.entries.flatMap { it.slots }.none { it.key in setOf("name", "code", "date", "place") })
        assertEquals(FactKind.PHONE, Form.kindOf("support")); assertNull(Form.kindOf("item"))
        assertTrue("ngày mua không gợi ý làm ngày họp", Form.fill(Form.MEETING, emptyMap(), f("Ngày mua 01/02/2026")).isEmpty()); assertTrue("mã đặt chỗ không gợi ý làm mã đơn", Form.fill(Form.PURCHASE, emptyMap(), f("Booking ABCD12")).isEmpty()); assertEquals(setOf("order"), Form.fill(Form.PURCHASE, emptyMap(), f("Số hóa đơn: HD001234")).keys)
    }
    @Test fun doiChieuNguon() {
        fun t(raw: String?, parts: List<Part>, fromFile: Boolean = false, file: String? = null, page: Int = 0, cho: Set<String> = emptySet()) = Facts.trace(raw, fromFile, file, page, parts, cho)
        val g = Part("gọi 0903 123 456 nhé"); assertEquals(Trace.TEXT, t("0903 123 456", listOf(g)).at); assertEquals("đổi một số", Trace.CHANGED, t("0903 123 456", listOf(Part("gọi 0903 123 457"))).at); assertEquals("thêm một số ở cuối", Trace.CHANGED, t("0903 123 456", listOf(Part("gọi 0903 123 4567"))).at)
        assertEquals("ngày đã thêm năm", Trace.CHANGED, t("25/12", listOf(Part("hẹn đến 25/12/2027"))).at); assertEquals("đổi chữ khác không ảnh hưởng", Trace.TEXT, t("0903 123 456", listOf(Part("sđt mới của thợ: 0903 123 456"))).at)
        assertEquals(Spot(Trace.FILE, "a", 2), t("QW778899", listOf(Part(""), Part("Serial QW778899", "a", 2)), true, "a", 2)); assertEquals("trang nguồn đã sửa khác", Spot(Trace.CHANGED, "a", 2), t("QW778899", listOf(Part("Serial QW778898", "a", 2)), true, "a", 2)); assertEquals("trang đã có chữ khác thì không được coi là đang chờ", Trace.CHANGED, t("QW778899", listOf(Part("Serial QW778898", "a", 2)), true, "a", 2, setOf("a")).at); assertEquals("đang đọc lại thì chưa kết luận", Trace.WAIT, t("QW778899", emptyList(), true, "a", 2, setOf("a")).at)
        assertEquals("tệp đã bỏ", Trace.GONE, t("QW778899", listOf(Part("không có")), true).at); assertEquals("tệp bỏ nhưng ảnh khác cũng có", Spot(Trace.FILE, "b", 0), t("QW778899", listOf(Part("Serial QW778899", "b")), true)); assertEquals("tự gõ thì không có nguồn", Trace.NONE, t(null, listOf(g)).at)
    }
    @Test fun soKhopDuVaKhopMotPhan() {
        fun du(q: String, s: String) = Text.codes(q).let { l -> l.isNotEmpty() && Text.wholes(s).let { h -> l.any { h.containsAll(it) } } }
        for ((q, s) in listOf("778899" to "Serial 778899.", "0903123456" to "LH 0903 123 456", "0903 123 456" to "0903123456", "0903.123.456" to "gọi 0903 123 456", "abx778899" to "Serial ABX 778899", "abx 778899" to "ABX-778899", "3400000" to "tổng 3.400.000đ", "778899" to "ABX 778899", "0903123456" to "0903123456 123 Lê Lợi")) assertTrue("$q trong '$s'", du(q, s))
        for ((q, s) in listOf("778899" to "Serial 7788990", "0903123" to "0903 123 456", "0903 123" to "0903 123 456", "778899" to "778899-01", "qw7788" to "QW778899", "090312345" to "0903123456")) assertFalse("$q trong '$s'", du(q, s))
        for (q in listOf("2027", "iphone 15", "pajero", "\"778899\"")) assertTrue(q, Text.codes(q).isEmpty())
    }
    @Test fun nhacTruocChiKhiConKip() {
        val nay = LocalDate.of(2027, 1, 10); fun t(d: LocalDate) = Hint.before(d, nay).map { it.first }
        assertEquals(listOf("Trước 30 ngày", "Trước 7 ngày", "Đúng ngày"), t(nay.plusDays(60))); assertEquals(listOf("Trước 7 ngày", "Đúng ngày"), t(nay.plusDays(30))); assertEquals(listOf("Đúng ngày"), t(nay.plusDays(7))); assertTrue(t(nay).isEmpty()); assertTrue(t(nay.minusDays(1)).isEmpty())
    }
}
