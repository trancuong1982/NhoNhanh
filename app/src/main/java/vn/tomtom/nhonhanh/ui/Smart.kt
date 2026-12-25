package vn.tomtom.nhonhanh.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.data.*
import java.time.LocalDate
import java.time.ZoneId

fun copyText(c: Context, s: String) { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Nhớ Nhanh", s)); toast(c, "Đã sao chép") }

private fun face(k: FactKind): Pair<ImageVector, Hue> = when (k) {
    FactKind.PHONE -> Ic.call to Hue.GREEN; FactKind.EMAIL -> Ic.mail to Hue.BLUE; FactKind.URL -> Ic.link to Hue.PURPLE; FactKind.ADDRESS -> Ic.map to Hue.RED; FactKind.DATE -> Ic.event to Hue.AMBER
    FactKind.MONEY -> Ic.money to Hue.TEAL; FactKind.ACCOUNT -> Ic.money to Hue.BLUE; else -> Ic.code to Hue.INDIGO
}

/** Một dòng: gợi ý của máy (row null) hoặc thông tin người dùng đã xác nhận. */
private class Item(val f: Fact, val row: Known?) { val sure get() = row != null; val doubt get() = if (sure) null else f.doubt }

/** Gọi, soạn thư, mở bản đồ, mở link: chỉ mở app tương ứng với giá trị điền sẵn. Người dùng tự bấm gọi hoặc gửi ở app đó. */
private fun launch(c: Context, k: FactKind, v: String) {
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
fun FactsPanel(app: App, full: Full, pieces: List<Piece>, locked: Boolean, view: (String, Int) -> Unit, remind: (Long) -> Unit) {
    val id = full.note.id
    val known by remember(id) { app.repo.dao.watchFacts(id) }.collectAsState(null)
    val own = full.note.title + "\n" + full.note.body
    val seen by produceState<List<Fact>?>(null, own, pieces) {
        value = withContext(Dispatchers.Default) { Facts.of(listOf(Part(own)) + pieces.filter { it.text.isNotBlank() }.sortedBy { p -> full.files.indexOfFirst { it.id == p.attachmentId } * 100_000L + p.page }.map { Part(it.text.take(20_000), it.attachmentId, it.page) }) }
    }
    val rows = known ?: return
    val done = rows.map { it.key }.toSet()
    val sure = rows.filter { it.state == Known.OK }.mapNotNull { k -> FactKind.of(k.kind)?.let { Item(Fact(it, k.value, k.raw, k.label, null, k.attachmentId, k.page), k) } }
    // Link đã có nút mở riêng thì không nhắc lại. Giá trị đã xác nhận thì không gợi ý thêm lần nữa.
    val guess = seen.orEmpty().filter { g -> g.key !in done && !(g.kind == FactKind.URL && g.value == full.note.url) && sure.none { it.f.kind == g.kind && it.f.value == g.value } }.map { Item(it, null) }
    val all = sure + guess
    if (all.isEmpty()) return
    var open by rememberSaveable(id) { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Item?>(null) }
    editing?.let { x -> FactDialog(x.f, x.doubt, { editing = null }) { v -> editing = null; app.scope.launch { app.repo.confirm(id, x.f, v) } } }
    Column {
        Head("Thông tin nhận ra")
        Panel(Modifier.fillMaxWidth()) {
            all.take(if (open) all.size else 3).forEachIndexed { i, x ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                FactRow(app, full, x, locked, view, remind) { editing = x }
            }
            if (all.size > 3) TextButton({ open = !open }, Modifier.padding(horizontal = 6.dp)) { Text(if (open) "Thu gọn" else "Xem thêm ${all.size - 3}") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FactRow(app: App, full: Full, x: Item, locked: Boolean, view: (String, Int) -> Unit, remind: (Long) -> Unit, edit: () -> Unit) {
    val ctx = LocalContext.current
    val f = x.f; val id = full.note.id
    var menu by remember { mutableStateOf(false) }
    val (icon, hue) = face(f.kind)
    val at = full.files.indexOfFirst { it.id == f.file }
    val src = full.files.getOrNull(at)
    val from = when { src == null -> if (f.file == null && !x.sure) "trong ghi chú" else null; src.isPdf -> "PDF trang ${f.page + 1}"; src.isAudio -> "tóm tắt ghi âm"; full.files.count { it.isImage } > 1 -> "ảnh ${full.files.filter { it.isImage }.indexOf(src) + 1}"; else -> "trong ảnh" }
    val day = if (f.kind == FactKind.DATE && x.doubt == null) Facts.day(f.value) else null
    val (label, act) = when {
        x.doubt != null && !locked -> "Kiểm lại" to edit
        f.kind == FactKind.PHONE -> "Gọi" to { launch(ctx, f.kind, f.value) }
        f.kind == FactKind.EMAIL -> "Soạn thư" to { launch(ctx, f.kind, f.value) }
        f.kind == FactKind.URL -> "Mở link" to { launch(ctx, f.kind, f.value) }
        f.kind == FactKind.ADDRESS -> "Bản đồ" to { launch(ctx, f.kind, f.value) }
        day != null && day.isAfter(LocalDate.now()) && !locked -> "Tạo nhắc" to { remind(day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()) }
        else -> "Sao chép" to { copyText(ctx, f.value) }
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 14.dp, top = 6.dp, bottom = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(24.dp), tint = hue.ink())
        // Chữ lớn thì nút tự xuống dòng dưới, giá trị luôn hiện đủ.
        FlowRow(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Arrangement.Center) {
            Column(Modifier.weight(1f).widthIn(min = 150.dp).align(Alignment.CenterVertically)) {
                Text(f.value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(listOfNotNull(if (x.sure) "Đã xác nhận" else "Gợi ý", f.label.replaceFirstChar { it.lowercase() }, x.doubt?.lowercase(), from).joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(act, Modifier.align(Alignment.CenterVertically).heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 14.dp)) { Text(label) }
        }
        Box {
            IconBtn(Ic.more, "Tùy chọn cho ${f.value}", MaterialTheme.colorScheme.onSurfaceVariant) { menu = true }
            DropdownMenu(menu, { menu = false }) {
                if (label != "Sao chép") DropdownMenuItem({ Text("Sao chép") }, { menu = false; copyText(ctx, f.value) })
                if (src != null && !src.isAudio) DropdownMenuItem({ Text("Xem nguồn") }, { menu = false; view(src.id, f.page) })
                if (!locked) {
                    if (!x.sure && x.doubt == null) DropdownMenuItem({ Text("Đúng rồi, xác nhận") }, { menu = false; app.scope.launch { app.repo.confirm(id, f) } })
                    DropdownMenuItem({ Text("Sửa cho đúng") }, { menu = false; edit() })
                    if (x.sure) DropdownMenuItem({ Text("Bỏ xác nhận") }, { menu = false; app.scope.launch { app.repo.unconfirm(x.row!!) } })
                    else DropdownMenuItem({ Text("Ẩn gợi ý này") }, { menu = false; app.scope.launch { app.repo.confirm(id, f, state = Known.HIDDEN) } })
                }
            }
        }
    }
}

@Composable
private fun FactDialog(f: Fact, doubt: String?, close: () -> Unit, ok: (String) -> Unit) {
    var t by rememberSaveable(f.key) { mutableStateOf(f.value) }
    val v = Facts.clean(f.kind, t)
    AlertDialog(onDismissRequest = close, title = { Text(f.label) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(when (doubt) { null -> "Trong nguồn ghi: ${f.raw}"; "Thiếu năm" -> "Trong nguồn chỉ ghi “${f.raw}”, thiếu năm. Hãy nhập đủ ngày/tháng/năm."; else -> "Trong nguồn ghi “${f.raw}”. Hãy kiểm lại năm trước khi dùng." }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), isError = v == null, singleLine = f.kind != FactKind.ADDRESS,
                keyboardOptions = KeyboardOptions(keyboardType = when (f.kind) { FactKind.PHONE -> KeyboardType.Phone; FactKind.EMAIL -> KeyboardType.Email; FactKind.URL -> KeyboardType.Uri; else -> KeyboardType.Text }),
                supportingText = { if (v == null) Text(when (f.kind) { FactKind.DATE -> "Ví dụ: 25/12/2027"; FactKind.PHONE -> "Chỉ gồm chữ số"; FactKind.URL -> "Link phải bắt đầu bằng http:// hoặc https://"; else -> "Chưa đúng dạng" }) })
            Text("Ảnh và chữ gốc vẫn giữ nguyên.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { TextButton({ ok(v!!) }, enabled = v != null) { Text("Xác nhận") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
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
        FilterChip(name != null, { menu = true }, { Text("Nhóm: ${name ?: "Hộp đến"} ▾", maxLines = 1, overflow = TextOverflow.Ellipsis) }, enabled = enabled,
            leadingIcon = { val (i, h) = name?.let { faceOf(it) } ?: (Ic.inbox to Hue.INDIGO); Icon(i, null, Modifier.size(18.dp), tint = if (enabled) h.ink() else LocalContentColor.current) })
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Hộp đến") }, { menu = false; pick(null) }, leadingIcon = { Icon(Ic.inbox, null, tint = Hue.INDIGO.ink()) })
            collections.filter { !it.hidden || it.id == now }.forEach { c -> DropdownMenuItem({ Text(c.name) }, { menu = false; pick(c.id) }, leadingIcon = { val (i, h) = faceOf(c.name); Icon(i, null, tint = h.ink()) }) }
            DropdownMenuItem({ Text("Thêm nhóm mới") }, { menu = false; adding = true }, leadingIcon = { Icon(Ic.plus, null) })
        }
    }
}
