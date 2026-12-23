package vn.tomtom.nhonhanh.core

/** Một dòng chữ máy đọc được. Tọa độ theo tỉ lệ 0..1 của ảnh đứng đúng chiều. */
data class Line(val text: String, val l: Float, val t: Float, val r: Float, val b: Float)

object Layout {
    /** Ghép các ô cùng hàng của bảng giá thành một dòng, theo thứ tự trên xuống, trái sang. */
    fun rows(lines: List<Line>): String {
        val rows = ArrayList<MutableList<Line>>()
        for (x in lines.sortedBy { (it.t + it.b) / 2 }) {
            val row = rows.lastOrNull()
            val c = (x.t + x.b) / 2
            val same = row != null && row.last().let { p -> kotlin.math.abs(c - (p.t + p.b) / 2) < 0.5f * minOf(x.b - x.t, p.b - p.t) } &&
                row.none { it.l < x.r && x.l < it.r }
            if (same) row!! += x else rows += mutableListOf(x)
        }
        return rows.joinToString("\n") { r -> r.sortedBy { it.l }.joinToString("  ") { it.text.trim() } }
    }

    private const val F = '\u001F'
    fun pack(lines: List<Line>): String = lines.joinToString("\n") { "${it.l}$F${it.t}$F${it.r}$F${it.b}$F${it.text.replace('\n', ' ').replace(F, ' ')}" }
    fun unpack(s: String?): List<Line> = s.orEmpty().split("\n").mapNotNull { x ->
        val p = x.split(F)
        if (p.size < 5) null else Line(p[4], p[0].toFloatOrNull() ?: return@mapNotNull null, p[1].toFloatOrNull() ?: return@mapNotNull null,
            p[2].toFloatOrNull() ?: return@mapNotNull null, p[3].toFloatOrNull() ?: return@mapNotNull null)
    }
}
