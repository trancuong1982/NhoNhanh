package vn.tomtom.nhonhanh

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import vn.tomtom.nhonhanh.ui.Main
import vn.tomtom.nhonhanh.ui.NhoTheme

class MainActivity : ComponentActivity() {
    /** Ghi nhớ cần mở, do bấm vào thông báo nhắc. */
    private val open = mutableStateOf<String?>(null)
    private fun take(i: Intent?) { i?.data?.takeIf { it.scheme == "nhonhanh" }?.lastPathSegment?.let { open.value = it } }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); take(i) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        if (state == null) take(intent)
        setContent { NhoTheme { Main(application as App, open) } }
    }
}
