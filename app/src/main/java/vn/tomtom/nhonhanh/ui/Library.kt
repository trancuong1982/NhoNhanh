package vn.tomtom.nhonhanh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*
import vn.tomtom.nhonhanh.data.Collection

private val TYPES = listOf(Kind.ALL, Kind.IMAGE, Kind.DOC, Kind.AUDIO, Kind.TEXT, Kind.CHECK, Kind.LINK)
fun faceOfKind(k: Kind) = when (k) { Kind.IMAGE, Kind.SHOT -> Ic.image to Hue.BLUE; Kind.DOC -> Ic.doc to Hue.TEAL; Kind.AUDIO -> Ic.audio to Hue.RED; Kind.TEXT -> Ic.note to Hue.ORANGE; Kind.CHECK -> Ic.check to Hue.GREEN; Kind.LINK -> Ic.link to Hue.PURPLE; else -> Ic.lib to Hue.INDIGO }
fun fits(f: Full, k: Kind) = when (k) {
    Kind.ALL -> true
    Kind.IMAGE -> f.files.any { it.isImage }
    Kind.SHOT -> f.files.any { it.isScreenshot }
    Kind.DOC -> f.files.any { !it.isImage && !it.isAudio }
    Kind.AUDIO -> f.files.any { it.isAudio }
    Kind.TEXT -> f.files.isEmpty() && f.note.url == null
    Kind.CHECK -> Checks.has(f.note.body)
    Kind.LINK -> f.note.url != null
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun Library(app: App, start: String?, go: (String) -> Unit, say: (Say) -> Unit) {
    val repo = app.repo
    val scope = rememberCoroutineScope()
    var place by rememberSaveable { mutableStateOf("active") }
    var folders by rememberSaveable { mutableStateOf(start == "dos") }
    var group by rememberSaveable { mutableStateOf(start?.takeIf { it != "dos" } ?: "*") }
    var filing by remember { mutableStateOf(false) }
    var type by rememberSaveable { mutableStateOf(Kind.ALL) }
    var oldest by rememberSaveable { mutableStateOf(false) }
    var changed by remember { mutableIntStateOf(0) }
    val grid = remember(type, changed) { app.prefs.grid(type.name) }
    var menu by remember { mutableStateOf(false) }
    var types by remember { mutableStateOf(false) }
    var sel by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.listSaver<Set<String>, String>({ it.toList() }, { it.toSet() })) { mutableStateOf(setOf<String>()) }
    var moving by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var purge by remember { mutableStateOf<List<String>?>(null) }
    var copying by remember { mutableStateOf<String?>(null) }
    val collections by remember { repo.dao.collections() }.collectAsState(emptyList())
    val names = remember(collections) { collections.associate { it.id to it.name } }
    val src by remember(place) { when (place) { "archived" -> repo.dao.archived(); "trash" -> repo.dao.trash(); else -> repo.dao.active() } }.collectAsState(null)
    val list = remember(src, group, type, oldest) { src.orEmpty().filter { fits(it, type) && (group == "*" || (group == "pin" && it.note.pinned) || (group == "fav" && it.note.favorite) || (group == "in" && it.note.collectionId == null) || it.note.collectionId == group ||
        (group.startsWith("#") && it.tags.any { t -> t.norm == group.drop(1) })) }.let { if (oldest) it.reversed() else it } }
    // Ghi nhớ đã rời khỏi danh sách (vừa chuyển nhóm, vừa xóa) thì không còn tính là đang chọn.
    LaunchedEffect(list) { if (src != null) sel = sel intersect list.map { it.note.id }.toSet() }
    BackHandler(sel.isNotEmpty()) { sel = emptySet() }

    fun undo(text: String, back: suspend () -> Unit) = say(Say(text, "Hoàn tác" to { app.scope.launch { back() } }))
    fun act(f: suspend (List<String>) -> Unit) { val ids = sel.toList(); sel = emptySet(); app.scope.launch { f(ids) } }
    fun n(ids: List<String>) = "${ids.size} ghi nhớ"

    if (moving) MoveDialog(collections, { moving = false }) { to -> moving = false
        val old = list.filter { it.note.id in sel }.associate { it.note.id to it.note.collectionId }
        act { ids -> repo.move(ids, to); undo("Đã chuyển ${n(ids)} sang ${names[to] ?: "Hộp đến"}") { repo.moveBack(old) } } }
    if (tagging) TagDialog(app, { tagging = false }) { t -> tagging = false; act { ids -> val a = repo.addTags(ids, t); undo("Đã thêm tag cho ${n(a.map { it.noteId }.distinct())}") { repo.removeTags(a) } } }
    purge?.let { ids -> Confirm("Xóa vĩnh viễn ${ids.size} ghi nhớ?", "Tệp chỉ có trong các ghi nhớ này cũng bị xóa. Không khôi phục được.", "Xóa vĩnh viễn", { purge = null }) {
        purge = null; sel = emptySet(); app.scope.launch { ids.forEach { repo.purge(it) } }
    } }

    if (filing) FileIntoDialog(app, sel.toList(), { filing = false }) { d, x -> sel = emptySet(); app.scope.launch { val name = repo.dao.dossier(d)?.name; if (x.isEmpty()) say(Say("Đã có sẵn trong hồ sơ $name")) else undo("Đã thêm ${n(x)} vào hồ sơ $name") { repo.unlink(d, x) } } }

    copying?.let { i -> CopyDialog(app, i, { copying = null }) { c -> sel = emptySet(); undo("Đã tạo bản sao") { repo.purge(c) } } }

    Column {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (sel.isEmpty()) {
                Text(when (place) { "archived" -> "Lưu trữ"; "trash" -> "Thùng rác"; else -> "Thư viện" }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                if (!folders) IconBtn(if (grid) Ic.list else Ic.lib, if (grid) "Xem dạng danh sách" else "Xem dạng lưới") { app.prefs.setGrid(type.name, !grid); changed++ }
                Box {
                    IconBtn(Ic.more, "Tùy chọn") { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        if (list.isNotEmpty() && !folders) DropdownMenuItem({ Text("Chọn tất cả") }, { sel = list.map { it.note.id }.toSet(); menu = false })
                        DropdownMenuItem({ Text(if (oldest) "Mới nhất trước" else "Cũ nhất trước") }, { oldest = !oldest; menu = false })
                        listOf("active" to "Thư viện", "archived" to "Lưu trữ", "trash" to "Thùng rác").filter { it.first != place }.forEach { (k, l) ->
                            DropdownMenuItem({ Text("Mở $l") }, { folders = false; place = k; group = "*"; type = Kind.ALL; menu = false })
                        }
                    }
                }
            } else {
                IconBtn(Ic.close, "Bỏ chọn") { sel = emptySet() }
                Text("Đã chọn ${sel.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (sel.size < list.size) TextButton({ sel = list.map { it.note.id }.toSet() }) { Text("Chọn tất cả") }
            }
        }
        if (place == "active" && sel.isEmpty()) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp, 4.dp)) {
            listOf(false to "Ghi nhớ", true to "Hồ sơ").forEachIndexed { i, (k, l) -> SegmentedButton(folders == k, { folders = k }, SegmentedButtonDefaults.itemShape(i, 2), Modifier.heightIn(min = 48.dp)) { Text(l) } }
        }
        if (folders && place == "active") { DossierList(app, go); return@Column }
        if (sel.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            if (place == "trash") {
                FilledTonalButton({ act { ids -> ids.forEach { repo.restore(it) }; say(Say("Đã khôi phục ${n(ids)}")) } }) { Text("Khôi phục") }
                FilledTonalButton({ purge = sel.toList() }) { Text("Xóa vĩnh viễn") }
            } else {
                FilledTonalButton({ moving = true }) { Text("Đổi nhóm") }
                FilledTonalButton({ tagging = true }) { Text("Thêm tag") }
                FilledTonalButton({ filing = true }) { Text("Thêm vào hồ sơ") }
                if (place == "active") {
                    val off = list.filter { it.note.id in sel }.all { it.note.pinned }
                    FilledTonalButton({ act { ids -> val x = list.filter { it.note.id in ids && it.note.pinned == off }.map { it.note.id }; repo.pin(x, !off); undo(if (off) "Đã bỏ ghim ${n(x)}" else "Đã ghim ${n(x)}") { repo.pin(x, off) } } }) { Text(if (off) "Bỏ ghim" else "Ghim") }
                }
                if (sel.size == 1) FilledTonalButton({ copying = sel.first() }) { Text("Tạo bản sao") }
                val arc = place != "archived"
                FilledTonalButton({ act { ids -> repo.archive(ids, arc); undo(if (arc) "Đã lưu trữ ${n(ids)}" else "Đã bỏ lưu trữ ${n(ids)}") { repo.archive(ids, !arc) } } }) { Text(if (arc) "Lưu trữ" else "Bỏ lưu trữ") }
                FilledTonalButton({ act { ids -> repo.trash(ids); undo("Đã chuyển ${n(ids)} vào thùng rác") { ids.forEach { repo.restore(it) } } } }) { Text("Chuyển vào thùng rác") }
            }
        } else if (place == "active") Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            Box {
                FilterChip(type != Kind.ALL, { types = true }, { Text(if (type == Kind.ALL) "Mọi loại ▾" else type.label + " ▾") })
                DropdownMenu(types, { types = false }) { TYPES.forEach { k -> DropdownMenuItem({ Text(if (k == Kind.ALL) "Mọi loại" else k.label) }, { type = k; types = false }, leadingIcon = { val (i, h) = faceOfKind(k); Icon(i, null, tint = h.ink()) }) } }
            }
            (listOfNotNull("*" to "Tất cả", if (group.startsWith("#")) group to group else null, "pin" to "Đã ghim", "in" to "Hộp đến", "fav" to "Yêu thích") + collections.filter { !it.hidden || it.id == group }.map { it.id to it.name }).forEach { (k, l) ->
                FilterChip(group == k, { group = k }, { Text(l) }, leadingIcon = when { k == "*" || k.startsWith("#") -> null; else -> { { val (i, h) = when (k) { "pin" -> Ic.pin to Hue.INDIGO; "in" -> Ic.inbox to Hue.INDIGO; "fav" -> Ic.star to Hue.AMBER; else -> faceOf(l) }; Icon(i, null, Modifier.size(18.dp), tint = h.ink()) } } })
            }
        }
        if (group == "in" && place == "active" && sel.isEmpty() && list.size > 1) Text("Nhấn giữ để chọn nhiều ghi nhớ rồi xếp nhóm, thêm tag một lần.", Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (src != null && list.isEmpty()) Empty("Chưa có gì ở đây", if (place == "trash") "Ghi nhớ đã xóa sẽ nằm ở đây cho tới khi được xóa vĩnh viễn." else if (group == "in") "Mọi ghi nhớ đều đã được xếp nhóm." else "Thử chọn nhóm khác hoặc thêm ghi nhớ mới.", Ic.folder)
        fun tap(f: Full) { val i = f.note.id; if (sel.isNotEmpty()) sel = if (i in sel) sel - i else sel + i else go("note:$i") }
        val pad = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)
        fun where(f: Full) = (listOf(names[f.note.collectionId] ?: "Hộp đến") + f.tags.take(3).map { "#" + it.name } + listOfNotNull(f.files.map { it.textState }.let { t -> if (TextState.PENDING in t || TextState.RUNNING in t) "đang đọc chữ" else if (TextState.FAILED in t) "chưa đọc được chữ" else null })).joinToString("  ")
        @Composable fun Modifier.pick(f: Full) = selectable(f, sel).combinedClickable(onLongClick = { sel = sel + f.note.id }, onLongClickLabel = "Chọn") { tap(f) }
        if (grid) LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = pad, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            gridItems(list, { it.note.id }) { f ->
                Panel(Modifier.pick(f)) {
                    Thumb(app, f.files.firstOrNull(), iconOf(f), Modifier.fillMaxWidth().height(120.dp), hueOf(f))
                    Column(Modifier.padding(12.dp, 10.dp)) {
                        Text(f.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${kindOf(f)}, ${day(f.note.createdAt)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.note.id }) { f -> Panel(Modifier.pick(f)) { Row2(app, f, "${kindOf(f)}, ${day(f.note.createdAt)}", more = where(f)) } }
        }
    }
}

@Composable
private fun Modifier.selectable(f: Full, sel: Set<String>): Modifier {
    val on = f.note.id in sel
    return (if (on) border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else this).semantics { if (sel.isNotEmpty()) selected = on }
}

@Composable
fun MoveDialog(list: List<Collection>, close: () -> Unit, pick: (String?) -> Unit) = AlertDialog(
    onDismissRequest = close, title = { Text("Chuyển sang nhóm") },
    text = { Column(Modifier.verticalScroll(rememberScrollState())) {
        TextButton({ pick(null) }) { Text("Hộp đến") }
        list.forEach { c -> TextButton({ pick(c.id) }) { Text(c.name) } }
    } }, confirmButton = { TextButton(close) { Text("Đóng") } })

/** Gõ tag mới hoặc chạm tag đã dùng. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagDialog(app: App, close: () -> Unit, ok: (String) -> Unit) {
    val known by remember { app.repo.dao.knownTags() }.collectAsState(emptyList())
    var typed by rememberSaveable { mutableStateOf("") }
    var sel by remember { mutableStateOf(setOf<String>()) }
    AlertDialog(onDismissRequest = close, title = { Text("Thêm tag") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(typed, { typed = it }, Modifier.fillMaxWidth(), label = { Text("Tag mới, cách nhau bằng dấu phẩy") })
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { known.take(20).forEach { t -> FilterChip(t in sel, { sel = if (t in sel) sel - t else sel + t }, { Text("#$t") }) } }
        }
    }, confirmButton = { TextButton({ ok((sel + typed).joinToString(",")) }, enabled = sel.isNotEmpty() || typed.split(',', '#').any { T.index(it).isNotEmpty() }) { Text("Thêm") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}
