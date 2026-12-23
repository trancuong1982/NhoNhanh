package vn.tomtom.nhonhanh.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.data.Backup
import vn.tomtom.nhonhanh.data.BackupError
import vn.tomtom.nhonhanh.data.Manifest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Che toàn bộ app cho tới khi mở khóa. Màn đang dở được giữ lại, mở khóa xong về đúng chỗ. */
@Composable
fun Gate(app: App, auto: Boolean = true, content: @Composable () -> Unit) {
    val locked by app.lock.locked.collectAsState()
    val hold = rememberSaveableStateHolder()
    if (!locked) { hold.SaveableStateProvider("app") { content() }; return }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) app.lock.unlocked() }
    fun open() { val i = app.lock.prompt(); if (i == null) app.lock.unlocked() else ask.launch(i) }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (auto && !asked) { asked = true; open() } }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Text("Nhớ Nhanh đang khóa", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Button({ open() }, Modifier.heightIn(min = 52.dp)) { Text("Mở khóa") }
        }
    }
}

@Composable
fun LockSettings(app: App) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(app.lock.on) }
    var grace by remember { mutableLongStateOf(app.lock.grace) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) { app.lock.set(!on); on = app.lock.on } }
    val secure = onResume { app.lock.available() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Khóa app", style = MaterialTheme.typography.bodyLarge)
            Text(if (secure) "Mở bằng vân tay, khuôn mặt hoặc mã khóa của máy. Khi bật, widget và thông báo ẩn nội dung. Khóa này che giao diện, không mã hóa dữ liệu trong máy."
                else "Máy chưa đặt khóa màn hình. Đặt khóa cho máy trước rồi mới bật được.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, { app.lock.prompt()?.let { ask.launch(it) } ?: if (on) { app.lock.set(false); on = false } else toast(ctx, "Máy chưa đặt khóa màn hình") }, enabled = secure || on)
    }
    if (on) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0L to "Khóa ngay", 60_000L to "Sau 1 phút", 300_000L to "Sau 5 phút").forEach { (v, l) -> FilterChip(grace == v, { grace = v; app.lock.grace = v }, { Text(l) }) }
    }
}

private sealed interface Bk {
    data object Idle : Bk
    data class Busy(val text: String, val p: Float) : Bk
    data class Preview(val m: Manifest) : Bk
    data class Said(val title: String, val text: String) : Bk
}

/** Việc sao lưu sống ngoài màn hình, xoay máy hay chuyển màn không làm đứt. */
class BackupJob(private val app: App) {
    internal val state = kotlinx.coroutines.flow.MutableStateFlow<Any>(Bk.Idle)
    private val prefs = app.getSharedPreferences("saoluu", Context.MODE_PRIVATE)
    val last get() = prefs.getLong("last", 0)
    private var shown = -1
    private fun step(t: String): (Float) -> Unit = { p -> (p * 100).toInt().let { if (it != shown) { shown = it; state.value = Bk.Busy(t, p) } } }

    fun save(to: Uri, pw: CharArray?) {
        if (state.value is Bk.Busy) return
        state.value = Bk.Busy("Đang sao lưu", 0f)
        app.scope.launch(Dispatchers.IO) {
            try {
                val r = app.contentResolver
                val m = (r.openOutputStream(to, "wt") ?: throw BackupError("Không ghi được vào nơi đã chọn")).use { app.backup.export(app.repo, it, pw, step("Đang sao lưu")) }
                // Đọc lại chính tệp vừa ghi rồi mới báo xong.
                (r.openInputStream(to) ?: throw BackupError("Không đọc lại được tệp vừa ghi")).use { app.backup.scan(it, pw, progress = step("Đang kiểm lại tệp vừa ghi")) }
                prefs.edit().putLong("last", System.currentTimeMillis()).apply()
                state.value = Bk.Said("Đã sao lưu và kiểm lại", describe(m) + if (m.missing > 0) "\nCó ${m.missing} tệp đã mất từ trước nên không nằm trong bản này." else "")
            } catch (e: Throwable) {
                runCatching { DocumentsContract.deleteDocument(app.contentResolver, to) }
                state.value = Bk.Said("Chưa sao lưu được", (e as? BackupError)?.message ?: "Không ghi được tệp. Kiểm tra dung lượng trống hoặc chọn nơi khác.")
            } finally { pw?.fill(' ') }
        }
    }

    fun load(from: Uri, pw: CharArray?, needPassword: () -> Unit) {
        if (state.value is Bk.Busy) return
        state.value = Bk.Busy("Đang kiểm tệp sao lưu", 0f)
        app.scope.launch(Dispatchers.IO) {
            try {
                val m = (app.contentResolver.openInputStream(from) ?: throw BackupError("Không mở được tệp")).use { app.backup.prepare(it, pw, step("Đang kiểm tệp sao lưu")) }
                state.value = Bk.Preview(m)
            } catch (e: Backup.NeedPassword) { state.value = Bk.Idle; withContext(Dispatchers.Main) { needPassword() }
            } catch (e: Throwable) { state.value = Bk.Said("Chưa khôi phục được", ((e as? BackupError)?.message ?: "Không mở được tệp") + ". Dữ liệu hiện tại vẫn nguyên.")
            } finally { pw?.fill(' ') }
        }
    }

    companion object {
        fun describe(m: Manifest) = "${m.count("notes")} ghi nhớ, ${m.count("images")} ảnh, ${m.count("pdfs")} PDF, ${m.count("audios")} âm thanh, ${m.count("reminders")} lời nhắc, ${m.count("collections")} nhóm, ${m.count("tags")} tag, ${m.count("drafts")} nháp. Tổng ${bytes(m.total)}."
    }
}

@Composable
fun BackupScreen(app: App, back: () -> Unit) {
    val st by app.backupJob.state.collectAsState()
    var ask by remember { mutableStateOf<String?>(null) }           // save | open
    var plain by remember { mutableStateOf(false) }
    var from by rememberSaveable { mutableStateOf<String?>(null) }
    var pw by remember { mutableStateOf<CharArray?>(null) }
    var undo by remember { mutableStateOf(false) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> if (u != null) app.backupJob.save(u, pw); pw = null }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) { from = u.toString(); app.backupJob.load(u, null) { ask = "open" } } }
    val name = "NhoNhanh-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".nnbk"
    val busy = st as? Bk.Busy
    BackHandler { back() }

    if (ask == "save") PasswordDialog("Đặt mật khẩu sao lưu", true, { ask = null }) { ask = null; pw = it; create.launch(name) }
    if (ask == "open") PasswordDialog("Nhập mật khẩu của tệp", false, { ask = null }) { p -> ask = null; app.backupJob.load(Uri.parse(from), p) { ask = "open" } }
    if (plain) Confirm("Sao lưu không mật khẩu?", "Ai có tệp này cũng đọc được mọi ghi nhớ, ảnh và bản ghi âm của bạn.", "Vẫn sao lưu", { plain = false }) { plain = false; pw = null; create.launch(name) }
    if (undo) Confirm("Quay lại dữ liệu trước khi khôi phục?", "App sẽ mở lại. Dữ liệu hiện tại được giữ để đổi ngược nếu cần.", "Quay lại", { undo = false }) { undo = false; runCatching { app.backup.undo() }.onSuccess { app.restart() } }
    (st as? Bk.Said)?.let { s -> AlertDialog({ app.backupJob.state.value = Bk.Idle }, { TextButton({ app.backupJob.state.value = Bk.Idle }) { Text("Đóng") } }, title = { Text(s.title) }, text = { Text(s.text) }) }
    (st as? Bk.Preview)?.let { s ->
        val no = { app.backup.cancel(); app.backupJob.state.value = Bk.Idle }
        AlertDialog(no, { TextButton({ app.backup.commit(); app.restart() }) { Text("Thay dữ liệu") } }, dismissButton = { TextButton(no) { Text("Không") } },
            title = { Text("Khôi phục bản ngày ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("vi")).format(Date(s.m.createdAt))}?") },
            text = { Text("Tệp đã kiểm đủ: ${BackupJob.describe(s.m)}\n\nToàn bộ dữ liệu đang có sẽ được thay bằng bản này. App giữ lại dữ liệu cũ để quay lại nếu cần.") })
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.back, "Quay lại") { back() }; Text("Sao lưu và khôi phục", style = MaterialTheme.typography.titleLarge) }
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            Text("Một tệp chứa toàn bộ ghi nhớ, ảnh, PDF, âm thanh, chữ đã đọc, nhóm, tag và lời nhắc. Hãy cất ở Drive hoặc máy tính, đừng chỉ để trong điện thoại này.")
            Text(if (app.backupJob.last > 0) "Lần sao lưu gần nhất: " + moment(app.backupJob.last) else "Chưa sao lưu lần nào", fontWeight = FontWeight.SemiBold)
            if (busy != null) { Text("${busy.text} ${(busy.p * 100).toInt()}%. Đừng đóng app."); LinearProgressIndicator({ busy.p }, Modifier.fillMaxWidth()) }
            Button({ ask = "save" }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = busy == null) { Text("Sao lưu có mật khẩu") }
            TextButton({ plain = true }, enabled = busy == null) { Text("Sao lưu không mật khẩu") }
            HorizontalDivider()
            OutlinedButton({ pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = busy == null) { Text("Khôi phục từ tệp") }
            if (app.backup.canUndo) {
                Notice("Còn giữ dữ liệu trước lần khôi phục gần nhất.", action = "Quay lại") { undo = true }
                TextButton({ app.scope.launch(Dispatchers.IO) { app.backup.forgetOld() }; back() }) { Text("Xóa dữ liệu cũ đó để lấy lại dung lượng") }
            }
        }
    }
}

@Composable
private fun PasswordDialog(title: String, fresh: Boolean, close: () -> Unit, ok: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val hide = PasswordVisualTransformation()
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(a, { a = it }, label = { Text("Mật khẩu") }, singleLine = true, visualTransformation = hide, keyboardOptions = kb)
            if (fresh) {
                OutlinedTextField(b, { b = it }, label = { Text("Nhập lại mật khẩu") }, singleLine = true, visualTransformation = hide, keyboardOptions = kb)
                Text(if (a.isNotEmpty() && a.length < 8) "Cần ít nhất 8 ký tự." else if (b.isNotEmpty() && a != b) "Hai lần nhập chưa giống nhau." else "Quên mật khẩu là không mở lại được tệp này. App không lưu mật khẩu.")
            }
        }
    }, confirmButton = { TextButton({ ok(a.toCharArray()) }, enabled = if (fresh) a.length >= 8 && a == b else a.isNotEmpty()) { Text("Tiếp tục") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}
