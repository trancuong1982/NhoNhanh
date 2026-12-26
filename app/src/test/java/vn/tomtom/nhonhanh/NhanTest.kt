package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.core.Suggest

class NhanTest {
    @Test fun nhanAnhBoThanhTrangThaiVaGonDung() {
        assertEquals("Bảng giá mâm lốp Pajero", Suggest.label("9:41 Viettel 4G\n87%\nBảng giá mâm lốp Pajero\nMâm 18 inch"))
        assertEquals("Serial ABX 778899", Suggest.label("Serial ABX 778899"))
        assertEquals("ABX778899", Suggest.label("--\nABX778899"))
        assertNull(Suggest.label("12:30\n85%\n..."))
        assertNull(Suggest.label(""))
        val dai = Suggest.label("Phiếu tiếp nhận bảo hành sản phẩm điện lạnh dân dụng khu vực phía Nam")!!
        assertTrue(dai, dai.length <= 43 && dai.endsWith("…") && dai.startsWith("Phiếu tiếp nhận bảo hành"))
    }
    /** Hai ảnh có dòng đầu khác nhau thì phân biệt được, và nhãn luôn lấy nguyên văn từ chữ trong ảnh. */
    @Test fun nhanLaNguyenVanTrongAnh() {
        for (s in listOf("Hóa đơn tiền điện tháng 11\nTổng: 850.000", "Đơn thuốc phòng khám An Bình\nNgày 02/10/2026")) { val n = Suggest.label(s)!!; assertTrue("$n không có trong ảnh", s.contains(n.trimEnd('…'))) }
    }
}
