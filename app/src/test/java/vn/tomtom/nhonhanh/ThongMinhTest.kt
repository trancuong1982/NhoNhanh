package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.core.*

/** Nhận diện thông tin, gợi ý và tìm gần đúng. Mọi mẫu đều là dữ liệu giả. */
class ThongMinhTest {
    private fun nhan(s: String) = Facts.of(listOf(Part(s)))
    private fun mot(s: String, k: FactKind, v: String, nghi: String? = null) { val f = nhan(s).filter { it.kind == k }; assertEquals(s, listOf(v), f.map { it.value }); assertEquals(s, nghi, f[0].doubt) }
    private fun khong(s: String, k: FactKind? = null) = assertTrue("$s -> ${nhan(s)}", nhan(s).none { k == null || it.kind == k })

    @Test fun soDienThoai() {
        for (s in listOf("0903 123 456", "0903.123.456", "0903-123-456", "0903123456", "+84 903 123 456")) mot("Gọi $s nhé", FactKind.PHONE, "0903123456")
        mot("028 3822 1234", FactKind.PHONE, "02838221234"); mot("hotline 1900 1234", FactKind.PHONE, "19001234")
        for (s in listOf("0903 123 4567 89", "0103123456", "12345678901", "Giá 1.900.000", "03/12/2026", "version 0.4.2.10")) khong(s, FactKind.PHONE)
    }
    @Test fun ngayThieuNamKhongTuDien() {
        mot("Hạn bảo hành: 25/12/2027", FactKind.DATE, "25/12/2027"); assertEquals("Ngày hết hạn", nhan("Hạn bảo hành: 25/12/2027")[0].label)
        mot("ngày 5 tháng 3 năm 2027", FactKind.DATE, "05/03/2027"); mot("BH đến 25/12", FactKind.DATE, "25/12", "Thiếu năm"); mot("6 tháng 7", FactKind.DATE, "06/07", "Thiếu năm"); mot("HSD 05/11/27", FactKind.DATE, "05/11/2027", "Năm viết tắt")
        for (s in listOf("tỉ lệ 1/2 cốc", "31/02/2027", "25/13/2027", "địa chỉ 12/5", "bản 1.2.3")) khong(s, FactKind.DATE)
        assertNull(Facts.day("25/12")); assertNull(Facts.day("31/02/2027")); assertEquals(2027, Facts.day("5/3/2027")!!.year)
    }
    @Test fun soTienGiuNguyenCachViet() {
        mot("HONOR Magic8 Pro – 20.500.000đ", FactKind.MONEY, "20.500.000đ"); mot("Mâm 18: 7,0 tr", FactKind.MONEY, "7,0 tr"); mot("chốt 7tr5", FactKind.MONEY, "7tr5"); mot("Tổng cộng 1.234.567", FactKind.MONEY, "1.234.567"); mot("$ 25.50", FactKind.MONEY, "$ 25.50")
        assertEquals(listOf("3,4 tr", "7,0 tr"), nhan("Lốp 265/60R18  3,4 tr\nMâm 18: 7,0 tr\n7 cái").map { it.value })
        for (s in listOf("3.400.000 không có từ dẫn", "5 d", "điểm 9,5", "10 cái")) khong(s, FactKind.MONEY)
    }
    @Test fun maVaSerialCanTuDan() {
        mot("Serial ABX 778899", FactKind.SERIAL, "ABX 778899"); mot("Số serial:\nSN12345X9", FactKind.SERIAL, "SN12345X9"); mot("Mã đơn hàng: SPXVN0123456789", FactKind.ORDER, "SPXVN0123456789"); mot("Model: UA55AU7700", FactKind.MODEL, "UA55AU7700"); mot("Hợp đồng số: 12/2026/HDKT", FactKind.DOC, "12/2026/HDKT")
        mot("STK: 0071 0001 23456", FactKind.ACCOUNT, "0071000123456"); assertEquals("số tài khoản không bị coi là điện thoại", 1, nhan("STK 0903123456").size)
        for (s in listOf("778899", "serial number của máy", "đơn hàng đã giao", "model mới nhất", "tk 12")) khong(s)
        // Hai serial gần giống nhau là hai thông tin khác nhau.
        assertEquals(listOf("778899AB", "778898AB"), nhan("Serial 778899AB\nSerial 778898AB").map { it.value })
    }
    @Test fun diaChiEmailLink() {
        mot("Địa chỉ: 12/5 Lê Lợi, P. Bến Nghé, Q.1, TP.HCM ĐT: 0903123456", FactKind.ADDRESS, "12/5 Lê Lợi, P. Bến Nghé, Q.1, TP.HCM"); mot("99 đường 7, phường An Phú, TP Thủ Đức", FactKind.ADDRESS, "99 đường 7, phường An Phú, TP Thủ Đức")
        khong("nhà 3 phòng quận nào cũng được"); mot("Email a.b@vi-du.com.vn", FactKind.EMAIL, "a.b@vi-du.com.vn"); mot("xem www.vi-du.vn/a?b=1.", FactKind.URL, "https://www.vi-du.vn/a?b=1")
        for (s in listOf("https://nganhang.vn@lua-dao.com/x", "http://a", "javascript:alert(1)", "https://vi-du")) khong(s)
    }
    @Test fun nguonDungAnhDungTrangVaKhongLap() {
        val f = Facts.of(listOf(Part("gọi 0903123456"), Part("LH 0903 123 456\nSerial ABX778899", "anh2"), Part("Hạn 01/02/2027", "pdf", 3)))
        assertEquals(listOf(null, "anh2", "pdf"), f.map { it.file }); assertEquals(3, f[2].page)
        // Chữ tổ hợp và chữ dựng sẵn cho cùng kết quả.
        assertEquals(nhan("Địa chỉ: 12 Lê Lợi, Quận 1").map { it.value }, nhan(java.text.Normalizer.normalize("Địa chỉ: 12 Lê Lợi, Quận 1", java.text.Normalizer.Form.NFD)).map { it.value })
    }
    @Test fun nguoiDungSuaPhaiHopLe() {
        assertEquals("0903123456", Facts.clean(FactKind.PHONE, " 0903 123 456 ")); assertNull(Facts.clean(FactKind.PHONE, "O903123")); assertNull(Facts.clean(FactKind.DATE, "25/12")); assertEquals("05/03/2027", Facts.clean(FactKind.DATE, "5/3/2027")); assertNull(Facts.clean(FactKind.URL, "intent://x")); assertNull(Facts.clean(FactKind.MONEY, "  "))
    }
    @Test fun goiYHoaDon() {
        val all = listOf("Mua sắm", "Tài liệu", "Gia đình")
        val s = Suggest.of("", "", "HÓA ĐƠN BÁN HÀNG\nNgày 24/12/2026\n1. HONOR Magic8 Pro – 20.500.000đ\nTổng cộng 20.500.000đ", false, emptyList(), emptyList(), all)
        assertEquals("Hóa đơn HONOR Magic8 Pro", s.title); assertEquals("Mua sắm", s.collection); assertEquals(listOf("Hóa đơn", "Điện thoại"), s.tags)
        assertNull("đã có nội dung thì không gợi ý tiêu đề", Suggest.of("", "của tôi", "HÓA ĐƠN\nHONOR Magic8 Pro 20.500.000đ", false, emptyList(), emptyList(), all).title)
    }
    @Test fun cachVietKhac() {
        fun c(q: String) = Text.spellings(q).map { l -> l.map { it.text } }
        assertTrue(listOf("0903123456") in c("0903 123 456")); assertTrue(listOf("abx 778899") in c("ABX778899")); assertTrue(listOf("abx778899") in c("abx 778899")); assertTrue(c("gia mam pajero").isEmpty()); assertTrue(c("\"0903 123 456\"").isEmpty())
        assertTrue(Text.book("LH 0903 123 456, giá 3.400.000").endsWith("0903123456 3400000")); assertEquals(Text.index("Lốp 265/60R18"), Text.book("Lốp 265/60R18"))
        val s = "Giá 3.400.000 đồng"; assertEquals(listOf(4..12), Text.hits(s, Text.terms("3400000")))
    }
    @Test fun goSaiChiChoTuDai() {
        assertEquals(1, Text.typos("pajero", "pajreo", 2)); assertEquals(1, Text.typos("pajero", "pajro", 1)); assertEquals(2, Text.typos("honor", "hanoi", 1)); assertEquals(0, Text.typos("a", "a", 0))
        fun n(s: String) = Text.slack(Text.terms(s).single())
        assertEquals(1, n("pajero")); assertEquals(2, n("samsungvn")); for (s in listOf("778899", "mam", "r18xx", "0903123456", "\"pajero\"", "abx778899")) assertEquals(s, 0, n(s))
    }
}
