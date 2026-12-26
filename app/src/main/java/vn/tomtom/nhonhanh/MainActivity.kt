package vn.tomtom.nhonhanh

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import vn.tomtom.nhonhanh.ui.Broken
import vn.tomtom.nhonhanh.ui.Changing
import vn.tomtom.nhonhanh.ui.Gate
import vn.tomtom.nhonhanh.ui.SwapNews
import vn.tomtom.nhonhanh.ui.Main
import vn.tomtom.nhonhanh.ui.NhoTheme

class MainActivity : ComponentActivity() {
    /** Ghi nhớ cần mở, do bấm vào thông báo nhắc. */
    private val open = mutableStateOf<String?>(null)
    // Địa chỉ mở từ widget hoặc thông báo. Đang đổi sổ thì bỏ qua: ghi nhớ đó thuộc sổ sắp được cất đi.
    private fun take(i: Intent?) { i?.data?.takeIf { it.scheme == "nhonhanh" && !(application as App).changing.value }?.let { u -> u.lastPathSegment?.let { open.value = if (u.host == "lam") "do:$it" else "note:$it" + if (u.getQueryParameter("dat") != null) ":plan" else "" } } }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        if (state == null) take(intent)
        setContent { NhoTheme { val app = application as App; if (app.broken != null) Broken(app) else Gate(app) { Main(app, open); SwapNews(app) }; if (app.broken == null) Changing(app) } }
    }
}
