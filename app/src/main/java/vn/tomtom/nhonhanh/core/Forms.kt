package vn.tomtom.nhonhanh.core

import java.time.LocalDate

/** Một ô trong mẫu. kind: loại thông tin để có thao tác nhanh; null là chữ thường. long: ô nhiều dòng. */
class Slot(val key: String, val label: String, val kind: FactKind? = null, val long: Boolean = false)

/**
 * Mẫu chỉ là vài ô gợi sẵn trên một ghi nhớ bình thường. Không ô nào bắt buộc.
 * Ô cùng ý nghĩa dùng chung key giữa các mẫu, nên đổi mẫu thì giá trị đi theo; ô mẫu mới không có vẫn được giữ và hiện ở dưới.
 */
enum class Form(val code: String, val label: String, val slots: List<Slot>, private val words: List<String>) {
    CONTACT("contact", "Danh thiếp", listOf(Slot("name", "Tên"), Slot("company", "Công ty"), Slot("phone", "Điện thoại", FactKind.PHONE), Slot("email", "Email", FactKind.EMAIL), Slot("place", "Địa chỉ", FactKind.ADDRESS)), listOf("danh thiep")),
    PURCHASE("purchase", "Hóa đơn, mua sắm", listOf(Slot("name", "Tên món"), Slot("price", "Giá", FactKind.MONEY), Slot("date", "Ngày mua", FactKind.DATE), Slot("place", "Nơi mua", FactKind.ADDRESS), Slot("code", "Mã đơn, số hóa đơn", FactKind.ORDER)), listOf("hoa don", "don hang", "thanh tien", "phieu thu")),
    WARRANTY("warranty", "Bảo hành", listOf(Slot("name", "Thiết bị"), Slot("code", "Số serial", FactKind.SERIAL), Slot("date", "Ngày mua", FactKind.DATE), Slot("expires", "Ngày hết hạn", FactKind.DATE), Slot("phone", "Số bảo hành", FactKind.PHONE)), listOf("bao hanh", "warranty")),
    MEETING("meeting", "Cuộc họp", listOf(Slot("name", "Chủ đề"), Slot("date", "Ngày họp", FactKind.DATE), Slot("content", "Nội dung chính", long = true), Slot("todo", "Việc cần nhớ", long = true)), listOf("cuoc hop", "bien ban hop")),
    PAPER("paper", "Tài liệu quan trọng", listOf(Slot("name", "Tên tài liệu"), Slot("code", "Số, mã", FactKind.DOC), Slot("date", "Ngày cấp", FactKind.DATE), Slot("expires", "Ngày hết hạn", FactKind.DATE)), listOf("hop dong", "chung nhan", "giay phep")),
    TRIP("trip", "Du lịch", listOf(Slot("name", "Chuyến đi"), Slot("place", "Địa điểm", FactKind.ADDRESS), Slot("date", "Ngày đi", FactKind.DATE), Slot("code", "Mã đặt chỗ", FactKind.ORDER), Slot("link", "Link", FactKind.URL)), listOf("khach san", "ve may bay", "dat phong", "booking", "homestay"));

    fun slot(key: String) = slots.firstOrNull { it.key == key }

    companion object {
        fun of(code: String?) = entries.firstOrNull { it.code == code }
        /** Mẫu hợp với nội dung nhất, hoặc null. Bảo hành xét trước hóa đơn vì phiếu bảo hành thường ghi cả hai. */
        fun fit(text: String): Form? { val t = " " + Text.index(text) + " "; return listOf(WARRANTY, CONTACT, TRIP, MEETING, PAPER, PURCHASE).firstOrNull { f -> f.words.any { t.contains(" $it ") } } }

        /** Gợi ý cho các ô còn trống, lấy từ thông tin nhận ra. Mỗi thông tin chỉ dùng cho một ô, thiếu chắc chắn thì không gợi ý. */
        fun fill(f: Form, have: Map<String, String>, facts: List<Fact>): Map<String, Fact> {
            val left = facts.filter { it.doubt == null && have.values.none { v -> Text.index(v) == Text.index(it.value) } }.toMutableList(); val out = LinkedHashMap<String, Fact>()
            for (s in f.slots) {
                if (s.kind == null || !have[s.key].isNullOrBlank()) continue
                val x = left.firstOrNull { g -> when {
                    s.key == "expires" -> g.label == "Ngày hết hạn"
                    s.kind == FactKind.DATE -> g.kind == FactKind.DATE && g.label != "Ngày hết hạn"
                    s.key == "code" -> g.kind == s.kind || s.kind != FactKind.SERIAL && g.kind in setOf(FactKind.ORDER, FactKind.DOC)
                    else -> g.kind == s.kind
                } } ?: continue
                out[s.key] = x; left -= x
            }
            return out
        }
    }
}

/** Gợi ý ngày nhắc từ một ngày hết hạn hoặc ngày hẹn. */
object Hint {
    /** Nhắc trước bao nhiêu ngày thì còn kịp; ngày đã qua thì không có lựa chọn nào. */
    fun before(day: LocalDate, today: LocalDate): List<Pair<String, LocalDate>> =
        listOf("Trước 30 ngày" to day.minusDays(30), "Trước 7 ngày" to day.minusDays(7), "Đúng ngày" to day).filter { it.second.isAfter(today) }
}
