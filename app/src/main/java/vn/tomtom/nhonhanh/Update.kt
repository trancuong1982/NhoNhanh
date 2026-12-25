package vn.tomtom.nhonhanh

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import vn.tomtom.nhonhanh.core.Ver
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Hỏi GitHub xem có bản mới không. Đây là chỗ duy nhất trong app dùng mạng, và chỉ chạy khi người dùng bấm.
 * Lời hỏi không kèm dữ liệu nào của người dùng. App không tự tải hay tự cài: nút Cập nhật mở trình duyệt.
 */
class Update(c: Context, private val scope: CoroutineScope, private val ask: () -> String = ::fetch) {
    data class New(val name: String, val url: String, val size: Long)
    sealed interface State {
        data object Idle : State
        data object Busy : State
        data object Latest : State
        data class Failed(val why: String) : State
    }
    private val p = c.getSharedPreferences("cap_nhat", Context.MODE_PRIVATE)
    private val s = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = s
    /** Bản mới đã biết từ lần bấm trước. Cài xong bản đó thì tự hết. */
    private val f = MutableStateFlow(p.getString("name", null)?.let { New(it, p.getString("url", "")!!, p.getLong("size", 0)) }?.takeIf { it.url == link(it.name) && fresh(it) })
    val found: StateFlow<New?> = f

    fun check() {
        if (s.value == State.Busy) return
        s.value = State.Busy
        scope.launch(Dispatchers.IO) {
            s.value = try {
                val n = parse(ask()).takeIf { fresh(it) }
                f.value = n
                p.edit().apply { if (n == null) clear() else putString("name", n.name).putString("url", n.url).putLong("size", n.size) }.apply()
                if (n == null) State.Latest else State.Idle
            } catch (e: Exception) { State.Failed(if (e is Odd) e.message!! else "Không kết nối được. Kiểm tra mạng rồi thử lại.") }
        }
    }

    class Odd(m: String) : IOException(m)

    companion object {
        const val PAGE = "https://github.com/trancuong1982/NhoNhanh/releases"
        const val API = "https://api.github.com/repos/trancuong1982/NhoNhanh/releases/latest"
        val trial get() = BuildConfig.APPLICATION_ID.endsWith(".thu")
        private fun fresh(n: New) = Ver.newer(n.name, BuildConfig.VERSION_NAME)

        /** Địa chỉ duy nhất được chấp nhận cho một phiên bản: tệp cài chính thức, đúng kho, đúng thẻ, đúng tên. */
        fun link(name: String) = "$PAGE/download/v$name/NhoNhanh-$name.apk"

        /**
         * Đọc bản phát hành mới nhất. Bất cứ điều gì lạ (thẻ sai dạng, bản nháp, bản thử, thiếu đúng tệp cài) đều là lỗi phải báo ra,
         * không được âm thầm coi là đang dùng bản mới nhất.
         */
        fun parse(s: String): New {
            val j = runCatching { JSONObject(s) }.getOrNull() ?: throw Odd("Trang tải trả lời không đúng dạng. Thử lại sau.")
            val name = Ver.ofTag(j.optString("tag_name")) ?: throw Odd("Không đọc được số phiên bản mới nhất. Thử lại sau hoặc bấm Mở trang tải.")
            if (j.optBoolean("draft") || j.optBoolean("prerelease")) throw Odd("Bản mới nhất chưa phát hành chính thức. Thử lại sau.")
            val l = j.optJSONArray("assets")
            for (i in 0 until (l?.length() ?: 0)) {
                val a = l!!.optJSONObject(i) ?: continue
                if (a.optString("browser_download_url") == link(name) && a.optString("state", "uploaded") == "uploaded") return New(name, link(name), a.optLong("size"))
            }
            throw Odd("Bản $name chưa có đúng tệp cài. Thử lại sau hoặc bấm Mở trang tải.")
        }

        private fun fetch(): String {
            val c = URL(API).openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 10_000; c.readTimeout = 10_000
                c.setRequestProperty("Accept", "application/vnd.github+json"); c.setRequestProperty("User-Agent", "NhoNhanh")
                when (c.responseCode) {
                    200 -> Unit
                    403, 429 -> throw Odd("GitHub đang giới hạn số lần hỏi. Thử lại sau một giờ.")
                    else -> throw Odd("Trang tải đang lỗi (mã ${c.responseCode}). Thử lại sau.")
                }
                val b = java.io.ByteArrayOutputStream(); val buf = ByteArray(8192)
                c.inputStream.use { i -> while (true) { val n = i.read(buf); if (n < 0) break; b.write(buf, 0, n); if (b.size() > 500_000) throw Odd("Trang tải trả lời quá dài. Thử lại sau.") } }
                return b.toString("UTF-8")
            } finally { c.disconnect() }
        }
    }
}
