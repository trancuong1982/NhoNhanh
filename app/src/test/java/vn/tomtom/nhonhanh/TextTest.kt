package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.core.*

class TextTest {
    private fun marked(s: String, q: String) = Text.hits(s, Text.terms(q)).map { s.substring(it) }

    @Test fun boDauTiengViet() {
        assertEquals("gia mam pajero", Text.index("Giá mâm Pajero"))
        assertEquals("duong di da lat", Text.index("ĐƯỜNG đi Đà Lạt"))
    }
    @Test fun hoaDonHaiKieuDatDau() {
        assertEquals("hoa don", Text.index("hoá đơn"))
        assertEquals("hoa don", Text.index("hóa đơn"))
        assertEquals("hoa don", Text.index("ho\u0301a đơn"))
    }
    @Test fun maLopVaSeri() {
        assertEquals("265 60r18", Text.index("265/60R18"))
        assertEquals("\"265 60r18*\"", Text.match("265/60R18"))
        assertEquals("\"serial*\" \"12345*\"", Text.match("Serial 12345"))
    }
    @Test fun nguyenCum() = assertEquals("\"gia mam\" \"pajero*\"", Text.match("“giá mâm” Pajero"))
    @Test fun kyTuDacBietKhongPhaTruyVan() {
        assertEquals("", Text.match("\" * ( ) - \""))
        assertEquals("\"or*\" \"near*\"", Text.match("OR NEAR"))
    }
    @Test fun toSangDungChoTrongBanGoc() {
        assertEquals(listOf("giá", "mâm"), marked("Báo giá mâm đúc", "gia mam"))
        assertEquals(listOf("265/60R18"), marked("Lốp 265/60R18 mới", "265/60r18"))
        assertEquals(listOf("ho\u0301a"), marked("ho\u0301a đơn", "hoa"))
    }
    @Test fun khongKhopGiuaTu() = assertTrue(marked("chìa khóa", "hoa").isEmpty())
    @Test fun trichDoan() {
        val s = "a ".repeat(100) + "giá mâm 7 triệu" + " b".repeat(100)
        val x = Text.snippet(s, Text.terms("7 triệu"))!!
        assertTrue(x.startsWith("…") && x.endsWith("…") && x.contains("7 triệu"))
        assertNull(Text.snippet("không có", Text.terms("pajero")))
    }
    @Test fun tieuDeXepTruocNoiDung() {
        val t = Text.terms("pajero")
        assertTrue(Text.score(t, "pajero", "", "", "") > Text.score(t, "", "", "pajero", "pajero"))
    }
    @Test fun layDuongLink() {
        assertEquals("https://a.vn/x?b=1", Text.firstUrl("Xem https://a.vn/x?b=1."))
        assertNull(Text.firstUrl("không có link"))
    }
    @Test fun checklist() {
        assertEquals("☑ sữa\n☐ trứng", Checks.toggle("☐ sữa\n☐ trứng", 0))
        assertEquals("ghi chú", Checks.toggle("ghi chú", 0))
    }
    @Test fun loaiTepGiaMao() {
        assertEquals("application/octet-stream", Magic.mime("MZ khong phai anh".toByteArray(), "image/jpeg"))
        assertEquals("application/pdf", Magic.mime("%PDF-1.7".toByteArray(), "image/png"))
        assertEquals("text/plain", Magic.mime("xin chao".toByteArray(), "text/plain"))
    }
}
