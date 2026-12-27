package vn.tomtom.nhonhanh.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*

/** Bìa: tệp đã chọn nếu còn thuộc hồ sơ, không có thì ảnh đầu tiên trong hồ sơ, không có nữa thì hình thư mục. */
@Composable
private fun Cover(app: App, f: Folder, size: Dp) {
    val a by produceState<Attachment?>(null, f.face) { value = f.face?.let { app.repo.dao.file(it) } }
    Thumb(app, a, Ic.folder, Modifier.size(size), faceOf(f.d.name).second)
}

@Composable
fun FolderRow(app: App, f: Folder, open: () -> Unit) = Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(16.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Cover(app, f, 56.dp)
    Column(Modifier.weight(1f)) {
        Text(f.d.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("${f.n} ghi nhớ, cập nhật ${day(f.last).replaceFirstChar { it.lowercase() }}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (f.d.about.isNotBlank()) Text(f.d.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (f.d.pinned) Icon(Ic.pin, "Đã ghim", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
    Chevron()
}

/** Danh sách hồ sơ, nằm trong Thư viện. */
@Composable
fun DossierList(app: App, go: (String) -> Unit) {
    val list by remember { app.repo.dao.folders() }.collectAsState(null)
    var adding by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    if (adding) DossierDialog("Tạo hồ sơ", "", "", { adding = false }) { n, a -> adding = false; scope.launch { go("dos:" + app.repo.addDossier(n, a)) } }
    val l = list ?: return
    LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (l.isEmpty()) item { Empty("Chưa có hồ sơ", "Gom ghi nhớ về cùng một việc vào một chỗ, ví dụ xe, chuyến đi hay một thiết bị. Một ghi nhớ nằm được trong nhiều hồ sơ.", Ic.folder, Hue.INDIGO) { Button({ adding = true }) { Text("Tạo hồ sơ") } } }
        else item { FilledTonalButton({ adding = true }, Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(12.dp)) { Icon(Ic.plus, null); Spacer(Modifier.width(8.dp)); Text("Tạo hồ sơ") } }
        items(l, { it.d.id }) { f -> Panel { FolderRow(app, f) { go("dos:${f.d.id}") } } }
    }
}

@Composable
private fun DossierDialog(title: String, name: String, about: String, close: () -> Unit, ok: (String, String) -> Unit) {
    var n by rememberSaveable { mutableStateOf(name) }; var a by rememberSaveable { mutableStateOf(about) }
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(n, { n = it.take(120) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Tên hồ sơ") })
            OutlinedTextField(a, { a = it.take(500) }, Modifier.fillMaxWidth(), maxLines = 4, label = { Text("Mô tả (có thể để trống)") })
        }
    }, confirmButton = { TextButton({ ok(n, a) }, enabled = n.isNotBlank()) { Text("Lưu") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}

@Composable
fun DossierScreen(app: App, id: String, go: (String) -> Unit, back: () -> Unit, say: (Say) -> Unit, create: () -> Unit) {
    val dao = app.repo.dao
    val folder by remember(id) { dao.watchFolder(id) }.collectAsState(null)
    val notes by remember(id) { dao.watchInDossier(id) }.collectAsState(null)
    var q by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(Kind.ALL) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var cover by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var gone by remember { mutableStateOf(false) }
    LaunchedEffect(folder == null) { if (folder == null) { delay(1500); gone = true } }
    val f = folder ?: return Column(Modifier.fillMaxSize().safeDrawingPadding()) { IconBtn(Ic.back, "Quay lại") { back() }; if (gone) Empty("Không còn hồ sơ này", "Hồ sơ đã bị xóa. Các ghi nhớ của nó vẫn nằm trong Thư viện.", Ic.folder) }

    if (editing) DossierDialog("Sửa hồ sơ", f.d.name, f.d.about, { editing = false }) { n, a -> editing = false; app.scope.launch { app.repo.editDossier(id) { it.copy(name = n.trim(), about = a.trim()) } } }
    if (cover) CoverDialog(app, notes.orEmpty(), f.d.cover?.takeIf { it == f.face }, { cover = false }) { a -> cover = false; app.scope.launch { app.repo.editDossier(id) { it.copy(cover = a) } } }
    if (removing) Confirm("Xóa hồ sơ “${f.d.name}”?", "Chỉ xóa hồ sơ. ${f.n} ghi nhớ và mọi tệp bên trong vẫn giữ nguyên trong Thư viện.", "Xóa hồ sơ", { removing = false }) {
        removing = false; app.scope.launch { val undo = app.repo.removeDossier(id); say(Say("Đã xóa hồ sơ, ghi nhớ vẫn còn", "Hoàn tác" to { app.scope.launch { undo() } })) }; back()
    }
    if (picking) { PickNotes(app, id, notes.orEmpty().map { it.note.id }.toSet()) { picking = false }; return }

    val narrow = T.terms(q).isNotEmpty() || kind != Kind.ALL
    val ask = Triple(q, kind, notes)
    val found by produceState<Pair<Any, Found>?>(null, q, kind, notes) { if (narrow) { if (value != null) delay(120); value = ask to app.repo.search(q, Filter(kind = kind, dossier = id), 200) } else value = null }
    Column(Modifier.safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.back, "Quay lại") { back() }
            Spacer(Modifier.weight(1f))
            IconBtn(if (f.d.pinned) Ic.pin else Ic.pinOff, if (f.d.pinned) "Bỏ ghim hồ sơ" else "Ghim hồ sơ", if (f.d.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) { app.scope.launch { app.repo.pinDossier(id, !f.d.pinned) } }
            Box {
                IconBtn(Ic.more, "Tùy chọn hồ sơ") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Sửa tên và mô tả") }, { menu = false; editing = true })
                    DropdownMenuItem({ Text("Chọn ảnh bìa") }, { menu = false; cover = true })
                    DropdownMenuItem({ Text("Xóa hồ sơ") }, { menu = false; removing = true })
                }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.padding(bottom = 4.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    Cover(app, f, 72.dp)
                    Column(Modifier.weight(1f)) {
                        Text(f.d.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Text("${f.n} ghi nhớ, cập nhật ${day(f.last).replaceFirstChar { it.lowercase() }}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (f.d.about.isNotBlank()) Text(f.d.about, Modifier.padding(bottom = 8.dp))
            }
            val all = notes
            if (all != null && all.isEmpty()) item { Empty("Hồ sơ chưa có gì", "Thêm ghi nhớ đã có hoặc tạo ghi nhớ mới ngay tại đây.", Ic.folder) }
            else {
                item {
                    OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp), colors = findColors(), placeholder = { Text("Tìm trong hồ sơ", maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(Ic.find, null) },
                        trailingIcon = { if (q.isNotEmpty()) IconBtn(Ic.close, "Xóa từ khóa") { q = "" } })
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { listOf(Kind.ALL, Kind.IMAGE, Kind.DOC, Kind.AUDIO, Kind.TEXT, Kind.LINK).forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k.label) }) } }
                }
                val r = found
                if (narrow && r != null && r.first == ask) {
                    if (r.second.hits.isEmpty()) item { Empty("Không có kết quả", "Thử từ khác hoặc bỏ lọc loại nội dung.", Ic.find) }
                    if (r.second.near.isNotEmpty()) item { Notice("Không có ghi nhớ nào trong hồ sơ này khớp đúng. Đây là kết quả gần đúng, theo từ: ${r.second.near.take(4).joinToString(", ")}.") }
                }
                if (narrow && r != null && r.first == ask && r.second.parts > 0) item { Text(partsText(r.second), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val part = if (narrow) r?.second?.hits?.filter { it.part }?.map { it.full.note.id }?.toSet().orEmpty() else emptySet()
                val show = if (!narrow) all.orEmpty() else r?.takeIf { it.first == ask }?.second?.hits?.map { it.full }.orEmpty()
                items(show, { it.note.id }) { n ->
                    Panel(Modifier.clickable { go("note:${n.note.id}") }) { Row2(app, n, if (n.note.id in part) PART else "${kindOf(n)}, ${day(n.note.createdAt)}") {
                        IconBtn(Ic.close, "Bỏ ${nameOf(app, n)} khỏi hồ sơ", MaterialTheme.colorScheme.onSurfaceVariant) { app.scope.launch { app.repo.unlink(id, listOf(n.note.id)) }; say(Say("Đã bỏ khỏi hồ sơ. Ghi nhớ vẫn còn trong Thư viện.", "Hoàn tác" to { app.scope.launch { app.repo.link(id, listOf(n.note.id)) } })) }
                    } }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                val m = Modifier.weight(1f).fillMaxHeight().heightIn(min = 52.dp)
                FilledTonalButton({ picking = true }, m, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(8.dp)) { Text("Thêm có sẵn", textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                Button(create, m, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(8.dp)) { Text("Ghi nhớ mới", textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            }
        }
    }
}

/** Chọn nhiều ghi nhớ có sẵn để đưa vào hồ sơ. Cái đã có trong hồ sơ thì không liệt kê lại. */
@Composable
private fun PickNotes(app: App, id: String, have: Set<String>, close: () -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var sel by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.listSaver<Set<String>, String>({ it.toList() }, { it.toSet() })) { mutableStateOf(setOf<String>()) }
    val recent by remember { app.repo.dao.newest(200) }.collectAsState(null)
    val found by produceState<Pair<String, List<Hit>>?>(null, q) { if (T.terms(q).isEmpty()) value = null else { delay(120); value = q to app.repo.search(q, limit = 200).hits } }
    androidx.activity.compose.BackHandler { close() }
    Column(Modifier.safeDrawingPadding()) {
        Row(Modifier.padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.close, "Đóng") { close() }; Text(if (sel.isEmpty()) "Thêm ghi nhớ có sẵn" else "Đã chọn ${sel.size}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, shape = RoundedCornerShape(16.dp), colors = findColors(), placeholder = { Text("Tìm ghi nhớ để thêm", maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(Ic.find, null) })
        val l = (if (T.terms(q).isEmpty()) recent else found?.takeIf { it.first == q }?.second?.map { it.full })?.filter { it.note.id !in have }; val part = found?.takeIf { it.first == q }?.second?.filter { it.part }?.map { it.full.note.id }?.toSet().orEmpty()
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (l != null && l.isEmpty()) item { Empty("Không có gì để thêm", "Thử từ khác. Ghi nhớ đã nằm trong hồ sơ không hiện lại ở đây.", Ic.find) }
            items(l.orEmpty(), { it.note.id }) { n -> val on = n.note.id in sel
                Panel(Modifier.clickable(role = androidx.compose.ui.semantics.Role.Checkbox) { sel = if (on) sel - n.note.id else sel + n.note.id }) { Row2(app, n, if (n.note.id in part) PART else "${kindOf(n)}, ${day(n.note.createdAt)}") { Checkbox(on, null) } } }
        }
        Button({ val x = sel.toList(); app.scope.launch { app.repo.link(id, x) }; close() }, Modifier.fillMaxWidth().padding(16.dp, 12.dp).heightIn(min = 52.dp), enabled = sel.isNotEmpty(), shape = RoundedCornerShape(12.dp)) { Text(if (sel.isEmpty()) "Chọn ghi nhớ để thêm" else "Thêm ${sel.size} ghi nhớ") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CoverDialog(app: App, notes: List<Full>, now: String?, close: () -> Unit, ok: (String?) -> Unit) {
    val l = notes.flatMap { it.files }.filter { it.isImage || it.isPdf }.take(60)
    AlertDialog(onDismissRequest = close, title = { Text("Chọn ảnh bìa") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            if (l.isEmpty()) Text("Hồ sơ chưa có ảnh hay PDF nào. Thêm ghi nhớ có ảnh trước.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                l.forEach { a -> Box(Modifier.clickable(onClickLabel = "Dùng làm bìa") { ok(a.id) }.then(if (a.id == now) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier).padding(3.dp)) { Thumb(app, a, iconOf(a), Modifier.size(76.dp)); Icon(Ic.image, a.name, Modifier.size(1.dp)) } }
            }
        }
    }, confirmButton = { if (now != null) TextButton({ ok(null) }) { Text("Bỏ bìa đã chọn") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}

/** Đưa một hoặc nhiều ghi nhớ vào hồ sơ. Một ghi nhớ: bỏ chọn là gỡ ra. Nhiều ghi nhớ: chỉ thêm. */
@Composable
fun FileIntoDialog(app: App, ids: List<String>, close: () -> Unit, done: (String, List<String>) -> Unit = { _, _ -> }) {
    val all by remember { app.repo.dao.folders() }.collectAsState(null)
    val one = ids.singleOrNull()
    val inside by remember(one) { app.repo.dao.watchDossiersOf(one ?: "") }.collectAsState(emptyList())
    var adding by remember { mutableStateOf(false) }
    fun add(d: String) { app.scope.launch { val x = app.repo.link(d, ids); done(d, x) } }
    if (adding) { DossierDialog("Tạo hồ sơ", "", "", { adding = false }) { n, a -> adding = false; app.scope.launch { val d = app.repo.addDossier(n, a); done(d, app.repo.link(d, ids)) }; if (one == null) close() }; return }
    AlertDialog(onDismissRequest = close, title = { Text("Thêm vào hồ sơ") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            all.orEmpty().forEach { f -> if (one != null) { val on = f.d.id in inside; CheckLine(on, f.d.name) { if (on) app.scope.launch { app.repo.unlink(f.d.id, ids) } else add(f.d.id) } } else TextButton({ add(f.d.id); close() }) { Text(f.d.name) } }
            if (all?.isEmpty() == true) Text("Chưa có hồ sơ nào. Hồ sơ gom ghi nhớ về cùng một việc, không chép thêm tệp.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ adding = true }) { Icon(Ic.plus, null); Spacer(Modifier.width(8.dp)); Text("Tạo hồ sơ mới") }
        }
    }, confirmButton = { TextButton(close) { Text("Xong") } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DossiersOf(app: App, id: String, go: (String) -> Unit) {
    val ids by remember(id) { app.repo.dao.watchDossiersOf(id) }.collectAsState(emptyList())
    val all by remember { app.repo.dao.folders() }.collectAsState(emptyList())
    var open by remember { mutableStateOf(false) }
    if (open) FileIntoDialog(app, listOf(id), { open = false })
    Column {
        Head("Hồ sơ")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            all.filter { it.d.id in ids }.forEach { f -> AssistChip({ go("dos:${f.d.id}") }, { Text(f.d.name) }, leadingIcon = { Icon(Ic.folder, null, Modifier.size(18.dp), tint = faceOf(f.d.name).second.ink()) }) }
            AssistChip({ open = true }, { Text(if (ids.isEmpty()) "Thêm vào hồ sơ" else "Đổi hồ sơ") }, leadingIcon = { Icon(Ic.plus, null, Modifier.size(18.dp)) })
        }
    }
}
