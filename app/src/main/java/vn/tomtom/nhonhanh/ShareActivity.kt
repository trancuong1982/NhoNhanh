package vn.tomtom.nhonhanh

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.first
import vn.tomtom.nhonhanh.ui.Changing
import vn.tomtom.nhonhanh.ui.Editor
import vn.tomtom.nhonhanh.ui.NhoTheme
import java.util.UUID

/** Nhận nội dung từ app khác. Mỗi lần nhận gắn với đúng một sổ: đổi sổ giữa chừng thì nói rõ, không tự chuyển nội dung sang sổ mới. */
class ShareActivity : ComponentActivity() {
    private enum class Step { OPEN, WAIT, REFUSED, LOST }
    private var noteId by mutableStateOf<String?>(null)
    private var step by mutableStateOf(Step.OPEN)
    private var fresh = false   // nhận ngay sau khi vừa đổi sổ xong

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        enableEdgeToEdge()
        val app = application as App
        if (app.broken != null) { Toast.makeText(this, "Nhớ Nhanh chưa mở được dữ liệu. Hãy mở app trước.", Toast.LENGTH_LONG).show(); finish(); return }
        noteId = state?.getString("id")
        fresh = state?.getBoolean("fresh") ?: false
        when {
            // Màn này được Android dựng lại nhưng sổ đã khác: nháp cũ nằm trong sổ trước.
            state != null && state.getString("book") != app.book -> { step = if (state.getBoolean("refused")) Step.REFUSED else Step.LOST; noteId = null }
            state?.getBoolean("refused") == true || app.changing.value && noteId == null -> step = Step.REFUSED
            noteId != null -> {}
            app.settling.value -> step = Step.WAIT
            else -> receive(app)
        }
        if (step != Step.OPEN || app.swapNews.value != null) app.mark("chia-se-${step.name.lowercase()}")
        setContent {
            NhoTheme {
                when (step) {
                    Step.REFUSED -> Tell("Chưa nhận nội dung này", "Nhớ Nhanh đang thay dữ liệu. Đợi app báo xong rồi chia sẻ lại từ app kia.")
                    Step.LOST -> Tell("Dữ liệu vừa được thay", "Nội dung chia sẻ trước đó không được đưa vào dữ liệu mới. Nếu vẫn cần, hãy chia sẻ lại từ app kia.")
                    Step.WAIT -> {
                        Tell("Đang kiểm dữ liệu vừa thay", "Kiểm xong app sẽ nhận nội dung này ngay. Đừng đóng màn này.")
                        LaunchedEffect(Unit) { app.settling.first { !it }; receive(app); if (!isFinishing) step = Step.OPEN }
                    }
                    Step.OPEN -> noteId?.let { id ->
                        Editor(app, id, shared = true, note = if (fresh) "Dữ liệu vừa được thay xong. Nội dung này được lưu vào dữ liệu mới." else null,
                            onSaved = { finish() },
                            onClose = { finish() })
                    }
                }
                if (step == Step.OPEN) Changing(app)   // các màn thông báo đã tự nói rõ, không phủ hộp chờ lên
            }
        }
    }

    @Composable
    private fun Tell(title: String, text: String) = Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(text, textAlign = TextAlign.Center)
            Button({ finish() }, Modifier.heightIn(min = 52.dp)) { Text("Đóng") }
        }
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        val app = application as App
        if (app.broken == null) out.putString("book", app.book)
        out.putBoolean("refused", step == Step.REFUSED); out.putBoolean("fresh", fresh)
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
        fresh = app.swapNews.value != null
        // id có ngay từ đầu và được giữ qua xoay máy, nên một lần chia sẻ chỉ sinh đúng một nháp.
        val id = UUID.randomUUID().toString()
        noteId = id
        app.import(id, uris, sourceName(), subject, text)
    }

    /** Tên app gửi, nếu Android cho biết. Không đoán. */
    private fun sourceName(): String = runCatching {
        val host = referrer?.takeIf { it.scheme == "android-app" }?.host ?: return ""
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(host, 0)).toString()
    }.getOrDefault("")
}
