package vn.tomtom.nhonhanh.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Mốc ngày theo lịch của máy. Không bao giờ dùng nửa đêm UTC làm đầu ngày. */
object Days {
    fun of(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
    /** Khoảnh khắc đầu tiên của ngày d ở múi giờ zone. Nơi đổi giờ mùa hè vẫn đúng. */
    fun start(d: LocalDate, zone: ZoneId): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    /** n ngày gần đây, gồm hôm nay: 7 là hôm nay và sáu ngày trước. */
    fun since(n: Int, today: LocalDate, zone: ZoneId): Long = start(today.minusDays(n - 1L), zone)
}
