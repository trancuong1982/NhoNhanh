package vn.tomtom.nhonhanh

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import vn.tomtom.nhonhanh.core.Text

/** Lựa chọn hiển thị, chỉ nằm trong máy này. Không vào tệp sao lưu, vì từ khóa đã tìm cũng là thông tin riêng. */
class Prefs(c: Context) {
    private val p = c.getSharedPreferences("giao_dien", Context.MODE_PRIVATE)
    private val at = c.getSharedPreferences("cho_xem", Context.MODE_PRIVATE)
    private fun list(k: String): List<String>? = p.getString(k, null)?.let { s -> runCatching { JSONArray(s).let { a -> List(a.length()) { i -> a.getString(i) } } }.getOrNull() }
    private fun put(k: String, l: List<String>?) = p.edit().apply { if (l == null) remove(k) else putString(k, JSONArray(l).toString()) }.apply()

    /** Bản mới cài lần đầu, hay cài đè lên bản cũ đang dùng. */
    private val fresh = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).let { it.firstInstallTime == it.lastUpdateTime } }.getOrDefault(false)
    init {
        // Người đang dùng 0.5 chưa từng đổi bốn nút thì giữ nguyên bốn nút quen tay; bộ mặc định mới chỉ dành cho người mới.
        if (!p.getBoolean("b6", false)) { if (!fresh && !p.contains("quick")) put("quick", OLD); p.edit().putBoolean("b6", true).apply() }
    }

    /** Hướng dẫn chỉ tự hiện một lần, sau khi cài mới. */
    val greet get() = fresh && !p.getBoolean("welcomed", false)
    fun welcomed() = p.edit().putBoolean("welcomed", true).apply()

    /** Mục Tổng quan đang thu gọn, và mục người dùng chọn không hiện. */
    private val fd = MutableStateFlow(list("folded").orEmpty().toSet())
    val folded: StateFlow<Set<String>> = fd
    fun fold(k: String, v: Boolean) { fd.value = if (v) fd.value + k else fd.value - k; put("folded", fd.value.toList()) }
    private val hd = MutableStateFlow(list("hidden").orEmpty().toSet())
    val hidden: StateFlow<Set<String>> = hd
    fun hide(k: String, v: Boolean) { hd.value = if (v) hd.value + k else hd.value - k; put("hidden", hd.value.toList()) }

    /** Bốn nút ghi nhanh trên Tổng quan. */
    private val q = MutableStateFlow(list("quick").takeIf { ok(it) } ?: QUICK)
    val quick: StateFlow<List<String>> = q
    fun setQuick(l: List<String>) { if (ok(l)) { q.value = l; put("quick", l) } }
    private fun ok(l: List<String>?) = l != null && l.size == 4 && l.distinct().size == 4 && l.all { it in ACTIONS }

    /** Nhóm (id) và tag (dấu # kèm tên) ghim lên Tổng quan. null: chưa chọn, app tự hiện các nhóm dùng nhiều. */
    private val pn = MutableStateFlow(list("pins"))
    val pins: StateFlow<List<String>?> = pn
    fun setPins(l: List<String>?) { pn.value = l; put("pins", l) }

    private val s = MutableStateFlow(list("searches").orEmpty())
    val searches: StateFlow<List<String>> = s
    private val ks = MutableStateFlow(p.getBoolean("keepSearch", true))
    val keepSearch: StateFlow<Boolean> = ks
    fun setKeepSearch(v: Boolean) { ks.value = v; p.edit().putBoolean("keepSearch", v).apply(); if (!v) setSearches(emptyList()) }
    fun setSearches(l: List<String>) { s.value = l; put("searches", l) }
    /** Chỉ gọi khi người dùng thật sự dùng từ khóa này: mở một kết quả hoặc bấm Tìm trên bàn phím. */
    fun searched(t: String) {
        val x = t.trim().take(80)
        if (ks.value && Text.index(x).isNotEmpty()) setSearches((listOf(x) + s.value.filter { Text.index(it) != Text.index(x) }).take(8))
    }

    private val sn = MutableStateFlow(p.getBoolean("showSeen", true))
    val showSeen: StateFlow<Boolean> = sn
    fun setShowSeen(v: Boolean) { sn.value = v; p.edit().putBoolean("showSeen", v).apply() }

    /** Gợi ý nhắc hết hạn người dùng đã bấm Bỏ qua: id ghi nhớ và ngày. Ngày đổi thì được gợi ý lại. */
    private val sk = MutableStateFlow(list("skipped").orEmpty().toSet())
    val skipped: StateFlow<Set<String>> = sk
    fun skip(k: String) { sk.value = (sk.value.toList() + k).takeLast(300).toSet(); put("skipped", sk.value.toList()) }

    /** Kiểu xem của Thư viện, nhớ riêng theo loại nội dung. Mặc định: ảnh dạng lưới, còn lại dạng danh sách. */
    fun grid(kind: String) = p.getBoolean("grid.$kind", kind == "IMAGE" || kind == "SHOT")
    fun setGrid(kind: String, v: Boolean) = p.edit().putBoolean("grid.$kind", v).apply()

    /** Trang PDF đang xem, chỗ đang nghe (ms). Khóa theo id tệp. */
    fun place(id: String) = at.getInt(id, 0)
    fun setPlace(id: String, v: Int) = at.edit().apply { if (at.all.size > 500) clear(); if (v <= 0) remove(id) else putInt(id, v) }.apply()

    companion object {
        val ACTIONS = listOf("cam", "pic", "note", "talk", "rec", "file", "paste")
        val QUICK = listOf("note", "cam", "file", "rec")
        /** Bốn nút mặc định của 0.4 và 0.5. */
        val OLD = listOf("cam", "pic", "note", "rec")
    }
}
