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
    fun match(q: String): String = terms(q).joinToString(" ") { t ->
        if (t.exact) "\"${t.text}\"" else "\"${t.text}*\""
    }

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

    /** Điểm xếp hạng: tiêu đề và tag trước, rồi nội dung, rồi tên tệp và chữ máy đọc. */
    fun score(terms: List<Term>, title: String, tags: String, body: String, files: String): Int {
        fun has(s: String, t: Term) = (" $s ").contains(if (t.exact) " ${t.text} " else " ${t.text}")
        val whole = terms.joinToString(" ") { it.text }
        var n = terms.sumOf { t ->
            (if (has(title, t)) 100 else 0) + (if (has(tags, t)) 80 else 0) + (if (has(body, t)) 30 else 0) + (if (has(files, t)) 10 else 0)
        }
        if (terms.size > 1) {
            if (title.contains(whole)) n += 60
            if (body.contains(whole)) n += 25
            if (files.contains(whole)) n += 15
        }
        return n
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
