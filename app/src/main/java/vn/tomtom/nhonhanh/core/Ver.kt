package vn.tomtom.nhonhanh.core

/** So số phiên bản dạng 0.4.1 hoặc v0.4.1. Phần sau dấu gạch ("-thu.107") không tính. */
object Ver {
    private fun parts(s: String): List<Int>? = s.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.size in 2..4 && it.all { n -> n >= 0 } }
    /** Số phiên bản trong tag của bản phát hành chính thức: đúng dạng v0.4.1, không thừa ký tự nào. Khác đi thì null. */
    fun ofTag(tag: String): String? = Regex("v((0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4})\\.(0|[1-9][0-9]{0,4}))").matchEntire(tag)?.groupValues?.get(1)

    /** a mới hơn b. Không đọc được số nào thì coi như không mới hơn, để không mời cập nhật nhầm. */
    fun newer(a: String, b: String): Boolean {
        val x = parts(a) ?: return false; val y = parts(b) ?: return false
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }
}
