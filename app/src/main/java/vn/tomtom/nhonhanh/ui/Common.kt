package vn.tomtom.nhonhanh.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.core.Term
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.Attachment
import vn.tomtom.nhonhanh.data.Full
import vn.tomtom.nhonhanh.data.Intake
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

fun day(t: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = t }
    val sameYear = now[Calendar.YEAR] == c[Calendar.YEAR]
    fun f(p: String) = SimpleDateFormat(p, Locale("vi")).format(Date(t))
    return when {
        sameYear && now[Calendar.DAY_OF_YEAR] == c[Calendar.DAY_OF_YEAR] -> "Hôm nay, " + f("HH:mm")
        sameYear -> f("dd/MM")
        else -> f("dd/MM/yyyy")
    }
}

fun moment(t: Long): String {
    val d = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val h = SimpleDateFormat("HH:mm", Locale("vi")).format(Date(t))
    return when (java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(), d)) {
        0L -> "Hôm nay, $h"; 1L -> "Ngày mai, $h"; -1L -> "Hôm qua, $h"
        else -> SimpleDateFormat("dd/MM/yyyy, HH:mm", Locale("vi")).format(Date(t))
    }
}

fun clock(ms: Long): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60) }

/** Đọc lại một giá trị mỗi khi quay về màn hình, ví dụ quyền vừa đổi trong Cài đặt. */
@Composable
fun <T> onResume(f: () -> T): T {
    var n by remember { mutableIntStateOf(0) }
    val o = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(o) {
        val l = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) n++ }
        o.lifecycle.addObserver(l)
        onDispose { o.lifecycle.removeObserver(l) }
    }
    return remember(n) { f() }
}

@Composable
fun Notice(text: String, modifier: Modifier = Modifier, action: String? = null, onClick: () -> Unit = {}) =
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 12.dp))
            if (action != null) TextButton(onClick) { Text(action, color = MaterialTheme.colorScheme.onTertiaryContainer, fontWeight = FontWeight.Bold) }
        }
    }

fun bytes(n: Long): String = when {
    n >= 1L shl 20 -> String.format(Locale("vi"), "%.1f MB", n / 1048576.0)
    n >= 1024 -> "${n / 1024} KB"
    else -> "$n byte"
}

fun iconOf(a: Attachment): ImageVector = if (a.isImage) Ic.image else if (a.isAudio) Ic.audio else if (a.isPdf) Ic.pdf else Ic.doc
fun hueOf(a: Attachment): Hue = if (a.isImage) Hue.BLUE else if (a.isAudio) Hue.RED else Hue.TEAL
fun hueOf(f: Full): Hue = f.files.firstOrNull()?.let { hueOf(it) } ?: if (f.note.url != null) Hue.PURPLE else if (Checks.has(f.note.body)) Hue.GREEN else Hue.ORANGE
fun iconOf(f: Full): ImageVector = f.files.firstOrNull()?.let { iconOf(it) }
    ?: if (f.note.url != null) Ic.link else if (Checks.has(f.note.body)) Ic.check else vn.tomtom.nhonhanh.core.Form.of(f.note.template)?.let { iconOf(it).first } ?: Ic.note

fun kindOf(f: Full): String {
    val n = f.files.size
    return when {
        n > 0 && f.files.all { it.isImage } -> "$n ảnh"
        n == 1 && f.files[0].isPdf -> "PDF" + (f.files[0].pages?.let { " $it trang" } ?: "")
        n == 1 && f.files[0].isAudio -> "Ghi âm" + (f.files[0].durationMs?.let { " " + clock(it) } ?: "")
        n > 0 && f.files.all { it.isAudio } -> "$n ghi âm"
        n > 0 -> "$n tệp"
        f.note.url != null -> "Link"
        Checks.has(f.note.body) -> f.note.body.lines().let { l -> val on = l.count { it.startsWith(Checks.ON) }; "$on/${on + l.count { it.startsWith(Checks.OFF) }} việc xong" }
        else -> vn.tomtom.nhonhanh.core.Form.of(f.note.template)?.label ?: "Ghi chú"
    }
}

@Composable
fun rememberThumb(app: App, a: Attachment): State<ImageBitmap?> = produceState<ImageBitmap?>(null, a.sha256) {
    if (a.isImage || a.isPdf) value = withContext(Dispatchers.IO) { app.repo.files.thumb(a.sha256, a.isPdf)?.asImageBitmap() }
}

@Composable
fun Thumb(app: App, a: Attachment?, icon: ImageVector, modifier: Modifier = Modifier, hue: Hue = a?.let { hueOf(it) } ?: Hue.INDIGO) {
    val img = if (a != null && (a.isImage || a.isPdf)) rememberThumb(app, a).value else null
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
        // Viền mảnh để trang giấy trắng không lẫn vào thẻ trắng.
        if (img != null) Image(img, null, Modifier.fillMaxSize().border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop,
            // Ảnh dọc và trang giấy thường có phần dễ nhận ra ở trên cùng: tên cửa hàng, tiêu đề.
            alignment = if (img.height > img.width * 1.15f) Alignment.TopCenter else Alignment.Center)
        else Icon(icon, null, Modifier.size(26.dp), tint = hue.ink())
    }
}

@Composable
fun marked(s: String, terms: List<Term>) = buildAnnotatedString {
    append(s)
    val c = highlight()
    T.hits(s, terms).forEach { addStyle(SpanStyle(background = c, fontWeight = FontWeight.SemiBold), it.first, it.last + 1) }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, border = cardLine()) { Column(content = content) }

@Composable
fun Row2(app: App, f: Full, sub: String, modifier: Modifier = Modifier, more: String? = null, peek: String? = null, end: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        val a = f.files.firstOrNull()
        Thumb(app, a, iconOf(f), Modifier.size(48.dp), hueOf(f))
        Column(Modifier.weight(1f)) {
            Text(nameOf(app, f), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (peek != null) Text(peek, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (f.note.temp) TempTag()
                Text(sub, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (more != null) Text(more, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (f.note.pinned) Icon(Ic.pin, "Đã ghim", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        end()
    }

/** Nhãn nhỏ, một kiểu cho cả app. */
@Composable
fun Label(t: String, hue: Hue = Hue.INDIGO) = Surface(shape = RoundedCornerShape(8.dp), color = hue.soft(), contentColor = hue.ink()) { Text(t, Modifier.padding(horizontal = 8.dp, vertical = 1.dp), style = MaterialTheme.typography.labelMedium) }
/** Nhãn của ghi nhớ lưu tạm. */
@Composable
fun TempTag() = Label("Tạm")
/** Nối các thông tin phụ trên một dòng. */
fun dots(vararg s: String?) = s.filter { !it.isNullOrEmpty() }.joinToString(" · ")

/** Hai chế độ lưu, chọn một. Lưu lâu dài luôn đứng đầu và là mặc định. */
@Composable
fun ModeRows(temp: Boolean, set: (Boolean) -> Unit) = Column(Modifier.selectableGroup()) {
    listOf(Triple(false, "Lưu lâu dài", "Nhắc xong vẫn giữ ghi nhớ."), Triple(true, "Lưu tạm đến khi hoàn thành", "Hoàn thành thì chuyển vào Thùng rác.")).forEach { (k, t, s) ->
        Row(Modifier.fillMaxWidth().selectable(temp == k, role = Role.RadioButton) { set(k) }.heightIn(min = 48.dp).padding(vertical = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            RadioButton(temp == k, null)
            Column(Modifier.weight(1f)) { Text(t, style = MaterialTheme.typography.bodyLarge); Text(s, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Người dùng bấm Đã hoàn thành. Báo kết quả kèm Hoàn tác; giờ nhắc cũ đã qua thì mở ghi nhớ với sẵn hộp chọn giờ. */
fun finishNote(app: App, c: Context, id: String, go: (String) -> Unit, say: (Say) -> Unit) = app.scope.launch {
    val x = app.repo.finish(id) ?: return@launch
    say(Say("Đã hoàn thành và chuyển vào Thùng rác", "Hoàn tác" to { app.scope.launch { if (app.repo.unfinish(x) == true) again(c, id, go) }; Unit }))
}
/** Giữ ghi nhớ & tắt nhắc: thành ghi nhớ lâu dài, không vào Thùng rác. */
fun keepNote(app: App, c: Context, id: String, go: (String) -> Unit, say: (Say) -> Unit) = app.scope.launch {
    val back = app.repo.keep(id) ?: return@launch
    say(Say("Đã chuyển sang lưu lâu dài và tắt nhắc", "Hoàn tác" to { app.scope.launch { if (back()) again(c, id, go) }; Unit }))
}
private suspend fun again(c: Context, id: String, go: (String) -> Unit) = withContext(Dispatchers.Main) { toast(c, "Giờ nhắc cũ đã qua, hãy chọn giờ khác"); go("note:$id:plan") }

/** Ô vuông bo góc chứa icon màu trên nền nhẹ. Dùng chung cho nút ghi nhanh, cài đặt và hướng dẫn. */
@Composable
fun Tile(icon: ImageVector, hue: Hue, size: androidx.compose.ui.unit.Dp = 40.dp, back: Color = hue.tile()) =
    Box(Modifier.size(size).clip(RoundedCornerShape(size * .3f)).background(back), Alignment.Center) { Icon(icon, null, Modifier.size(size * .56f), tint = hue.ink()) }

@Composable
fun Head(t: String, m: Modifier = Modifier) = Text(t, m.semantics { heading() }.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), fontWeight = FontWeight.Bold)

/** Dòng có icon màu, tên, mô tả và phần cuối dòng. Dùng cho Cài đặt và Cần xử lý. */
@Composable
fun Line(icon: ImageVector, hue: Hue, title: String, sub: String? = null, modifier: Modifier = Modifier, back: Color = hue.tile(), end: @Composable () -> Unit = {}) =
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Tile(icon, hue, back = back)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        end()
    }
/** Dấu mở tiếp ở cuối thẻ. Chữ máy rất lớn thì nhường chỗ cho chữ. */
@Composable
fun Chevron(tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) { if (androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.5f) Icon(Ic.next, null, Modifier.size(20.dp), tint = tint) }
@Composable
fun Split() = HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun IconBtn(icon: ImageVector, label: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, label, tint = tint) }

@Composable
fun Empty(title: String, text: String, icon: ImageVector = Ic.inbox, hue: Hue = Hue.INDIGO, action: @Composable () -> Unit = {}) =
    Column(Modifier.fillMaxWidth().padding(24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(84.dp).clip(androidx.compose.foundation.shape.CircleShape).background(hue.tile()), Alignment.Center) { Icon(icon, null, Modifier.size(40.dp), tint = hue.ink()) }
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action()
    }

@Composable
fun Confirm(title: String, text: String, yes: String, onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onNo, title = { Text(title) }, text = { Text(text) },
    confirmButton = { TextButton(onYes) { Text(yes) } }, dismissButton = { TextButton(onNo) { Text("Không") } })

fun toast(c: Context, s: String) {
    val main = android.os.Looper.getMainLooper()
    if (android.os.Looper.myLooper() == main) Toast.makeText(c, s, Toast.LENGTH_LONG).show() else android.os.Handler(main).post { Toast.makeText(c, s, Toast.LENGTH_LONG).show() }
}

fun openLink(c: Context, url: String) = try {
    c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
} catch (e: ActivityNotFoundException) { toast(c, "Máy chưa có app mở link này") }

suspend fun uriOf(app: App, a: Attachment): Uri = withContext(Dispatchers.IO) {
    FileProvider.getUriForFile(app, "${app.packageName}.files", app.repo.files.export(a))
}

suspend fun openFile(app: App, c: Context, a: Attachment) = try {
    c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uriOf(app, a), a.mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
} catch (e: ActivityNotFoundException) { toast(c, "Máy chưa có app mở loại tệp này") }

suspend fun share(app: App, c: Context, text: String, files: List<Attachment>) {
    val uris = ArrayList(files.map { uriOf(app, it) })
    val i = Intent(if (uris.size > 1) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND)
    if (text.isNotBlank()) i.putExtra(Intent.EXTRA_TEXT, text)
    if (uris.isEmpty()) i.type = "text/plain" else {
        i.type = if (files.all { it.isImage }) "image/*" else if (files.size == 1) files[0].mime else "*/*"
        if (uris.size == 1) i.putExtra(Intent.EXTRA_STREAM, uris[0]) else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        i.clipData = ClipData.newRawUri("", uris[0]).also { cd -> uris.drop(1).forEach { u -> cd.addItem(ClipData.Item(u)) } }
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    c.startActivity(Intent.createChooser(i, "Chia sẻ ghi nhớ"))
}

/**
 * Tạo bản sao. Đủ tệp thì làm ngay, không hỏi. Gốc còn thiếu tệp thì nói rõ thiếu mấy tệp và hỏi trước; đang chép dở thì đợi chép xong.
 */
@Composable
fun CopyDialog(app: App, id: String, close: () -> Unit, done: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var lack by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    fun make() { scope.launch { val c = app.repo.duplicate(id); close(); if (c != null) done(c) else toast(ctx, "Đang chép tệp vào ghi nhớ này. Đợi chép xong rồi tạo bản sao.") } }
    LaunchedEffect(id) { val l = app.repo.dao.intakeOf(id); val n = l.count { it.state == Intake.FAILED }; if (n == 0) make() else lack = n to l.size }
    lack?.let { (n, all) -> Confirm("Bản sao cũng sẽ thiếu $n tệp", "Ghi nhớ này mới có ${all - n} trên $all tệp. Nên chọn lại $n tệp còn thiếu trước. Nếu vẫn tạo, bản sao sẽ báo còn thiếu như bản gốc.", "Vẫn tạo bản sao", close) { lack = null; make() } }
}
