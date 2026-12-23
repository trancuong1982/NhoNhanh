package vn.tomtom.nhonhanh.core

import java.time.Instant
import java.time.ZoneId

enum class Repeat(val label: String) { NONE("Một lần"), DAY("Mỗi ngày"), WEEK("Mỗi tuần"), MONTH("Mỗi tháng"), YEAR("Mỗi năm") }

/**
 * Lịch nhắc của một ghi nhớ. base là giờ gốc người dùng chọn, at là lần tới của chuỗi, snooze là lần nhắc lại sau.
 * due = đã tới hạn và chưa bấm Đã xem.
 */
data class Plan(val base: Long, val repeat: Repeat, val at: Long?, val snooze: Long? = null, val due: Boolean = false, val dueAt: Long? = null, val zone: String = ZoneId.systemDefault().id) {
    /** Thời điểm phải báo kế tiếp; chỉ có một, nên không bao giờ có hai lịch cho cùng một ghi nhớ. */
    val next: Long? get() = listOfNotNull(at, snooze).minOrNull()

    /** Gọi khi tới giờ hoặc khi khởi động lại. Nhiều lần lỡ chỉ gộp thành một lần báo. Trả về null nếu chưa tới hạn. */
    fun fire(now: Long, zone: ZoneId): Plan? {
        val n = next ?: return null
        if (n > now) return null
        val a = at
        return copy(at = if (a != null && a <= now) after(now, zone) else a, snooze = snooze?.takeIf { it > now }, due = true, dueAt = n)
    }

    /** Đổi múi giờ: 09:00 vẫn là 09:00 theo đồng hồ mới. Giờ nhắc sau là khoảng chờ thật nên giữ nguyên. */
    fun rezone(to: ZoneId): Plan {
        if (zone == to.id) return this
        val old = runCatching { ZoneId.of(zone) }.getOrDefault(to)
        fun Long.move() = Instant.ofEpochMilli(this).atZone(old).toLocalDateTime().atZone(to).toInstant().toEpochMilli()
        return copy(base = base.move(), at = at?.move(), zone = to.id)
    }

    fun seen() = copy(due = false, dueAt = null, snooze = null)
    /** Nhắc sau chỉ đặt snooze; base và at của chuỗi lặp không đổi. */
    fun later(until: Long) = copy(due = false, dueAt = null, snooze = until)

    /** Tính từ giờ gốc nên ngày 31 không bị trôi thành 28 sau tháng Hai. */
    private fun after(now: Long, zone: ZoneId): Long? {
        if (repeat == Repeat.NONE) return null
        val b = Instant.ofEpochMilli(base).atZone(zone)
        val t = Instant.ofEpochMilli(now).atZone(zone)
        var k = when (repeat) {
            Repeat.DAY -> java.time.temporal.ChronoUnit.DAYS.between(b, t)
            Repeat.WEEK -> java.time.temporal.ChronoUnit.WEEKS.between(b, t)
            Repeat.MONTH -> java.time.temporal.ChronoUnit.MONTHS.between(b, t)
            else -> java.time.temporal.ChronoUnit.YEARS.between(b, t)
        }.coerceAtLeast(0)
        while (true) {
            val x = when (repeat) { Repeat.DAY -> b.plusDays(k); Repeat.WEEK -> b.plusWeeks(k); Repeat.MONTH -> b.plusMonths(k); else -> b.plusYears(k) }
            val m = x.toInstant().toEpochMilli()
            if (m > now) return m
            k++
        }
    }
}
