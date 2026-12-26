package vn.tomtom.nhonhanh.core

import java.time.LocalDate

/** Loại thông tin app nhận ra được. code: tên lưu trong sổ, không đổi. */
enum class FactKind(val code: String, val label: String) {
    PHONE("phone", "Số điện thoại"), EMAIL("email", "Email"), URL("url", "Link"), ADDRESS("address", "Địa chỉ"), DATE("date", "Ngày"), MONEY("money", "Số tiền"),
    SERIAL("serial", "Số serial"), MODEL("model", "Mã sản phẩm"), ORDER("order", "Mã đơn hàng"), DOC("doc", "Số giấy tờ"), ACCOUNT("account", "Số tài khoản");
    companion object { fun of(c: String) = entries.firstOrNull { it.code == c } }
}

/** Một đoạn chữ nguồn. file null: phần người dùng viết; page: trang PDF, ảnh là 0. */
data class Part(val text: String, val file: String? = null, val page: Int = 0)

/**
 * Một thông tin tìm thấy trong nguồn. raw: đúng chữ trong nguồn. value: dạng để dùng (số điện thoại bỏ dấu cách, ngày đủ dd/MM/yyyy).
 * doubt: lý do chưa dùng ngay được, ví dụ ngày thiếu năm. App không tự điền phần thiếu.
 */
data class Fact(val kind: FactKind, val value: String, val raw: String, val label: String = kind.label, val doubt: String? = null, val file: String? = null, val page: Int = 0) {
    val key get() = Facts.key(kind.code, raw)
}

/** Nguồn của một thông tin đã lưu hiện ra sao. WAIT: tệp nguồn đang được đọc lại nên chưa kết luận. CHANGED: chữ nguồn đã khác. GONE: tệp nguồn đã bị bỏ. */
enum class Trace { NONE, TEXT, FILE, WAIT, CHANGED, GONE }
data class Spot(val at: Trace, val file: String? = null, val page: Int = 0) { val lost get() = at == Trace.CHANGED || at == Trace.GONE }

/** Nhận ra thông tin bằng luật, chạy trong máy. Chỉ lấy chữ có thật trong nguồn; mã và số cần có từ dẫn đi kèm mới nhận. */
object Facts {
    fun key(kind: String, raw: String) = kind + ":" + Text.index(raw)

    // Mỗi ký tự gốc ứng với đúng một ký tự đã bỏ dấu, nên vị trí tìm được trên bản bỏ dấu dùng thẳng cho bản gốc.
    private fun flat(s: String): String { val b = StringBuilder(s.length); for (c in s) b.append(Text.fold(c.toString()).firstOrNull() ?: ' '); return b.toString() }

    private val email = Regex("[a-z0-9][a-z0-9._%+-]*@[a-z0-9-]+(?:\\.[a-z0-9-]+)*\\.[a-z]{2,}")
    private val url = Regex("(?:https?://|www\\.)[^\\s<>\"'|]+")
    private val dmy = Regex("(?<![\\d/.,-])(\\d{1,2})\\s?([/.-])\\s?(\\d{1,2})\\s?\\2\\s?(\\d{4}|\\d{2})(?![\\d/]|[.,-]\\d)")
    private val ymd = Regex("(?<![\\d/.-])(\\d{4})-(\\d{2})-(\\d{2})(?![\\d-])")
    private val words = Regex("(?:ngay\\s+)?(?<!\\d)(\\d{1,2})\\s+thang\\s+(\\d{1,2})(?:\\s*,?\\s*nam\\s+(\\d{4}))?(?!\\d)")
    private val dm = Regex("(?<![\\d/.,-])(\\d{1,2})/(\\d{1,2})(?![\\d/]|[.,-]\\d)")
    private val dayWord = Regex("\\b(ngay|han|hsd|exp|den|truoc|tu|mua|hen|lich|khoi hanh|nhan phong|tra phong)\\b[^\\n]{0,24}$")
    private val phone = Regex("(?<![\\d.,/-])(?:(?:0|\\+84[ .-]?)[35789](?:[ .-]?\\d){8}|(?:0|\\+84[ .-]?)2(?:[ .-]?\\d){9}|1[89]00[ .-]?\\d{4}(?:[ .-]?\\d{2})?)(?!\\d|[.,/-]\\d)")
    private const val NUM = "\\d{1,3}(?:[.,]\\d{3})+|\\d+(?:[.,]\\d{1,2})?"
    private val money = Regex("(?<![\\d.,/-])(?:($NUM) ?(vnd|dong|trieu|tr|nghin|ngan|ty|usd|d|₫|k)(?![a-z])(\\d{1,3}(?![\\d.,]))?|(\\$) ?($NUM))")
    private val bare = Regex("(?<![\\d.,/-])\\d{1,3}(?:([.,])\\d{3})(?:\\1\\d{3})*(?![\\d.,/-]*\\d)")
    private val price = Regex("\\b(gia|tong|thanh tien|thanh toan|so tien|phai tra|tam tinh|dat coc)\\b[^\\n]{0,40}$")

    private const val SEP = "[ \\t]*[:#.=]?[ \\t]*\\n?[ \\t]*"
    private class Lead(val kind: FactKind, words: String, val label: String = kind.label) { val re = Regex("(?<![a-z0-9])(?:$words)(?![a-z0-9])$SEP") }
    private val leads = listOf(
        Lead(FactKind.SERIAL, "serial(?: number| no\\.?| num)?|s/n|so se ?ri(?:al)?|se ?ri(?: so)?"), Lead(FactKind.SERIAL, "imei ?[12]?|so imei", "Số IMEI"), Lead(FactKind.SERIAL, "so khung", "Số khung"), Lead(FactKind.SERIAL, "so may", "Số máy"),
        Lead(FactKind.ORDER, "ma don(?: hang)?|so don hang|don hang(?: so)?|order(?: id| no\\.?| number)?|ma van don"), Lead(FactKind.ORDER, "booking(?: code| id| no\\.?)?|ma dat (?:cho|phong|ve)|pnr", "Mã đặt chỗ"),
        Lead(FactKind.DOC, "so hop dong|hop dong so", "Số hợp đồng"), Lead(FactKind.DOC, "so hoa don|hoa don so|invoice no\\.?", "Số hóa đơn"), Lead(FactKind.DOC, "so phieu|ma phieu|phieu so|so bao hanh|ma bao hanh", "Số phiếu"), Lead(FactKind.DOC, "ma tai lieu|so tai lieu|so cong van"),
        Lead(FactKind.MODEL, "model|ma san pham|ma sp|sku|part no\\.?|p/n|ma linh kien"))
    private val account = Regex("(?<![a-z0-9])(?:so tai khoan|so tk|stk|tai khoan(?: so)?|tk|account(?: no\\.?| number)?)(?![a-z0-9])$SEP(\\d(?:[ .-]?\\d){5,18})(?!\\d)")
    private val code = Regex("[A-Z0-9](?:[A-Z0-9]|[-/_.](?=[A-Z0-9])){2,39}")

    private val addressLead = Regex("(?<![a-z0-9])(?:dia chi|address|d/c|đ/c)(?![a-z0-9])[ \\t]*[:.-]?[ \\t]*")
    private val place = Regex("(?<![a-z0-9])(?:duong|pho|phuong|quan|huyen|thi xa|thi tran|xa|ap|tinh|thanh pho|tp|ngo|hem|to dan pho|khu pho|kdt|chung cu|toa nha|[qp]\\.? ?\\d{1,2})(?![a-z0-9])")
    private val house = Regex("(?<![\\d.,])(?:so )?\\d{1,4}[a-z]?(?:/\\d{1,4}[a-z]?)*[ ,]+(?!thang|nam|ngay|gio|trieu|tr\\b|k\\b|d\\b)[a-z]")
    private val cut = Regex("[ ,;.-]*(?:(?:so )?dien thoai|dt|sdt|tel|hotline|phone|email|mst|website)(?![a-z]).*$")

    fun of(parts: List<Part>, max: Int = 30): List<Fact> {
        val out = LinkedHashMap<String, Fact>()
        for (p in parts) for (f in one(p)) {
            // Cùng một thông tin xuất hiện nhiều nơi thì giữ nơi đầu tiên.
            out.putIfAbsent(f.kind.code + ":" + f.value.lowercase(), f)
            if (out.size >= max) return out.values.toList()
        }
        return out.values.toList()
    }

    /**
     * Đối chiếu thông tin đã lưu với nguồn hiện tại. raw: đúng chữ trong nguồn lúc nhận ra. fromFile: lúc đó lấy từ tệp; file: tệp ấy, null nếu đã bị bỏ.
     * Chỉ đánh dấu, không đổi giá trị. waiting: các tệp đang chờ đọc chữ.
     */
    fun trace(raw: String?, fromFile: Boolean, file: String?, page: Int, parts: List<Part>, waiting: Set<String> = emptySet()): Spot {
        val k = Text.index(raw.orEmpty()); if (k.isEmpty()) return Spot(Trace.NONE)
        fun has(p: Part): Boolean {
            val t = Text.index(p.text); var i = t.indexOf(k)
            while (i >= 0) {
                val e = i + k.length
                // Số liền kề nghĩa là con số đã dài ra: "25/12" không còn đúng trong "25/12/2027".
                if ((i == 0 || t[i - 1] == ' ' && !(k[0].isDigit() && i > 1 && t[i - 2].isDigit())) && (e == t.length || t[e] == ' ' && !(k.last().isDigit() && t[e + 1].isDigit()))) return true
                i = t.indexOf(k, i + 1)
            }
            return k in t && of(listOf(p), 200).any { Text.index(it.raw) == k }
        }
        val own = parts.filter { it.file == null }; val inFiles = parts.filter { it.file != null }
        if (file != null && inFiles.any { it.file == file && it.page == page && has(it) }) return Spot(Trace.FILE, file, page)
        // Trang đã có chữ mà không còn khớp là đã đổi thật, dù tệp đang được đọc lại.
        if (file != null && file in waiting && inFiles.none { it.file == file && it.page == page }) return Spot(Trace.WAIT, file, page)
        if (!fromFile && own.any(::has)) return Spot(Trace.TEXT)
        inFiles.firstOrNull(::has)?.let { return Spot(Trace.FILE, it.file, it.page) }
        if (own.any(::has)) return Spot(Trace.TEXT)
        return if (fromFile && file == null) Spot(Trace.GONE) else Spot(Trace.CHANGED, file, page)
    }

    private fun one(p: Part): List<Fact> {
        // Chữ dựng sẵn và chữ tổ hợp phải cho cùng kết quả.
        val s = java.text.Normalizer.normalize(p.text, java.text.Normalizer.Form.NFC); val t = flat(s)
        val used = ArrayList<IntRange>(); val out = ArrayList<Pair<Int, Fact>>()
        fun free(r: IntRange) = used.none { it.first <= r.last && r.first <= it.last }
        fun add(r: IntRange, k: FactKind, value: String, label: String = k.label, doubt: String? = null) {
            if (!free(r)) return
            used += r; out += r.first to Fact(k, value, s.substring(r), label, doubt, p.file, p.page)
        }
        fun line(i: Int) = t.lastIndexOf('\n', maxOf(0, i - 1)).let { if (i == 0) "" else t.substring(it + 1, i) }

        for (m in url.findAll(t)) {
            val u = s.substring(m.range).trimEnd('.', ',', ';', ':', ')', ']', '!', '?'); val r = m.range.first until m.range.first + u.length
            // Link không đạt cũng chiếm chỗ, để phần bên trong không bị hiểu nhầm thành email hay số.
            safeUrl(u)?.let { add(r, FactKind.URL, it) } ?: run { used += m.range }
        }
        for (m in email.findAll(t)) add(m.range, FactKind.EMAIL, s.substring(m.range))
        for (l in leads) for (m in l.re.findAll(t)) codeAt(s, m.range.last + 1)?.let { r -> add(r, l.kind, s.substring(r), l.label) }
        for (m in account.findAll(t)) m.groups[1]!!.let { g -> add(g.range, FactKind.ACCOUNT, g.value.filter { it.isDigit() }) }

        fun date(r: IntRange, d: Int, m: Int, y: Int?, short: Boolean) {
            val ok = runCatching { LocalDate.of(y ?: 2024, m, d) }.isSuccess && (y == null || y in 1900..2100)
            if (!ok) return
            val before = line(r.first)
            val label = when {
                Regex("het han|han bao hanh|han dung|han su dung|hsd|exp|bao hanh den|den ngay").containsMatchIn(before) -> "Ngày hết hạn"
                Regex("ngay mua|mua ngay|ngay ban").containsMatchIn(before) -> "Ngày mua"
                else -> FactKind.DATE.label
            }
            add(r, FactKind.DATE, if (y == null) "%02d/%02d".format(d, m) else "%02d/%02d/%04d".format(d, m, y), label, if (y == null) "Thiếu năm" else if (short) "Năm viết tắt" else null)
        }
        for (m in ymd.findAll(t)) date(m.range, m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt(), false)
        for (m in dmy.findAll(t)) m.groupValues.let { g -> date(m.range, g[1].toInt(), g[3].toInt(), if (g[4].length == 2) 2000 + g[4].toInt() else g[4].toInt(), g[4].length == 2) }
        for (m in words.findAll(t)) m.groupValues.let { g -> date(m.range, g[1].toInt(), g[2].toInt(), g[3].toIntOrNull(), false) }
        for (m in phone.findAll(t)) {
            val d = s.substring(m.range).filter { it.isDigit() || it == '+' }
            add(m.range, FactKind.PHONE, if (d.startsWith("+84")) "0" + d.drop(3) else d)
        }
        // Ngày thiếu năm rất giống phân số, nên chỉ nhận khi ngay trước đó có từ chỉ ngày.
        for (m in dm.findAll(t)) if (dayWord.containsMatchIn(line(m.range.first))) date(m.range, m.groupValues[1].toInt(), m.groupValues[2].toInt(), null, false)
        for (m in money.findAll(t)) {
            val unit = m.groupValues[2]; val num = m.groupValues[1]
            var r = m.range
            // "7tr5" là bảy triệu rưỡi; đơn vị khác thì số đứng sau không thuộc số tiền này.
            m.groups[3]?.let { g -> if (unit != "tr" && unit != "trieu") r = r.first until g.range.first }
            // "3 d", "5 k" quá ngắn, dễ là đánh số thứ tự.
            if (unit == "d" && !(Regex("[.,]\\d{3}").containsMatchIn(num) || num.length >= 4)) continue
            if (unit == "k" && num.length < 2) continue
            add(r, FactKind.MONEY, s.substring(r).trim())
        }
        for (m in bare.findAll(t)) if (price.containsMatchIn(line(m.range.first))) add(m.range, FactKind.MONEY, s.substring(m.range))

        var from = 0
        for (l in t.split('\n')) {
            val at = from; from += l.length + 1
            val lead = addressLead.find(l)
            val a = lead?.range?.last?.plus(1) ?: 0
            var end = cut.find(l, a)?.range?.first ?: l.length
            val body = l.substring(a, maxOf(a, end))
            if (body.trim().length < 8 || body.length > 160) continue
            val ok = if (lead != null) body.any { it.isDigit() } || place.containsMatchIn(body) || body.contains(',') else house.containsMatchIn(body) && place.findAll(body).count() >= 2
            if (!ok) continue
            var b = at + a; end += at
            while (b < end && !s[b].isLetterOrDigit()) b++
            while (end > b && !(s[end - 1].isLetterOrDigit() || s[end - 1] == ')')) end--
            // Dòng có số điện thoại, tiền hay mã đã nhận ở trong thì không phải thuần địa chỉ.
            if (end - b >= 8) add(b until end, FactKind.ADDRESS, s.substring(b, end).replace(Regex("\\s+"), " "))
        }
        return out.sortedBy { it.first }.map { it.second }
    }

    /** Mã nằm ngay sau từ dẫn: chữ in hoa và số, phải có số. "ABX 778899" viết rời thì ghép cả hai phần. */
    private fun codeAt(s: String, i: Int): IntRange? {
        if (i >= s.length) return null
        val a = code.matchAt(s, i) ?: return Regex("[A-Z]{1,2}(?= [0-9])").matchAt(s, i)?.let { x -> code.matchAt(s, x.range.last + 2)?.takeIf { it.value.count { c -> c.isDigit() } >= 4 && edge(s, it.range) }?.let { i..it.range.last } }
        if (!edge(s, a.range)) return null
        if (a.value.any { it.isDigit() }) return a.range.takeIf { a.value.length >= 4 }
        val b = if (a.range.last + 1 < s.length && s[a.range.last + 1] == ' ') code.matchAt(s, a.range.last + 2) else null
        return b?.takeIf { it.value.any { c -> c.isDigit() } && edge(s, it.range) }?.let { i..it.range.last }
    }
    private fun edge(s: String, r: IntRange) = r.last + 1 >= s.length || !s[r.last + 1].isLetterOrDigit()

    /** Chỉ nhận link web bình thường: http hoặc https, tên miền thật, không có phần tên đăng nhập giả dạng tên miền. Trả về null nếu không đạt. */
    fun safeUrl(u: String): String? {
        val x = if (u.startsWith("www.", true)) "https://$u" else u
        val h = Regex("^https?://([^/?#]+)", RegexOption.IGNORE_CASE).find(x)?.groupValues?.get(1) ?: return null
        if ('@' in h || x.length > 2000) return null
        val host = h.substringBefore(':')
        return x.takeIf { host.matches(Regex("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}")) && (h == host || h.substringAfter(':').toIntOrNull() in 1..65535) }
    }

    /** Ngày đầy đủ dd/MM/yyyy; thiếu năm hoặc không có thật thì null. */
    fun day(v: String): LocalDate? = Regex("(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4})").matchEntire(v.trim())?.groupValues?.let { g -> runCatching { LocalDate.of(g[3].toInt(), g[2].toInt(), g[1].toInt()) }.getOrNull()?.takeIf { it.year in 1900..2100 } }

    /** Giá trị người dùng sửa có dùng được cho loại này không. Trả về dạng để lưu, hoặc null. */
    fun clean(k: FactKind, v: String): String? {
        val t = v.trim().replace(Regex("\\s+"), " ")
        return when (k) {
            FactKind.PHONE -> t.filter { it.isDigit() || it == '+' }.takeIf { it.count { c -> c.isDigit() } in 3..15 && it.lastIndexOf('+') <= 0 && t.all { c -> c.isDigit() || c in "+ .-()" } }
            FactKind.EMAIL -> t.takeIf { email.matches(it.lowercase()) }
            FactKind.URL -> safeUrl(t)
            FactKind.DATE -> day(t)?.let { "%02d/%02d/%04d".format(it.dayOfMonth, it.monthValue, it.year) }
            else -> t.takeIf { it.isNotEmpty() && it.length <= 200 }
        }
    }
}
