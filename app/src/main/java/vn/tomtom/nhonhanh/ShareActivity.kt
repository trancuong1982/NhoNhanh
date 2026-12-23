package vn.tomtom.nhonhanh

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import kotlinx.coroutines.launch
import vn.tomtom.nhonhanh.ui.Editor
import vn.tomtom.nhonhanh.ui.NhoTheme
import java.util.UUID

/** Nhận nội dung chia sẻ từ app khác, lưu xong thì đóng để quay lại app đó. */
class ShareActivity : ComponentActivity() {
    private var noteId by mutableStateOf<String?>(null)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        val app = application as App
        noteId = state?.getString("id")
        if (noteId == null) receive(app)
        setContent {
            NhoTheme {
                noteId?.let { id ->
                    Editor(app, id, shared = true,
                        onSaved = { Toast.makeText(this, "Đã lưu vào Nhớ Nhanh", Toast.LENGTH_SHORT).show(); finish() },
                        onClose = { finish() })
                }
            }
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        noteId?.let { out.putString("id", it) }
    }

    private fun receive(app: App) {
        val i = intent
        val uris: List<Uri> = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> emptyList()
        }
        val text = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val subject = i.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        if (uris.isEmpty() && text.isBlank()) {
            Toast.makeText(this, "Không nhận được nội dung để lưu", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        // id có ngay từ đầu và được giữ qua xoay máy, nên một lần chia sẻ chỉ sinh đúng một nháp.
        val id = UUID.randomUUID().toString()
        noteId = id
        app.scope.launch { app.repo.newDraft(sourceName(), subject, text, id); app.import(id, uris) }
    }

    /** Tên app gửi, nếu Android cho biết. Không đoán. */
    private fun sourceName(): String = runCatching {
        val host = referrer?.takeIf { it.scheme == "android-app" }?.host ?: return ""
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(host, 0)).toString()
    }.getOrDefault("")
}
