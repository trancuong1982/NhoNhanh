package vn.tomtom.nhonhanh.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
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
import vn.tomtom.nhonhanh.data.Book
import vn.tomtom.nhonhanh.data.Lost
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
    val ctx = LocalContext.current
    val can = onResume { app.lock.available() }
    fun open() { app.lock.prompt()?.let { ask.launch(it) } }
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (auto && !asked) { asked = true; open() } }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(24.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Tile(Ic.lock, Hue.INDIGO, 84.dp)
            Text("Nhớ Nhanh đang khóa", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (can) Button({ open() }, Modifier.heightIn(min = 52.dp)) { Text("Mở khóa") }
            else {
                Text("Máy hiện không có khóa màn hình nên không xác nhận được chủ máy. Hãy đặt lại mã khóa hoặc vân tay cho máy, rồi quay lại đây. Dữ liệu vẫn còn nguyên.", textAlign = TextAlign.Center)
                Button({ ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_SECURITY_SETTINGS)) }, Modifier.heightIn(min = 52.dp)) { Text("Mở cài đặt bảo mật") }
            }
        }
    }
}

/** Dữ liệu chưa sẵn sàng sau khi đổi sổ. Không mở app trên dữ liệu dở, cũng không tạo sổ trống đè lên. */
@Composable
fun Broken(app: App) = Surface(Modifier.fillMaxSize()) {
    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(16.dp)) {
        Text("Chưa mở được dữ liệu", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(app.broken.orEmpty())
        Text("Hãy giải phóng dung lượng máy rồi bấm Thử lại. Đừng gỡ app hay xóa dữ liệu app.")
        Button({ app.restart() }, Modifier.heightIn(min = 52.dp)) { Text("Thử lại") }
    }
}

/** Báo kết quả đổi sổ sau khi app đã mở lại và kiểm xong. */
@Composable
fun SwapNews(app: App) {
    val t = app.swapNews.collectAsState().value ?: return
    val ok = { app.swapNews.value = null; app.backup.swap.clearResult() }
    // Chỉ đóng bằng nút Đóng. Phím Quay lại bấm lúc đang đổi sổ có thể tới muộn, rơi đúng vào hộp này và làm mất kết quả.
    AlertDialog({}, { TextButton(ok) { Text("Đóng") } }, title = { Text("Dữ liệu của app") }, text = { Text(t) },
        properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false))
}

/** Phủ lên mọi màn hình của app khi đang thay sổ. Không đóng được bằng Back hay chạm ra ngoài. */
@Composable
fun Changing(app: App) {
    if (app.changing.collectAsState().value) AlertDialog({}, {}, title = { Text("Đang thay dữ liệu") }, text = { Text("App sẽ tự mở lại sau vài giây. Đừng tắt app.") },
        properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LockSettings(app: App) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(app.lock.on) }
    var grace by remember { mutableLongStateOf(app.lock.grace) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) { app.lock.set(!on); on = app.lock.on } }
    val secure = onResume { app.lock.available() }
    // Cả dòng là một công tắc: vùng chạm lớn, TalkBack đọc tên kèm trạng thái.
    Line(Ic.lock, Hue.PURPLE, "Khóa app", if (secure) "Mở bằng vân tay, khuôn mặt hoặc mã khóa của máy. Khi bật, widget và thông báo ẩn nội dung. Khóa này che giao diện, không mã hóa dữ liệu trong máy."
                else "Máy chưa đặt khóa màn hình. Đặt khóa cho máy trước rồi mới bật được.",
        Modifier.toggleable(on, secure, androidx.compose.ui.semantics.Role.Switch) { app.lock.prompt()?.let { ask.launch(it) } ?: toast(ctx, "Hãy đặt khóa màn hình cho máy trước") }) { Switch(on, null, enabled = secure) }
    if (on) FlowRow(Modifier.padding(start = 68.dp, end = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0L to "Khóa ngay", 60_000L to "Sau 1 phút", 300_000L to "Sau 5 phút").forEach { (v, l) -> FilterChip(grace == v, { grace = v; app.lock.grace = v }, { Text(l) }) }
    }
}

private sealed interface Bk {
    data object Idle : Bk
    data class Busy(val text: String, val p: Float) : Bk
    data class Preview(val m: Manifest, val lost: List<Lost>) : Bk
    /** Tệp có mật khẩu, đang chờ nhập. Nằm ngoài màn hình nên khóa app hay dựng lại màn hình không làm mất câu hỏi. */
    data class Need(val from: Uri) : Bk
    data class Said(val title: String, val text: String) : Bk
}

/** Việc sao lưu sống ngoài màn hình, xoay máy hay chuyển màn không làm đứt. */
class BackupJob(private val app: App) {
    internal val state = kotlinx.coroutines.flow.MutableStateFlow<Any>(Bk.Idle)
    private val prefs = app.getSharedPreferences("saoluu", Context.MODE_PRIVATE)
    val last get() = prefs.getLong("last", 0)
    private var shown = -1
    private fun step(t: String): (Float) -> Unit = { p -> (p * 100).toInt().let { if (it != shown) { shown = it; state.value = Bk.Busy(t, p) } } }

    /** Chỉ ghi loại lỗi và vị trí trong mã. Không ghi lời nhắn lỗi vì có thể chứa đường dẫn hay tên tệp. */
    private fun trace(e: Throwable) {
        if (e is BackupError) return
        generateSequence(e) { it.cause }.take(4).forEach { x -> android.util.Log.w("NhoNhanh", x.javaClass.name + x.stackTrace.take(14).joinToString("") { "\n  at $it" }) }
    }

    /** Bản có mật khẩu. Không nhận null: thiếu mật khẩu thì nơi gọi phải hỏi lại, không có đường nào tự rơi sang bản không mã hóa. */
    fun save(to: Uri, pw: CharArray) = write(to, pw)
    /** Bản không mã hóa. Chỉ gọi sau khi người dùng đã xác nhận rõ. */
    fun savePlain(to: Uri) = write(to, null)

    /** Người dùng thôi không nhập lại mật khẩu: bỏ tệp trống mà trình chọn tệp đã tạo sẵn. */
    fun abandon(to: Uri) {
        app.scope.launch(Dispatchers.IO) {
            if (app.repo.files.info(to)?.second == 0L) runCatching { DocumentsContract.deleteDocument(app.contentResolver, to) }
            state.value = Bk.Said("Đã hủy sao lưu", "Chưa tạo bản sao lưu nào.")
        }
    }

    private fun write(to: Uri, pw: CharArray?) {
        if (state.value is Bk.Busy || app.changing.value) { pw?.fill(' '); return }
        state.value = Bk.Busy("Đang sao lưu", 0f)
        val pack = java.io.File(app.filesDir, "restore/goi.nnbk")
        var mine = true
        app.scope.launch(Dispatchers.IO) {
            try {
                app.busy(true)?.let { throw BackupError(it) }
                val r = app.contentResolver
                // Không ghi đè lên một tệp đã có nội dung: đó có thể là bản sao lưu tốt gần nhất.
                if ((app.repo.files.info(to)?.second ?: 0) > 0) { mine = false; throw BackupError("Tệp đã chọn có sẵn nội dung. Hãy đặt tên khác để không mất bản sao lưu cũ") }
                pack.parentFile!!.mkdirs()
                // Gói và kiểm trong máy trước, đạt rồi mới chép ra nơi người dùng chọn, sau đó đọc lại chính tệp đó.
                val m = java.io.FileOutputStream(pack).use { o -> app.backup.export(app.repo, o, pw, step("Đang đóng gói")) }
                pack.inputStream().use { app.backup.scan(it, pw, progress = step("Đang kiểm từng tệp")) }
                // Chốt cuối: tệp phải đúng loại người dùng đã chọn, xét trên chính tệp sắp chép ra ngoài.
                if (Backup.encrypted(pack) != (pw != null)) throw BackupError("Tệp sao lưu không đúng loại đã chọn")
                val want = Book.sha(pack)
                (r.openOutputStream(to, "wt") ?: throw BackupError("Không ghi được vào nơi đã chọn")).use { o -> val all = pack.length().coerceAtLeast(1); var n = 0L; val p = step("Đang chép ra nơi đã chọn"); pack.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; o.write(b, 0, k); n += k; p(n.toFloat() / all) } } }
                state.value = Bk.Busy("Đang đọc lại tệp vừa ghi", 1f)
                val got = java.security.MessageDigest.getInstance("SHA-256")
                (r.openInputStream(to) ?: throw BackupError("Không đọc lại được tệp vừa ghi")).use { i -> val b = ByteArray(1 shl 16); while (true) { val k = i.read(b); if (k < 0) break; got.update(b, 0, k) } }
                if (got.digest().joinToString("") { "%02x".format(it) } != want) throw BackupError("Tệp ở nơi đã chọn không khớp với bản gốc")
                prefs.edit().putLong("last", System.currentTimeMillis()).apply()
                state.value = if (m.missing.isEmpty()) Bk.Said("Đã sao lưu đủ và kiểm lại", describe(m))
                    else Bk.Said("Bản sao lưu không hoàn chỉnh", describe(m) + "\n\n" + lostText(m.missing))
            } catch (e: Throwable) {
                trace(e)
                if (mine) runCatching { DocumentsContract.deleteDocument(app.contentResolver, to) }
                state.value = Bk.Said("Chưa sao lưu được", (e as? BackupError)?.message ?: "Không ghi được tệp. Kiểm tra dung lượng trống hoặc chọn nơi khác.")
            } finally { pack.delete(); pw?.fill(' ') }
        }
    }

    /**
     * Thay sổ (m khác null) hoặc quay lại sổ trước. Gọi trên luồng chính, ngay khi người dùng xác nhận.
     * Từ đây tới khi app mở lại không việc nào ghi được nữa. Không đổi được thì mọi việc chạy tiếp như chưa có gì.
     */
    fun change(m: Manifest?) {
        if (state.value is Bk.Busy || !app.changing.compareAndSet(false, true)) return
        state.value = Bk.Busy("Đang chuẩn bị đổi dữ liệu", 0f)
        app.scope.launch(Dispatchers.IO) {
            try {
                app.mark("xac-nhan")
                val go = if (m != null) ({ app.backup.commit(m) }) else app.backup.readyUndo()
                app.quiet()
                go()
                app.mark("da-ghi-nhat-ky")
            } catch (e: Throwable) {
                trace(e)
                if (m != null) runCatching { app.backup.cancel() }
                state.value = Bk.Said("Chưa đổi được dữ liệu", ((e as? BackupError)?.message ?: "Không ghi được nhật ký, có thể máy hết dung lượng") + ". Dữ liệu hiện tại vẫn nguyên.")
                app.resume()
                return@launch
            }
            // Nhật ký đã ghi: chỉ còn một đường là mở lại app.
            app.mark("mo-lai")
            app.restart()
        }
    }

    fun load(from: Uri, pw: CharArray?) {
        if (state.value is Bk.Busy || app.changing.value) return
        state.value = Bk.Busy("Đang kiểm tệp sao lưu", 0f)
        app.scope.launch(Dispatchers.IO) {
            try {
                val m = (app.contentResolver.openInputStream(from) ?: throw BackupError("Không mở được tệp")).use { app.backup.prepare(it, pw, step("Đang dựng lại chỉ mục tìm kiếm"), step("Đang kiểm tệp sao lưu")) }
                state.value = Bk.Preview(m, app.backup.warn)
            } catch (e: Backup.NeedPassword) { state.value = Bk.Need(from)
            } catch (e: Throwable) { trace(e); state.value = Bk.Said("Chưa khôi phục được", ((e as? BackupError)?.message ?: "Không mở được tệp") + ". Dữ liệu hiện tại vẫn nguyên.")
            } finally { pw?.fill(' ') }
        }
    }

    companion object {
        fun lostText(l: List<Lost>) = "Thiếu ${l.size} tệp:\n" + l.take(15).joinToString("\n") { "• " + (it.file.ifEmpty { "Tệp ${it.sha.take(8)}" }) + if (it.note.isNotEmpty()) " trong “${it.note}”" else "" } + if (l.size > 15) "\nvà ${l.size - 15} tệp khác" else ""
        fun describe(m: Manifest) = "${m.count("notes")} ghi nhớ, ${m.count("images")} ảnh, ${m.count("pdfs")} PDF, ${m.count("audios")} âm thanh, ${m.count("reminders")} lời nhắc, ${m.count("collections")} nhóm, ${m.count("tags")} tag, ${m.count("drafts")} nháp. Tổng ${bytes(m.total)}."
    }
}

@Composable
fun BackupScreen(app: App, back: () -> Unit) {
    val st by app.backupJob.state.collectAsState()
    var ask by remember { mutableStateOf(false) }
    var plain by remember { mutableStateOf(false) }
    var pw by remember { mutableStateOf<CharArray?>(null) }
    var undo by remember { mutableStateOf(false) }
    var forget by remember { mutableStateOf(false) }
    if (forget) Confirm("Xóa dữ liệu trước đó?", "Sẽ không còn quay lại được sổ có ${app.backup.swap.previousNotes} ghi nhớ trước lần đổi gần nhất.", "Xóa", { forget = false }) { forget = false; if (!app.changing.value) app.scope.launch(Dispatchers.IO) { app.backup.swap.forget() }; back() }
    // Loại bản đã chọn sống qua việc Android dựng lại màn hình hay tắt app. Mật khẩu thì không bao giờ được ghi vào trạng thái lưu.
    var plainOk by rememberSaveable { mutableStateOf(false) }
    var target by rememberSaveable { mutableStateOf<String?>(null) }   // nơi lưu đã chọn nhưng mật khẩu không còn
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u ->
        val p = pw; val ok = plainOk
        pw = null; plainOk = false
        if (u == null) p?.fill(' ') else if (p != null) app.backupJob.save(u, p) else if (ok) app.backupJob.savePlain(u) else target = u.toString()
    }
    target?.let { t ->
        PasswordDialog("Nhập lại mật khẩu", true, { target = null; app.backupJob.abandon(Uri.parse(t)) }, "App đã bị đóng và mở lại trong lúc bạn chọn nơi lưu, nên mật khẩu không còn. Chưa có gì được ghi ra tệp.") { target = null; app.backupJob.save(Uri.parse(t), it) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) app.backupJob.load(u, null) }
    val name = "NhoNhanh-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".nnbk"
    val busy = st as? Bk.Busy
    BackHandler { back() }

    if (ask) PasswordDialog("Đặt mật khẩu sao lưu", true, { ask = false }) { ask = false; pw = it; plainOk = false; create.launch(name) }
    (st as? Bk.Need)?.let { n -> PasswordDialog("Nhập mật khẩu của tệp", false, { app.backupJob.state.value = Bk.Idle }) { app.backupJob.load(n.from, it) } }
    if (plain) Confirm("Sao lưu không mật khẩu?", "Ai có tệp này cũng đọc được mọi ghi nhớ, ảnh và bản ghi âm của bạn.", "Vẫn sao lưu", { plain = false }) { plain = false; pw = null; plainOk = true; create.launch(name) }
    if (undo) Confirm("Quay lại dữ liệu trước khi khôi phục?", "App sẽ mở lại. Dữ liệu hiện tại được giữ để đổi ngược nếu cần.", "Quay lại", { undo = false }) { undo = false; app.backupJob.change(null) }
    (st as? Bk.Said)?.let { s -> AlertDialog({ app.backupJob.state.value = Bk.Idle }, { TextButton({ app.backupJob.state.value = Bk.Idle }) { Text("Đóng") } }, title = { Text(s.title) }, text = { Text(s.text) }) }
    (st as? Bk.Preview)?.let { s ->
        val no = { if (!app.changing.value) { app.backup.cancel(); app.backupJob.state.value = Bk.Idle } }
        AlertDialog(no, { TextButton({ app.backupJob.change(s.m) }) { Text(if (s.lost.isEmpty()) "Thay dữ liệu" else "Vẫn thay bằng bản thiếu") } }, dismissButton = { TextButton(no) { Text("Không") } },
            title = { Text("Khôi phục bản ngày ${SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("vi")).format(Date(s.m.createdAt))}?") },
            text = { Text((if (s.lost.isEmpty()) "Bản đầy đủ, đã kiểm từng tệp. " else "BẢN KHÔNG HOÀN CHỈNH. ${BackupJob.lostText(s.lost)}\n\n") + "${BackupJob.describe(s.m)}\n\nToàn bộ dữ liệu đang có sẽ được thay bằng bản này. App giữ lại dữ liệu đang có để quay lại nếu cần, và bỏ bản giữ cũ hơn.", Modifier.verticalScroll(rememberScrollState())) })
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.back, "Quay lại") { back() }; Text("Sao lưu và khôi phục", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                Tile(Ic.cloud, Hue.GREEN, 52.dp)
                Text(if (app.backupJob.last > 0) "Lần sao lưu gần nhất: " + moment(app.backupJob.last) else "Chưa sao lưu lần nào", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text("Một tệp chứa toàn bộ ghi nhớ, ảnh, PDF, âm thanh, chữ đã đọc, nhóm, tag và lời nhắc. Hãy cất ở Drive hoặc máy tính, đừng chỉ để trong điện thoại này.")
            if (busy != null) { Text("${busy.text} ${(busy.p * 100).toInt()}%. Đừng đóng app."); LinearProgressIndicator({ busy.p }, Modifier.fillMaxWidth()) }
            Button({ ask = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = busy == null) { Text("Sao lưu có mật khẩu") }
            TextButton({ plain = true }, enabled = busy == null) { Text("Sao lưu không mật khẩu") }
            HorizontalDivider()
            OutlinedButton({ pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = busy == null) { Text("Khôi phục từ tệp") }
            if (app.backup.canUndo) {
                Notice("Còn giữ sổ trước lần đổi gần nhất, có ${app.backup.swap.previousNotes} ghi nhớ.", action = "Quay lại") { if (busy == null) undo = true }
                TextButton({ forget = true }, enabled = busy == null) { Text("Xóa dữ liệu cũ đó để lấy lại dung lượng") }
            }
        }
    }
}

@Composable
private fun PasswordDialog(title: String, fresh: Boolean, close: () -> Unit, note: String? = null, ok: (CharArray) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    val hide = PasswordVisualTransformation()
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            if (note != null) Text(note)
            OutlinedTextField(a, { a = it }, label = { Text("Mật khẩu") }, singleLine = true, visualTransformation = hide, keyboardOptions = kb)
            if (fresh) {
                OutlinedTextField(b, { b = it }, label = { Text("Nhập lại mật khẩu") }, singleLine = true, visualTransformation = hide, keyboardOptions = kb)
                Text(if (a.isNotEmpty() && a.length < 8) "Cần ít nhất 8 ký tự." else if (b.isNotEmpty() && a != b) "Hai lần nhập chưa giống nhau." else "Quên mật khẩu là không mở lại được tệp này. App không lưu mật khẩu.")
            }
        }
    }, confirmButton = { TextButton({ ok(a.toCharArray()) }, enabled = if (fresh) a.length >= 8 && a == b else a.isNotEmpty()) { Text("Tiếp tục") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}
