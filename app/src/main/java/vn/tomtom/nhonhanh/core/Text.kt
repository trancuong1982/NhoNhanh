package vn.tomtom.nhonhanh.core

import java.text.Normalizer

/** Chuẩn hóa tiếng Việt để tìm không dấu. Nội dung gốc không bao giờ bị sửa, chỉ bản chỉ mục được chuẩn hóa. */
object Text {
    private val marks = Regex("\\p{Mn}+")

    /** "Hóa đơn", "hoá đơn", "hóa đơn" (tổ hợp) đều thành "hoa don". */
    fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(marks, "")
            .replace('đ', 'd').replace('Đ', 'D').lowercase()

    // Bỏ dấu từng ký tự khi tô sáng: nhớ kết quả vì chữ Việt chỉ có vài trăm ký tự khác nhau.
    private val folded1 = arrayOfNulls<String>(0x2000)
    private fun fold(c: Char): String =
        if (c.code < folded1.size) folded1[c.code] ?: fold(c.toString()).also { folded1[c.code] = it } else fold(c.toString())

    /** Bản đưa vào chỉ mục: chỉ còn chữ và số, cách nhau một dấu cách. "265/60R18" thành "265 60r18". */
    fun index(s: String): String {
        val b = StringBuilder()
        for (c in fold(s)) {
            if (c.isLetterOrDigit()) b.append(c)
            else if (b.isNotEmpty() && b.last() != ' ') b.append(' ')
        }
        return b.toString().trim()
    }

    // Số viết tách nhóm: 0903 123 456, 3.400.000. Ngày có dấu gạch chéo không tính.
    private val split = Regex("\\d+(?:[ .,-]\\d+)+")

    /** Bản ghi vào chỉ mục tìm: như index, thêm dạng viết liền của số bị tách nhóm, để gõ cách nào cũng thấy. */
    fun book(s: String): String {
        val more = split.findAll(s).map { m -> m.value.filter { it.isDigit() } }.filter { it.length in 6..20 }.distinct().toList()
        return if (more.isEmpty()) index(s) else index(s) + " " + more.joinToString(" ")
    }

    /**
     * Cách viết khác của cùng từ khóa, chỉ khác chỗ có dấu cách: "0903 123 456" với "0903123456", "ABX778899" với "ABX 778899".
     * Đây vẫn là khớp đúng, không phải gần đúng. Có ngoặc kép thì tôn trọng nguyên văn.
     */
    fun spellings(q: String): List<List<Term>> {
        if ('"' in q || '“' in q) return emptyList()
        val now = terms(q)
        val glued = terms(split.replace(q) { m -> m.value.filter { it.isDigit() }.takeIf { it.length in 6..20 } ?: m.value })
        val apart = now.map { t -> Regex("([a-z]{2,})(\\d{2,})").matchEntire(t.text)?.let { Term(it.groupValues[1] + " " + it.groupValues[2], false) } ?: t }
        val joined = ArrayList<Term>().apply {
            for (t in glued) { val l = lastOrNull(); if (l != null && l.text.matches(Regex("[a-z]{2,}")) && t.text.matches(Regex("\\d{2,}[a-z]*"))) set(size - 1, Term(l.text + t.text, false)) else add(t) }
        }
        return listOf(glued, apart, joined).filter { it != now }.distinct()
    }

    /**
     * Số và mã trong từ khóa (serial, số điện thoại), viết liền, từ 6 ký tự và có ít nhất 4 chữ số. Mỗi phần tử là một cách hiểu; khớp đủ khi có một cách mà mọi mã trong đó đều nằm trọn.
     * Năm, giá ngắn hay "iphone 15" không tính. Có ngoặc kép thì đã tìm đúng nguyên văn.
     */
    fun codes(q: String): List<List<String>> {
        if ('"' in q || '“' in q) return emptyList()
        fun of(l: List<Term>) = l.map { it.text.replace(" ", "") }.filter { it.length >= 6 && it.count { c -> c.isDigit() } >= 4 }
        return (listOf(terms(q)) + spellings(q)).map { of(it) }.filter { it.isNotEmpty() }.distinct()
    }

    private val run = Regex("[\\p{L}\\p{M}\\d]+(?:[./_-][\\p{L}\\p{M}\\d]+)*")
    /** Các số, mã đứng trọn vẹn trong văn bản, viết liền. "778899-01" là một mã khác "778899"; "0903 123 456" là "0903123456". */
    fun wholes(s: String): Set<String> {
        val out = HashSet<String>(); var last = ""; var end = -1
        for (m in run.findAll(s)) {
            val x = index(m.value).replace(" ", ""); out += x
            if (last.isNotEmpty() && last.all { it.isLetter() } && m.range.first == end + 2 && s[end + 1] == ' ') out += last + x
            last = x; end = m.range.last
        }
        split.findAll(s).forEach { m -> out += m.value.filter { it.isDigit() } }
        return out
    }

    /** Khoảng cách gõ sai: thêm, bớt, thay hoặc đảo hai ký tự kề nhau đều tính một. Trả về lớn hơn max ngay khi chắc chắn vượt. */
    fun typos(a: String, b: String, max: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > max) return max + 1
        var p2 = IntArray(b.length + 1); var p = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val c = IntArray(b.length + 1); c[0] = i; var low = i
            for (j in 1..b.length) {
                c[j] = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) c[j] = minOf(c[j], p2[j - 2] + 1)
                low = minOf(low, c[j])
            }
            if (low > max) return max + 1
            p2 = p; p = c
        }
        return p[b.length]
    }

    /** Số lỗi gõ được bỏ qua. Chỉ cho từ dài toàn chữ cái; số, mã, ngày, tiền luôn phải khớp đúng. */
    fun slack(t: Term): Int = if (t.exact || t.text.length < 5 || !t.text.all { it in 'a'..'z' }) 0 else if (t.text.length < 9) 1 else 2

    /** Các cụm cần khớp. Trong ngoặc kép là nguyên cụm; ngoài ngoặc, mỗi từ là một cụm. */
    fun terms(q: String): List<Term> {
        val out = ArrayList<Term>()
        q.replace('“', '"').replace('”', '"').split('"').forEachIndexed { i, part ->
            if (i % 2 == 1) index(part).let { if (it.isNotEmpty()) out += Term(it, true) }
            else part.split(Regex("\\s+")).forEach { w -> index(w).let { if (it.isNotEmpty()) out += Term(it, false) } }
        }
        return out.distinct()
    }

    /** Câu lệnh MATCH cho FTS4. Rỗng nghĩa là không có gì để tìm. */
    fun match(q: String): String = match(terms(q))
    fun match(l: List<Term>): String = l.joinToString(" ") { t -> if (t.exact) "\"${t.text}\"" else "\"${t.text}*\"" }

    /** Vị trí các đoạn khớp trong văn bản gốc (để tô sáng), tính từ đầu từ. */
    fun hits(original: String, terms: List<Term>): List<IntRange> {
        if (terms.isEmpty() || original.isEmpty()) return emptyList()
        val folded = StringBuilder()
        val from = ArrayList<Int>()
        original.forEachIndexed { i, c ->
            for (f in fold(c)) {
                val x = if (f.isLetterOrDigit()) f else ' '
                if (x == ' ' && (folded.isEmpty() || folded.last() == ' ')) continue
                folded.append(x); from += i
            }
        }
        val found = ArrayList<IntRange>()
        for (t in terms) {
            var p = folded.indexOf(t.text)
            while (p >= 0) {
                val end = p + t.text.length
                val startOk = p == 0 || folded[p - 1] == ' '
                val endOk = !t.exact || end == folded.length || folded[end] == ' '
                if (startOk && endOk) {
                    var last = from[end - 1]
                    while (last + 1 < original.length && Character.getType(original[last + 1]) == Character.NON_SPACING_MARK.toInt()) last++
                    found += from[p]..last
                }
                p = folded.indexOf(t.text, p + 1)
            }
        }
        // Từ khóa là số viết liền, trong bài lại viết tách nhóm: tô cả nhóm số đó.
        val num = terms.filter { it.text.length >= 6 && it.text.all { c -> c.isDigit() } }
        if (num.isNotEmpty()) for (m in split.findAll(original)) { val d = m.value.filter { it.isDigit() }; if (num.any { if (it.exact) d == it.text else d.startsWith(it.text) }) found += m.range }
        return merge(found)
    }

    private fun merge(r: List<IntRange>): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (x in r.sortedBy { it.first }) {
            val l = out.lastOrNull()
            if (l != null && x.first <= l.last + 1) out[out.size - 1] = l.first..maxOf(l.last, x.last) else out += x
        }
        return out
    }

    /** Đoạn ngắn quanh chỗ khớp đầu tiên; null nếu văn bản này không khớp. */
    fun snippet(original: String, terms: List<Term>, around: Int = 50): String? {
        val h = hits(original, terms).firstOrNull() ?: return null
        var a = maxOf(0, h.first - around)
        var b = minOf(original.length, h.last + 1 + around)
        if (a > 0) original.indexOf(' ', a).let { if (it in a until h.first) a = it + 1 }
        if (b < original.length) original.lastIndexOf(' ', b).let { if (it > h.last) b = it }
        return (if (a > 0) "…" else "") + original.substring(a, b).replace(Regex("\\s+"), " ").trim() + (if (b < original.length) "…" else "")
    }

    private val urlRe = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    fun firstUrl(s: String): String? = urlRe.find(s)?.value?.trimEnd('.', ',', ';', ')', ']', '!', '?')
}

data class Term(val text: String, val exact: Boolean)

/** Checklist lưu ngay trong nội dung dạng chữ, để tìm và xuất ra luôn đọc được. */
object Checks {
    const val OFF = "☐ "
    const val ON = "☑ "
    fun has(body: String) = body.lineSequence().any { it.startsWith(OFF) || it.startsWith(ON) }
    fun toggle(body: String, line: Int): String = body.split("\n").mapIndexed { i, l ->
        if (i != line) l else when {
            l.startsWith(OFF) -> ON + l.drop(OFF.length)
            l.startsWith(ON) -> OFF + l.drop(ON.length)
            else -> l
        }
    }.joinToString("\n")
}

/** Nhận dạng loại tệp theo nội dung thật, không tin loại tệp do app khác khai. */
object Magic {
    fun mime(head: ByteArray, declared: String?): String {
        fun at(o: Int, s: String) = head.size >= o + s.length && s.indices.all { head[o + it] == s[it].code.toByte() }
        fun b(i: Int) = if (i < head.size) head[i].toInt() and 0xFF else -1
        val real = when {
            b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF -> "image/jpeg"
            b(0) == 0x89 && at(1, "PNG") -> "image/png"
            at(0, "GIF8") -> "image/gif"
            at(0, "RIFF") && at(8, "WEBP") -> "image/webp"
            at(0, "RIFF") && at(8, "WAVE") -> "audio/wav"
            at(4, "ftyphei") || at(4, "ftypmif1") || at(4, "ftyphev") -> "image/heic"
            at(4, "ftypavif") -> "image/avif"
            at(0, "%PDF-") -> "application/pdf"
            at(0, "OggS") -> "audio/ogg"
            at(0, "ID3") -> "audio/mpeg"
            at(0, "#!AMR") -> "audio/amr"
            b(0) == 0xFF && (b(1) and 0xF6) == 0xF0 -> "audio/aac"
            b(0) == 0xFF && (b(1) and 0xE6) == 0xE2 -> "audio/mpeg"
            at(4, "ftypM4A") -> "audio/mp4"
            at(4, "ftyp") -> if (declared?.startsWith("audio/") == true) "audio/mp4" else if (declared?.startsWith("image/") == true) "application/octet-stream" else "video/mp4"
            at(0, "fLaC") -> "audio/flac"
            else -> null
        }
        if (real != null) return real
        val d = declared?.lowercase()?.substringBefore(';')?.trim()
        // Khai là ảnh/PDF nhưng nội dung không phải: vẫn giữ tệp, chỉ coi là tệp thường.
        if (d == null || d.contains('*') || d == "application/pdf" || d in setOf("image/jpeg", "image/png", "image/gif", "image/webp", "image/heic", "image/heif", "image/avif"))
            return "application/octet-stream"
        return d
    }
}
