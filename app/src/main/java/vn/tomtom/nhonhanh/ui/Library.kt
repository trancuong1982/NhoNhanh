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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.core.Days
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*
import vn.tomtom.nhonhanh.data.Collection

private val DAYS = listOf(0 to "Mọi lúc", 1 to "Hôm nay", 7 to "7 ngày", 30 to "30 ngày", 365 to "1 năm")
private val MODES = listOf("Chế độ lưu", "Lâu dài", "Tạm")
private val TYPES = listOf(Kind.ALL, Kind.IMAGE, Kind.SHOT, Kind.DOC, Kind.AUDIO, Kind.TEXT, Kind.CHECK, Kind.LINK)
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
fun Library(app: App, start: String?, go: (String) -> Unit, create: () -> Unit, say: (Say) -> Unit) {
    val repo = app.repo
    val scope = rememberCoroutineScope()
    var place by rememberSaveable { mutableStateOf("active") }
    var folders by rememberSaveable { mutableStateOf(start == "dos") }
    var group by rememberSaveable { mutableStateOf(start?.takeIf { it != "dos" && !it.startsWith("#") } ?: "*") }
    var tag by rememberSaveable { mutableStateOf(start?.takeIf { it.startsWith("#") }?.drop(1)) }   // dạng không dấu
    var days by rememberSaveable { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableIntStateOf(0) }   // 0: mọi chế độ lưu, 1: lâu dài, 2: tạm
    var modes by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf<String?>(null) }
    var dating by remember { mutableStateOf(false) }
    val tags by remember { app.repo.dao.allTags() }.collectAsState(emptyList())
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
    // Cùng đồng hồ với màn Tìm kiếm: tự tính lại khi qua nửa đêm, đổi múi giờ hoặc quay lại app.
    val (day0, zone) = today()
    val list = remember(src, group, type, oldest, tag, days, mode, day0, zone) {
        val since = if (days == 0) 0L else Days.since(days, day0, zone)
        src.orEmpty().filter { fits(it, type) && it.note.createdAt >= since && (mode == 0 || it.note.temp == (mode == 2)) && (tag == null || it.tags.any { t -> t.norm == tag }) &&
            (group == "*" || (group == "pin" && it.note.pinned) || (group == "fav" && it.note.favorite) || (group == "in" && it.note.collectionId == null) || it.note.collectionId == group) }.let { if (oldest) it.reversed() else it }
    }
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
                Title(when (place) { "archived" -> "Lưu trữ"; "trash" -> "Thùng rác"; else -> "Thư viện" }, Modifier.weight(1f))
                // Nằm trên thanh tiêu đề, không nổi đè lên thẻ và ô chọn.
                if (place == "active") FilledIconButton(create, Modifier.size(48.dp), shape = RoundedCornerShape(12.dp)) { Icon(Ic.plus, "Ghi nhớ mới") }
                if (!folders) IconBtn(if (grid) Ic.list else Ic.lib, if (grid) "Xem dạng danh sách" else "Xem dạng lưới") { app.prefs.setGrid(type.name, !grid); changed++ }
                Box {
                    IconBtn(Ic.more, "Tùy chọn") { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        if (list.isNotEmpty() && !folders) DropdownMenuItem({ Text("Chọn tất cả") }, { sel = list.map { it.note.id }.toSet(); menu = false })
                        DropdownMenuItem({ Text(if (oldest) "Mới nhất trước" else "Cũ nhất trước") }, { oldest = !oldest; menu = false })
                        listOf("active" to "Thư viện", "archived" to "Lưu trữ", "trash" to "Thùng rác").filter { it.first != place }.forEach { (k, l) ->
                            DropdownMenuItem({ Text("Mở $l") }, { folders = false; place = k; group = "*"; type = Kind.ALL; tag = null; days = 0; mode = 0; menu = false })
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
            listOf(false to "Ghi nhớ", true to "Hồ sơ").forEachIndexed { i, (k, l) -> SegmentedButton(folders == k, { folders = k }, SegmentedButtonDefaults.itemShape(i, 2, RoundedCornerShape(12.dp)), Modifier.heightIn(min = 48.dp),
                colors = SegmentedButtonDefaults.colors(inactiveContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) { Text(l) } }
        }
        if (folders && place == "active") { DossierList(app, go); return@Column }
        if (sel.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            if (place == "trash") {
                FilledTonalButton({ act { ids -> ids.forEach { repo.recover(it) }; say(Say("Đã khôi phục ${n(ids)}")) } }) { Text("Khôi phục") }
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
        } else if (place == "active") {
            // Bốn nút lọc cố định thay cho một dải dài mọi nhóm. Danh sách trong mỗi nút luôn đầy đủ.
            val groups = listOf(Choice("*", "Tất cả", Ic.lib to Hue.INDIGO), Choice("pin", "Đã ghim", Ic.pin to Hue.INDIGO), Choice("fav", "Yêu thích", Ic.star to Hue.AMBER), Choice("in", "Hộp đến", Ic.inbox to Hue.INDIGO)) +
                collections.filter { !it.hidden || it.id == group }.map { Choice(it.id, it.name, faceOf(it.name)) }
            val tagged = tags.map { Choice(T.index(it), "#$it") }
            asking?.let { k -> if (k == "g") PickOne("Xem theo nhóm", groups, group, { asking = null }) { group = it; asking = null } else PickOne("Lọc theo tag", listOf(Choice("", "Mọi tag")) + tagged, tag ?: "", { asking = null }) { tag = it.ifEmpty { null }; asking = null } }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                // Đứng đầu hàng để luôn thấy khi đang lọc, kể cả màn hẹp.
                if (group != "*" || type != Kind.ALL || tag != null || days != 0 || mode != 0) IconBtn(Ic.close, "Bỏ lọc") { group = "*"; type = Kind.ALL; tag = null; days = 0; mode = 0 }
                Box {
                    FilterChip(type != Kind.ALL, { types = true }, { Text(if (type == Kind.ALL) "Mọi loại ▾" else type.label + " ▾") })
                    DropdownMenu(types, { types = false }) { TYPES.forEach { k -> DropdownMenuItem({ Text(if (k == Kind.ALL) "Mọi loại" else k.label) }, { type = k; types = false }, leadingIcon = { val (i, h) = faceOfKind(k); Icon(i, null, tint = h.ink()) }) } }
                }
                FilterChip(group != "*", { asking = "g" }, { Text((if (group == "*") "Nhóm" else groups.firstOrNull { it.key == group }?.label ?: "Nhóm") + " ▾", maxLines = 1) })
                if (tags.isNotEmpty()) FilterChip(tag != null, { asking = "t" }, { Text((tag?.let { t -> tagged.firstOrNull { it.key == t }?.label ?: "#$t" } ?: "Tag") + " ▾", maxLines = 1) })
                Box {
                    FilterChip(days != 0, { dating = true }, { Text(DAYS.first { it.first == days }.second + " ▾") })
                    DropdownMenu(dating, { dating = false }) { DAYS.forEach { (d, t) -> DropdownMenuItem({ Text(t) }, { days = d; dating = false }) } }
                }
                // Chưa có ghi nhớ tạm nào thì không cần nút này.
                if (mode != 0 || src.orEmpty().any { it.note.temp }) Box {
                    FilterChip(mode != 0, { modes = true }, { Text(MODES[mode] + " ▾") })
                    DropdownMenu(modes, { modes = false }) { MODES.forEachIndexed { i, t -> DropdownMenuItem({ Text(if (i == 0) "Lâu dài và tạm" else t) }, { mode = i; modes = false }) } }
                }
            }
        }
        if (group == "in" && place == "active" && sel.isEmpty() && list.size > 1) Text("Nhấn giữ để chọn nhiều ghi nhớ rồi xếp nhóm, thêm tag một lần.", Modifier.padding(16.dp, 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val narrow = group != "*" || type != Kind.ALL || tag != null || days != 0 || mode != 0
        if (src != null && list.isEmpty()) Empty(if (narrow && group != "in") "Không có ghi nhớ nào khớp" else "Chưa có gì ở đây", if (place == "trash") "Ghi nhớ đã xóa sẽ nằm ở đây cho tới khi được xóa vĩnh viễn." else if (group == "in") "Mọi ghi nhớ đều đã được xếp nhóm." else if (narrow) "Bỏ lọc để xem lại mọi ghi nhớ." else if (place == "archived") "Ghi nhớ đã lưu trữ sẽ nằm ở đây." else "Lưu ghi chú, ảnh hay PDF đầu tiên để bắt đầu.", Ic.folder) {
            if (narrow) OutlinedButton({ group = "*"; type = Kind.ALL; tag = null; days = 0; mode = 0 }) { Text("Xem tất cả") } else if (place == "active") Button(create) { Text("Tạo ghi nhớ") }
        }
        fun tap(f: Full) { val i = f.note.id; if (sel.isNotEmpty()) sel = if (i in sel) sel - i else sel + i else go("note:$i") }
        val pad = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp)
        /** Chỉ nói điều phân biệt được các thẻ: chưa xếp nhóm thì không ghi gì, đang lọc theo một nhóm thì không lặp lại tên nhóm đó. */
        fun where(f: Full): String? = (listOfNotNull(names[f.note.collectionId]?.takeIf { f.note.collectionId != group }) + f.tags.take(3).map { "#" + it.name } + listOfNotNull(f.files.map { it.textState }.let { t -> if (TextState.PENDING in t || TextState.RUNNING in t) "đang đọc chữ" else if (TextState.FAILED in t) "chưa đọc được chữ" else null })).joinToString(" · ").ifEmpty { null }
        /** Ghi chú có tiêu đề riêng thì hé một dòng nội dung cho dễ nhận ra. */
        fun peek(f: Full) = f.note.body.takeIf { f.note.title.isNotBlank() && f.files.isEmpty() && f.note.url == null && !Checks.has(it) }?.take(200)?.replace('\n', ' ')?.trim()?.ifEmpty { null }
        /** "Hôm nay" trên thẻ cũng phải đổi khi sang ngày mới. */
        @Composable fun on(f: Full) = remember(day0, zone, f.note.createdAt) { day(f.note.createdAt) }
        @Composable fun Modifier.pick(f: Full) = selectable(f, sel).combinedClickable(onLongClick = { sel = sel + f.note.id }, onLongClickLabel = "Chọn") { tap(f) }
        if (grid) LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = pad, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            gridItems(list, { it.note.id }) { f ->
                Panel(Modifier.pick(f)) {
                    Thumb(app, f.files.firstOrNull(), iconOf(f), Modifier.fillMaxWidth().height(120.dp), hueOf(f))
                    Column(Modifier.padding(12.dp, 12.dp)) {
                        Text(nameOf(app, f), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                if (f.note.temp) TempTag()
                                Text(dots(kindOf(f), on(f)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (f.note.pinned) Icon(Ic.pin, "Đã ghim", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        } else LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.note.id }) { f -> Panel(Modifier.pick(f)) { Row2(app, f, dots(kindOf(f), on(f)), more = where(f), peek = peek(f)) { if (sel.isEmpty()) Chevron() } } }
        }
    }
}

@Composable
private fun Modifier.selectable(f: Full, sel: Set<String>): Modifier {
    val on = f.note.id in sel
    return clip(RoundedCornerShape(16.dp)).then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier).semantics { if (sel.isNotEmpty()) selected = on }
}

@Composable
fun MoveDialog(list: List<Collection>, close: () -> Unit, pick: (String?) -> Unit) = AlertDialog(
    onDismissRequest = close, title = { Text("Chuyển sang nhóm") },
    text = { Column(Modifier.verticalScroll(rememberScrollState())) {
        TextButton({ pick(null) }) { Text("Hộp đến") }
        list.forEach { c -> TextButton({ pick(c.id) }) { Text(c.name) } }
    } }, confirmButton = { TextButton(close) { Text("Đóng") } })

/**
 * Chọn tag đã dùng và tạo tag mới là hai chỗ riêng. Ô Tìm chỉ để lọc danh sách: chữ gõ ở đó không bao giờ thành tag.
 * Tag mới chỉ có khi người dùng tự mở ô Tên tag mới và gõ vào đó.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagDialog(app: App, close: () -> Unit, ok: (String) -> Unit) {
    val all by remember { app.repo.dao.allTags() }.collectAsState(null)
    val known = all.orEmpty()
    var q by rememberSaveable { mutableStateOf("") }
    var fresh by rememberSaveable { mutableStateOf<String?>(null) }   // null: chưa mở ô tạo tag mới
    var sel by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.listSaver<Set<String>, String>({ it.toList() }, { it.toSet() })) { mutableStateOf(setOf<String>()) }
    LaunchedEffect(all) { if (all?.isEmpty() == true && fresh == null) fresh = "" }
    val made = fresh.orEmpty().split(',', '\n', '#').map { it.trim() }.filter { T.index(it).isNotEmpty() }
    AlertDialog(onDismissRequest = close, title = { Text("Thêm tag") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            if (known.isNotEmpty()) {
                val w = T.index(q).trim(); val fit = known.filter { it !in sel && (w.isEmpty() || w in T.index(it)) }
                if (known.size > 8) OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(12.dp), label = { Text("Tìm tag đã dùng") }, leadingIcon = { Icon(Ic.find, null) }, trailingIcon = { if (q.isNotEmpty()) IconBtn(Ic.close, "Xóa từ tìm tag") { q = "" } })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { (sel.toList() + fit.take(20)).forEach { t -> FilterChip(t in sel, { sel = if (t in sel) sel - t else sel + t }, { Text("#$t") }) } }
                if (fit.isEmpty() && w.isNotEmpty()) Text("Không có tag nào khớp.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else if (fit.size > 20) Text("Còn ${fit.size - 20} tag khác. Gõ tên để tìm.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val f = fresh
            if (f == null) TextButton({ fresh = "" }, contentPadding = PaddingValues(horizontal = 4.dp)) { Icon(Ic.plus, null); Spacer(Modifier.width(8.dp)); Text("Tạo tag mới") }
            else OutlinedTextField(f, { fresh = it }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), label = { Text("Tên tag mới") }, supportingText = { Text("Nhiều tag thì cách nhau bằng dấu phẩy") })
        }
    }, confirmButton = { TextButton({
        // Tên mới trùng tag đã có, chỉ khác dấu hay hoa thường, thì dùng đúng tag cũ.
        ok((sel + made.map { m -> known.firstOrNull { T.index(it) == T.index(m) } ?: m }).joinToString(","))
    }, enabled = sel.isNotEmpty() || made.isNotEmpty()) { Text("Thêm") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}
