package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.core.*
import java.time.ZoneId
import java.time.ZonedDateTime

class Core2Test {
    private val z = ZoneId.of("Asia/Ho_Chi_Minh")
    private fun t(y: Int, m: Int, d: Int, h: Int = 9) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, z).toInstant().toEpochMilli()

    @Test fun nhacMotLanChiBaoMotLan() {
        val p = Plan(t(2027, 1, 5), Repeat.NONE, t(2027, 1, 5))
        assertNull(p.fire(t(2027, 1, 4), z))
        val f = p.fire(t(2027, 1, 5), z)!!
        assertTrue(f.due); assertNull(f.next); assertNull(f.fire(t(2027, 2, 1), z))
    }
    @Test fun ngay31KhongBiTroi() {
        var p = Plan(t(2027, 1, 31), Repeat.MONTH, t(2027, 1, 31))
        p = p.fire(t(2027, 1, 31), z)!!; assertEquals(t(2027, 2, 28), p.at)
        p = p.fire(t(2027, 2, 28), z)!!; assertEquals(t(2027, 3, 31), p.at)
    }
    @Test fun tatMayLoNhieuLanChiGopMot() {
        val p = Plan(t(2027, 1, 1), Repeat.DAY, t(2027, 1, 1)).fire(t(2027, 1, 10, 12), z)!!
        assertEquals(t(2027, 1, 11), p.at); assertEquals(t(2027, 1, 1), p.dueAt)
    }
    @Test fun nhacSauKhongLamMatChuoiLap() {
        val p = Plan(t(2027, 1, 1), Repeat.WEEK, t(2027, 1, 1)).fire(t(2027, 1, 1), z)!!.later(t(2027, 1, 1, 10))
        assertEquals(t(2027, 1, 1, 10), p.next)
        val q = p.fire(t(2027, 1, 1, 10), z)!!.seen()
        assertEquals(t(2027, 1, 8), q.next)
    }
    @Test fun bangGiaDocTheoHang() {
        val s = Layout.rows(listOf(Line("3,4 tr", .7f, .201f, .9f, .24f), Line("265/60R18", .1f, .2f, .4f, .24f), Line("Kích cỡ", .1f, .1f, .3f, .14f)))
        assertEquals("Kích cỡ\n265/60R18  3,4 tr", s)
    }
    @Test fun luuViTriDongChu() {
        val a = listOf(Line("Mâm 18", .1f, .2f, .3f, .4f)); assertEquals(a, Layout.unpack(Layout.pack(a))); assertEquals(emptyList<Line>(), Layout.unpack(null))
    }
    @Test fun goiYKhongDeLenBanNguoiDung() {
        val all = listOf("Mua sắm", "Tài liệu")
        val s = Suggest.of("", "", "12:30\nBảng giá mâm lốp\nPajero 7 triệu", false, emptyList(), listOf("Pajero", "Nhà"), all)
        assertEquals("Bảng giá mâm lốp", s.title); assertEquals("Mua sắm", s.collection); assertEquals(listOf("Pajero"), s.tags)
        val k = Suggest.of("Tên tôi đặt", "", "Bảng giá", true, listOf("pajero"), listOf("Pajero"), all)
        assertNull(k.title); assertNull(k.collection); assertTrue(k.tags.isEmpty())
    }
}

class NhacTest {
    private val z = ZoneId.of("Asia/Ho_Chi_Minh")
    private fun t(y: Int, m: Int, d: Int, h: Int, zone: ZoneId = z) = ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test fun nhacSauKhongDoiGioGocNgay31() {
        val goc = t(2027, 1, 31, 9)
        val p = Plan(goc, Repeat.MONTH, goc, zone = z.id).fire(goc, z)!!.later(t(2027, 1, 31, 10))
        assertEquals(goc, p.base); assertEquals(t(2027, 2, 28, 9), p.at)
        val q = p.fire(t(2027, 1, 31, 10), z)!!
        assertEquals(t(2027, 2, 28, 9), q.at)
        assertEquals(t(2027, 3, 31, 9), q.seen().fire(t(2027, 2, 28, 9), z)!!.at)
    }
    @Test fun nhacSauVuotQuaKyKeKhongMatKy() {
        val goc = t(2027, 1, 1, 9)
        val p = Plan(goc, Repeat.DAY, goc, zone = z.id).fire(goc, z)!!.later(t(2027, 1, 2, 20))
        val q = p.fire(t(2027, 1, 2, 9), z)!!
        assertEquals(t(2027, 1, 3, 9), q.at); assertEquals(t(2027, 1, 2, 20), q.snooze)
    }
    @Test fun doiMuiGioGiuGioTreoTuong() {
        val tokyo = ZoneId.of("Asia/Tokyo"); val goc = t(2027, 1, 31, 9)
        val p = Plan(goc, Repeat.MONTH, goc, zone = z.id).rezone(tokyo)
        assertEquals(t(2027, 1, 31, 9, tokyo), p.at); assertEquals(t(2027, 2, 28, 9, tokyo), p.fire(p.at!!, tokyo)!!.at)
        assertEquals(goc, p.rezone(z).at)
    }
}
