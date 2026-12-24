package vn.tomtom.nhonhanh

import org.junit.Assert.*
import org.junit.Test
import vn.tomtom.nhonhanh.core.Days
import java.time.*

class NgayTest {
    private val vn = ZoneId.of("Asia/Ho_Chi_Minh"); private val kr = ZoneId.of("Asia/Seoul"); private val la = ZoneId.of("America/Los_Angeles")
    private fun ms(s: String, z: ZoneId) = LocalDateTime.parse(s).atZone(z).toInstant().toEpochMilli()
    private fun tu(n: Int, luc: String, z: ZoneId) = ms(luc, z).let { Days.since(n, Days.of(it, z), z) }

    @Test fun dungCaDaBao() {
        // 00:30 ngày 24/12 ở Việt Nam: bảy ngày là từ 00:00 ngày 18/12, không phải 07:00 ngày 16/12.
        assertEquals(ms("2026-12-18T00:00", vn), tu(7, "2026-12-24T00:30", vn))
        val cu = ms("2026-12-24T00:30", vn) / 86_400_000L * 86_400_000L - 7 * 86_400_000L
        assertEquals("công thức cũ đúng như báo cáo", ms("2026-12-16T07:00", vn), cu)
    }
    @Test fun truocVaSauNuaDem() {
        for (z in listOf(vn, kr, la)) {
            assertEquals(ms("2026-12-17T00:00", z), tu(7, "2026-12-23T23:59", z)); assertEquals(ms("2026-12-18T00:00", z), tu(7, "2026-12-24T00:00", z)); assertEquals(ms("2026-12-18T00:00", z), tu(7, "2026-12-24T23:59", z))
            assertEquals(ms("2026-11-25T00:00", z), tu(30, "2026-12-24T12:00", z)); assertEquals(ms("2025-12-25T00:00", z), tu(365, "2026-12-24T12:00", z))
        }
    }
    @Test fun doiMuiGioThiDoiMoc() {
        // Cùng một khoảnh khắc: ở Việt Nam còn 23:00 ngày 23, ở Seoul đã 01:00 ngày 24.
        val luc = ms("2026-12-23T23:00", vn); assertEquals(LocalDate.of(2026, 12, 23), Days.of(luc, vn)); assertEquals(LocalDate.of(2026, 12, 24), Days.of(luc, kr))
        assertEquals(ms("2026-12-17T00:00", vn), Days.since(7, Days.of(luc, vn), vn)); assertEquals(ms("2026-12-18T00:00", kr), Days.since(7, Days.of(luc, kr), kr))
    }
    @Test fun quaNgayDoiGioMuaHe() { assertEquals(ms("2026-03-05T00:00", la), tu(7, "2026-03-11T09:00", la)); assertEquals(6 * 24 - 1L, Duration.ofMillis(ms("2026-03-11T00:00", la) - tu(7, "2026-03-11T09:00", la)).toHours()) }
}
