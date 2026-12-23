package vn.tomtom.nhonhanh.core

data class Suggestion(val title: String?, val collection: String?, val tags: List<String>)

/** Gợi ý bằng từ khóa ngay trong máy. Chỉ là gợi ý: không tự áp dụng, người dùng bấm mới nhận. */
object Suggest {
    private val groups = listOf(
        "Mua sắm" to listOf("bao gia", "bang gia", "khuyen mai", "giam gia", "gia ban", "dat hang", "gio hang", "mua hang"),
        "Du lịch" to listOf("khach san", "ve may bay", "chuyen bay", "dat phong", "du lich", "homestay", "check in", "san bay"),
        "Công việc" to listOf("cuoc hop", "bien ban", "bao cao", "du an", "khach hang", "deadline", "ke hoach"),
        "Gia đình" to listOf("chia khoa", "ngan keo", "tu quan ao", "truong hoc", "hoc phi", "tu lanh", "phong khach"),
        "Tài liệu" to listOf("hop dong", "hoa don", "bao hanh", "huong dan su dung", "so seri", "serial", "giay to", "chung nhan"),
        "Ý tưởng" to listOf("y tuong", "giai phap", "sang kien"),
    )
    private val topics = listOf("Báo giá", "Hóa đơn", "Bảo hành", "Hợp đồng", "Số seri", "Thực đơn", "Hướng dẫn sử dụng", "Danh thiếp")

    fun of(title: String, body: String, seen: String, hasCollection: Boolean, have: List<String>, known: List<String>, collections: List<String>): Suggestion {
        val text = " " + Text.index("$title\n$body\n$seen") + " "
        fun has(k: String) = k.isNotEmpty() && text.contains(" $k ")
        val t = if (title.isNotBlank() || body.isNotBlank()) null else firstLine(seen)
        val g = if (hasCollection) null else groups.map { (n, k) -> n to k.count { has(it) } }.filter { it.second > 0 && it.first in collections }.maxByOrNull { it.second }?.first
        val mine = have.map { Text.index(it) }.toSet()
        // Ưu tiên tag người dùng đã từng đặt, để không sinh tag rác.
        val tags = (known + topics).distinctBy { Text.index(it) }.filter { Text.index(it) !in mine && has(Text.index(it)) }.take(4)
        return Suggestion(t, g, tags)
    }

    private fun firstLine(s: String): String? = s.lineSequence().map { it.trim() }
        .firstOrNull { l -> l.count { it.isLetter() } >= 5 && l.count { it.isLetter() } * 2 >= l.length && l.split(' ').size >= 2 }?.take(60)
}
