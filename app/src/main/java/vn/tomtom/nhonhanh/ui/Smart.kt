package vn.tomtom.nhonhanh.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*
import java.time.LocalDate

fun copyText(c: Context, s: String) { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Nhớ Nhanh", s)); toast(c, "Đã sao chép") }

private fun face(k: FactKind): Pair<ImageVector, Hue> = when (k) {
    FactKind.PHONE -> Ic.call to Hue.GREEN; FactKind.EMAIL -> Ic.mail to Hue.BLUE; FactKind.URL -> Ic.link to Hue.PURPLE; FactKind.ADDRESS -> Ic.map to Hue.RED; FactKind.DATE -> Ic.event to Hue.AMBER
    FactKind.MONEY -> Ic.money to Hue.TEAL; FactKind.ACCOUNT -> Ic.money to Hue.BLUE; else -> Ic.code to Hue.INDIGO
}

/** Một dòng: gợi ý của máy (row null) hoặc thông tin người dùng đã xác nhận. */
private class Item(val f: Fact, val row: Known?, val spot: Spot) { val sure get() = row != null; val doubt get() = if (sure) null else f.doubt }

/** Một thao tác dùng giá trị. verb ghép sau "Xác nhận và". Chỉ mở app khác với giá trị điền sẵn, không tự gọi hay gửi. */
internal class Use(val label: String, val verb: String, val run: (String) -> Unit)

/** Thao tác hợp với loại thông tin. Không có thao tác riêng thì là Sao chép. Ngày chỉ có Tạo nhắc khi đủ năm và còn ở phía trước. */
internal fun useOf(c: Context, k: FactKind?, v: String, end: Boolean, locked: Boolean, remind: (LocalDate, Boolean) -> Unit): Use {
    val day = if (k == FactKind.DATE) Facts.day(v) else null
    return when {
        k == FactKind.PHONE && Facts.clean(k, v) != null -> Use("Gọi", "gọi") { launch(c, k, Facts.clean(k, it) ?: it) }
        k == FactKind.EMAIL && Facts.clean(k, v) != null -> Use("Soạn thư", "soạn thư") { launch(c, k, it.trim()) }
        k == FactKind.URL && Facts.safeUrl(v) != null -> Use("Mở link", "mở link") { launch(c, k, it) }
        k == FactKind.ADDRESS -> Use("Bản đồ", "mở bản đồ") { launch(c, k, it) }
        day != null && day.isAfter(LocalDate.now()) && !locked -> Use("Tạo nhắc", "tạo nhắc") { t -> val d = Facts.day(t); if (d != null && d.isAfter(LocalDate.now())) remind(d, end) else toast(c, "Ngày này đã qua nên không tạo nhắc") }
        else -> copyUse(c)
    }
}
internal fun copyUse(c: Context) = Use("Sao chép", "sao chép") { copyText(c, it) }

/** Chữ nguồn hiện có của ghi nhớ: phần người dùng viết trước, rồi từng trang theo thứ tự tệp. */
internal fun partsOf(full: Full, pieces: List<Piece>): List<Part> = listOf(Part(full.note.title + "\n" + full.note.body)) +
    pieces.filter { it.text.isNotBlank() }.sortedBy { p -> full.files.indexOfFirst { it.id == p.attachmentId } * 100_000L + p.page }.map { Part(it.text.take(20_000), it.attachmentId, it.page) }
internal fun waitingOf(full: Full) = full.files.filter { it.textState == TextState.PENDING || it.textState == TextState.RUNNING }.map { it.id }.toSet()

/** "ảnh 2", "PDF trang 3". Bản đang sửa mang bản sao của tệp nên khớp cả theo tệp gốc. */
internal fun fromText(full: Full, file: String?, page: Int): String? {
    val a = full.files.firstOrNull { it.id == file || file != null && it.originId == file } ?: return null
    val pics = full.files.filter { it.isImage }
    return when { a.isPdf -> "PDF trang ${page + 1}"; a.isAudio -> "tóm tắt ghi âm"; pics.size > 1 -> "ảnh ${pics.indexOf(a) + 1}"; else -> "ảnh" }
}
internal fun lostText(s: Spot): String? = when (s.at) { Trace.CHANGED -> "Nguồn đã thay đổi, hãy kiểm lại"; Trace.GONE -> "Tệp nguồn không còn, hãy kiểm lại"; else -> null }

/** Xem đúng ảnh hoặc trang nguồn ngay trên màn đang mở, đóng lại là về chỗ cũ, không mất chữ đang gõ. */
@Composable
internal fun SourceView(app: App, file: String, page: Int, close: () -> Unit) {
    val ctx = LocalContext.current
    val a by produceState<Attachment?>(null, file) { value = app.repo.dao.file(file); if (value == null) { toast(ctx, "Tệp nguồn không còn"); close() } }
    a?.let { x -> Dialog(close, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) { Viewer(app, x.noteId, file, page, 0, "", close) } }
}

/** Gọi, soạn thư, mở bản đồ, mở link: chỉ mở app tương ứng với giá trị điền sẵn. Người dùng tự bấm gọi hoặc gửi ở app đó. */
internal fun launch(c: Context, k: FactKind, v: String) {
    val i = when (k) {
        FactKind.PHONE -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", v, null))
        FactKind.EMAIL -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", v, null))
        FactKind.ADDRESS -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(v)))
        FactKind.URL -> Intent(Intent.ACTION_VIEW, Uri.parse(Facts.safeUrl(v) ?: return toast(c, "Link này không hợp lệ")))
        else -> return
    }
    try { c.startActivity(i) } catch (e: ActivityNotFoundException) { toast(c, "Máy chưa có app phù hợp. Bạn có thể sao chép để dùng.") }
}

@Composable
fun FactsPanel(app: App, full: Full, pieces: List<Piece>, locked: Boolean, view: (String, Int) -> Unit, remind: (LocalDate, Boolean) -> Unit) {
    val id = full.note.id; val ctx = LocalContext.current
    val known by remember(id) { app.repo.dao.watchFacts(id) }.collectAsState(null)
    val rows = known ?: return
    val parts = remember(full, pieces) { partsOf(full, pieces) }; val waiting = waitingOf(full)
    // Gợi ý và việc đối chiếu nguồn cùng tính một lượt, để hai phần không lệch nhau.
    val seen by produceState<Pair<List<Fact>, Map<String, Spot>>?>(null, parts, rows, waiting) {
        value = withContext(Dispatchers.Default) { Facts.of(parts) to rows.associate { it.id to Facts.trace(it.raw, it.fromFile, it.attachmentId, it.page, parts, waiting) } }
    }
    val done = rows.map { it.key }.toSet()
    val sure = rows.filter { it.state == Known.OK }.mapNotNull { k -> FactKind.of(k.kind)?.let { Item(Fact(it, k.value, k.raw, k.label, null, k.attachmentId, k.page), k, seen?.second?.get(k.id) ?: Spot(Trace.WAIT)) } }
    // Link đã có nút mở riêng thì không nhắc lại. Giá trị đã xác nhận thì không gợi ý thêm lần nữa.
    val guess = seen?.first.orEmpty().filter { g -> g.key !in done && !(g.kind == FactKind.URL && g.value == full.note.url) && sure.none { it.f.kind == g.kind && it.f.value == g.value } }.map { Item(it, null, Spot(if (it.file == null) Trace.TEXT else Trace.FILE, it.file, it.page)) }
    // Đã điền vào ô của mẫu (kể cả đã sửa lại ở đó) thì không nhắc lại lần nữa.
    val typed = full.fields.flatMap { listOfNotNull(T.index(it.value), it.raw?.let { x -> T.index(x) }) }.toSet()
    val all = (sure + guess).filter { it.sure && T.index(it.f.value) !in typed || !it.sure && T.index(it.f.value) !in typed && T.index(it.f.raw) !in typed }
    if (all.isEmpty()) return
    var open by rememberSaveable(id) { mutableStateOf(false) }
    var checking by remember { mutableStateOf<Pair<Item, Use?>?>(null) }
    checking?.let { (x, use) -> CheckDialog(app, x.f.label, x.f.kind, x.f.value, x.f.raw, x.doubt, x.spot, use?.verb, { checking = null }) { v ->
        checking = null; app.scope.launch { if (x.row != null && (x.spot.lost || x.f.raw.isBlank())) app.repo.recheck(x.row, v) else app.repo.confirm(id, x.f, v) }; use?.run?.invoke(v)
    } }
    Column {
        Head("Thông tin nhận ra")
        Panel(Modifier.fillMaxWidth()) {
            all.take(if (open) all.size else 3).forEachIndexed { i, x ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val (icon, hue) = face(x.f.kind); val use = useOf(ctx, x.f.kind, x.f.value, x.f.label == "Ngày hết hạn", locked, remind)
                val src = x.spot.file?.let { s -> full.files.firstOrNull { it.id == s && !it.isAudio } }
                // Chưa xác nhận thì mọi nút dùng giá trị đều đi qua bước kiểm. Trong thùng rác thì chỉ xem.
                fun go(u: Use) { if (x.sure) u.run(x.f.value) else checking = x to u }
                val main: Pair<String, () -> Unit>? = if (!x.sure && locked) null else if (x.doubt != null) "Kiểm lại" to { checking = x to null } else use.label to { go(use) }
                InfoRow(null, x.f.value, listOfNotNull(if (x.sure) "Đã xác nhận" else "Chưa xác nhận", x.f.label.replaceFirstChar { it.lowercase() }, x.doubt?.lowercase(), fromText(full, x.spot.file, x.spot.page)).joinToString(", "), lostText(x.spot).takeIf { x.sure },
                    icon to hue, main, listOfNotNull(
                        if (!x.sure && x.doubt == null && !locked) "Đúng, xác nhận" to { app.scope.launch { app.repo.confirm(id, x.f) }; Unit } else null,
                        if (x.sure && x.spot.lost && !locked) "Kiểm lại" to { checking = x to null } else null,
                        if (src != null && (!x.sure || x.spot.lost)) "Xem nguồn" to { view(src.id, x.spot.page) } else null)) {
                    var menu by remember { mutableStateOf(false) }
                    val more = listOfNotNull(
                        if (use.label != "Sao chép" && main != null) "Sao chép" to { go(copyUse(ctx)) } else null,
                        if (src != null && x.sure && !x.spot.lost) "Xem nguồn" to { view(src.id, x.spot.page) } else null,
                        if (!locked) "Sửa cho đúng" to { checking = x to null } else null,
                        if (!locked && x.sure) "Bỏ xác nhận" to { app.scope.launch { app.repo.unconfirm(x.row!!) }; Unit } else null,
                        if (!locked && !x.sure) "Ẩn gợi ý này" to { app.scope.launch { app.repo.confirm(id, x.f, state = Known.HIDDEN) }; Unit } else null)
                    if (more.isNotEmpty()) Box {
                        IconBtn(Ic.more, "Tùy chọn cho ${x.f.value}", MaterialTheme.colorScheme.onSurfaceVariant) { menu = true }
                        DropdownMenu(menu, { menu = false }) { more.forEach { (t, f) -> DropdownMenuItem({ Text(t) }, { menu = false; f() }) } }
                    }
                }
            }
            if (all.size > 3) TextButton({ open = !open }, Modifier.padding(horizontal = 6.dp)) { Text(if (open) "Thu gọn" else "Xem thêm ${all.size - 3}") }
        }
    }
}

/** Một dòng thông tin, dùng chung cho phần máy nhận ra và các ô của mẫu: giá trị, tình trạng, nút chính, và các nút kiểm ngay bên dưới. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InfoRow(top: String?, value: String, sub: String?, warn: String?, icon: Pair<ImageVector, Hue>?, main: Pair<String, () -> Unit>?, checks: List<Pair<String, () -> Unit>>, end: @Composable () -> Unit) {
    val soft = MaterialTheme.colorScheme.onSurfaceVariant; val small = MaterialTheme.typography.bodyMedium
    val big = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, top = 6.dp, bottom = if (checks.isEmpty()) 6.dp else 0.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            icon?.let { (i, h) -> Icon(i, null, Modifier.size(24.dp), tint = h.ink()) }
            @Composable fun words(m: Modifier) = Column(m) {
                top?.let { Text(it, style = small, color = soft) }
                Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                sub?.let { Text(it, style = small, color = soft) }
                warn?.let { Text(it, style = small, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium) }
            }
            @Composable fun button() = main?.let { (t, run) -> FilledTonalButton(run, Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 14.dp)) { Text(t) } }
            // Chữ rất lớn thì nút xuống dưới, để giá trị luôn hiện đủ. Còn lại mọi dòng thẳng hàng như nhau.
            if (big) Column(Modifier.weight(1f)) { words(Modifier); button() } else { words(Modifier.weight(1f)); button() }
            end()
        }
        if (checks.isNotEmpty()) FlowRow(Modifier.padding(start = if (icon == null) 2.dp else 36.dp, end = 8.dp, bottom = 4.dp)) { checks.forEach { (t, run) -> TextButton(run, Modifier.heightIn(min = 48.dp)) { Text(t) } } }
    }
}

/**
 * Bước kiểm trước khi dùng: xem nguồn, sửa nếu máy đọc sai, rồi xác nhận. verb khác null thì xác nhận xong làm luôn thao tác vừa bấm.
 * Giá trị sửa ở đây không đổi ảnh hay chữ gốc.
 */
@Composable
internal fun CheckDialog(app: App, label: String, kind: FactKind?, value: String, raw: String?, doubt: String?, spot: Spot, verb: String?, close: () -> Unit, ok: (String) -> Unit) {
    var t by rememberSaveable(label, value) { mutableStateOf(value) }
    var look by remember { mutableStateOf(false) }
    val v = if (kind == null) t.trim().ifEmpty { null } else Facts.clean(kind, t)
    if (look && spot.file != null) SourceView(app, spot.file, spot.page) { look = false }
    AlertDialog(onDismissRequest = close, title = { Text(if (verb == null) label else "Kiểm lại ${label.replaceFirstChar { it.lowercase() }}") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when {
                spot.at == Trace.GONE -> "Tệp nguồn không còn trong ghi nhớ. Chỉ xác nhận nếu bạn chắc giá trị này đúng."
                spot.at == Trace.CHANGED -> "Trong nguồn không còn “${raw.orEmpty()}”. Chỉ xác nhận nếu bạn chắc giá trị này vẫn đúng."
                doubt == "Thiếu năm" -> "Trong nguồn chỉ ghi “$raw”, thiếu năm. Hãy nhập đủ ngày/tháng/năm."
                doubt != null -> "Trong nguồn ghi “$raw”. Hãy kiểm lại năm trước khi dùng."
                raw.isNullOrBlank() -> "Sửa nếu chưa đúng."
                else -> "Trong nguồn ghi: $raw" + if (verb != null) ". Máy có thể đọc sai, hãy so lại trước khi dùng." else ""
            }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), isError = v == null, singleLine = kind != FactKind.ADDRESS,
                keyboardOptions = KeyboardOptions(keyboardType = when (kind) { FactKind.PHONE -> KeyboardType.Phone; FactKind.EMAIL -> KeyboardType.Email; FactKind.URL -> KeyboardType.Uri; else -> KeyboardType.Text }),
                supportingText = { if (v == null) Text(when (kind) { FactKind.DATE -> "Ví dụ: 25/12/2027"; FactKind.PHONE -> "Chỉ gồm chữ số"; FactKind.URL -> "Link phải bắt đầu bằng http:// hoặc https://"; else -> "Chưa đúng dạng" }) })
            if (spot.file != null) TextButton({ look = true }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("Xem nguồn") }
            Text("Ảnh và chữ gốc vẫn giữ nguyên.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({ ok(v!!) }, enabled = v != null) { Text(if (verb == null) "Xác nhận" else "Xác nhận và $verb") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}

/** Ẩn hẳn khi không có ghi nhớ nào thật sự liên quan. */
@Composable
fun RelatedPanel(app: App, f: Full, pieces: List<Piece>, open: (String) -> Unit) {
    val list by produceState(emptyList<Kin>(), f.note.title, f.note.body, f.note.collectionId, f.tags, pieces.size) { value = runCatching { app.repo.related(f.note.id) }.getOrDefault(emptyList()) }
    if (list.isEmpty()) return
    Column {
        Head("Có thể liên quan")
        Panel { list.forEachIndexed { i, k -> if (i > 0) HorizontalDivider(Modifier.padding(start = 78.dp), color = MaterialTheme.colorScheme.outlineVariant); Row2(app, k.full, k.why, Modifier.clickable { open(k.full.note.id) }) } }
    }
}

/** Nút chọn nhóm nằm ngay trên màn soạn: một chạm mở danh sách, một chạm chọn. */
@Composable
fun GroupChip(app: App, collections: List<vn.tomtom.nhonhanh.data.Collection>, now: String?, enabled: Boolean, pick: (String?) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val name = collections.firstOrNull { it.id == now }?.name
    if (adding) NameDialog("Thêm nhóm", "", { adding = false }) { n -> adding = false; scope.launch { pick(app.repo.addGroup(n)) } }
    Box {
        FilterChip(name != null, { menu = true }, { Text(if (name == null) "Nhóm ▾" else "Nhóm: $name ▾", maxLines = 1, overflow = TextOverflow.Ellipsis) }, enabled = enabled,
            leadingIcon = { val (i, h) = name?.let { faceOf(it) } ?: (Ic.inbox to Hue.INDIGO); Icon(i, null, Modifier.size(18.dp), tint = if (enabled) h.ink() else LocalContentColor.current) })
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Hộp đến") }, { menu = false; pick(null) }, leadingIcon = { Icon(Ic.inbox, null, tint = Hue.INDIGO.ink()) })
            collections.filter { !it.hidden || it.id == now }.forEach { c -> DropdownMenuItem({ Text(c.name) }, { menu = false; pick(c.id) }, leadingIcon = { val (i, h) = faceOf(c.name); Icon(i, null, tint = h.ink()) }) }
            DropdownMenuItem({ Text("Thêm nhóm mới") }, { menu = false; adding = true }, leadingIcon = { Icon(Ic.plus, null) })
        }
    }
}
