package vn.tomtom.nhonhanh.core

data class Suggestion(val title: String?, val collection: String?, val tags: List<String>)

/** Gợi ý bằng từ khóa ngay trong máy. Chỉ là gợi ý: không tự áp dụng, người dùng bấm mới nhận. */
object Suggest {
    private val groups = listOf(
        "Mua sắm" to listOf("bao gia", "bang gia", "khuyen mai", "giam gia", "gia ban", "dat hang", "gio hang", "mua hang", "hoa don", "tong cong", "thanh tien", "don hang"),
        "Du lịch" to listOf("khach san", "ve may bay", "chuyen bay", "dat phong", "du lich", "homestay", "check in", "san bay", "booking"),
        "Công việc" to listOf("cuoc hop", "bien ban", "bao cao", "du an", "khach hang", "deadline", "ke hoach"),
        "Gia đình" to listOf("chia khoa", "ngan keo", "tu quan ao", "truong hoc", "hoc phi", "tu lanh", "phong khach"),
        "Tài liệu" to listOf("hop dong", "bao hanh", "huong dan su dung", "so seri", "serial", "giay to", "chung nhan"),
        "Ý tưởng" to listOf("y tuong", "giai phap", "sang kien"),
    )
    private fun self(vararg n: String) = n.map { it to listOf(Text.index(it)) }
    private val topics = self("Báo giá", "Hóa đơn", "Bảo hành", "Hợp đồng", "Số seri", "Thực đơn", "Hướng dẫn sử dụng", "Danh thiếp") +
        listOf("Điện thoại" to listOf("dien thoai di dong", "smartphone", "imei", "iphone", "honor", "oppo", "xiaomi", "redmi", "galaxy"), "Vé" to listOf("ve may bay", "boarding pass", "ve tau", "ve xe"))
    /** Loại giấy tờ có thể đứng đầu tiêu đề. */
    private val papers = listOf("Hóa đơn", "Phiếu bảo hành", "Báo giá", "Phiếu thu", "Phiếu xuất kho", "Phiếu nhập kho", "Đơn hàng", "Hợp đồng")
    private val sums = Regex("\\b(tong|cong|thanh tien|tam tinh|thue|vat|giam gia|phi|tien|con lai|dat coc|thanh toan|phai tra|don gia|chiet khau)\\b")

    fun of(title: String, body: String, seen: String, hasCollection: Boolean, have: List<String>, known: List<String>, collections: List<String>): Suggestion {
        val text = " " + Text.index("$title\n$body\n$seen") + " "
        fun has(k: String) = k.isNotEmpty() && text.contains(" $k ")
        val t = if (title.isNotBlank() || body.isNotBlank()) null else name(seen) ?: firstLine(seen)
        val g = if (hasCollection) null else groups.map { (n, k) -> n to k.count { has(it) } }.filter { it.second > 0 && it.first in collections }.maxByOrNull { it.second }?.first
        val mine = have.map { Text.index(it) }.toSet()
        // Ưu tiên tag người dùng đã từng đặt, để không sinh tag rác.
        val tags = (known.map { it to listOf(Text.index(it)) } + topics).distinctBy { Text.index(it.first) }.filter { (n, k) -> Text.index(n) !in mine && k.any { has(it) } }.map { it.first }.take(4)
        return Suggestion(t, g, tags)
    }

    private val bar = Regex("^\\d{1,2}[:.]\\d{2}\\b.*|^[\\d\\s%:.,]+$")
    /** Nhãn ngắn cho ảnh chưa đặt tên, lấy nguyên văn từ chữ trong ảnh. Bỏ thanh trạng thái của ảnh màn hình. null: không có dòng nào đủ rõ. */
    fun label(seen: String): String? {
        val l = seen.lineSequence().map { it.trim().replace(Regex("\\s+"), " ") }.filter { it.isNotEmpty() && !bar.matches(it) }.toList(); val s = l.joinToString("\n")
        val t = (name(s) ?: firstLine(s) ?: l.firstOrNull { x -> x.count { it.isLetterOrDigit() } >= 4 })?.trim() ?: return null
        return if (t.length <= 42) t else t.take(42).let { c -> c.substringBeforeLast(' ', c).trimEnd(',', '.', ':', '-') } + "…"
    }

    /** "Hóa đơn HONOR Magic8 Pro": loại giấy tờ có trong chữ, ghép tên món ở dòng đầu tiên có giá. Cả hai đều phải có thật trong nguồn. */
    private fun name(seen: String): String? {
        val all = " " + Text.index(seen) + " "
        val paper = papers.firstOrNull { all.contains(" " + Text.index(it) + " ") } ?: return null
        for (l in seen.lineSequence().take(60)) {
            val m = Facts.of(listOf(Part(l))).firstOrNull { it.kind == FactKind.MONEY } ?: continue
            // Bỏ số tiền và số thứ tự ở đầu, chỉ còn tên món.
            val item = l.substringBefore(m.raw).trim { !it.isLetterOrDigit() && it != ')' }.replace(Regex("^\\d{1,2}[.)\\s]\\s*"), "").replace(Regex("\\s+"), " ")
            val k = Text.index(item)
            if (item.length !in 5..60 || item.count { it.isLetter() } < 5 || ' ' !in item || sums.containsMatchIn(k)) continue
            return if (k.contains(Text.index(paper))) item else "$paper $item"
        }
        return null
    }

    private fun firstLine(s: String): String? = s.lineSequence().map { it.trim() }
        .firstOrNull { l -> l.count { it.isLetter() } >= 5 && l.count { it.isLetter() } * 2 >= l.length && l.split(' ').size >= 2 }?.take(60)
}
