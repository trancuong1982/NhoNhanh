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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.BuildConfig
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*
import vn.tomtom.nhonhanh.data.Collection

@Composable
fun Main(app: App, open: MutableState<String?>) {
    val stack = rememberSaveable(saver = listSaver<SnapshotStateList<String>, String>({ it.toList() }, { it.toMutableStateList() })) { mutableStateListOf("home") }
    var savedId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun go(r: String) { if (stack.last() != r) stack.add(r) }
    // Giữ bộ lọc, chỗ cuộn của từng màn khi mở chi tiết rồi quay lại.
    val holder = rememberSaveableStateHolder()
    fun back() { if (stack.size > 1) holder.removeState(stack.removeAt(stack.lastIndex)) }
    fun tab(r: String) { stack.clear(); stack.add("home"); if (r != "home") stack.add(r) }
    // Chạm nhanh nhiều lần (nút hoặc widget) chỉ mở một ghi nhớ mới.
    var madeAt by remember { mutableLongStateOf(0L) }
    fun once(): Boolean { val t = android.os.SystemClock.elapsedRealtime(); if (t - madeAt < 1500) return false; madeAt = t; return true }
    fun create(start: String) { if (once()) scope.launch { go("edit:${app.repo.newDraft()}:$start") } }
    fun record() { if (once()) go("rec:${java.util.UUID.randomUUID()}") }
    BackHandler(stack.size > 1) { back() }
    // Mở từ thông báo hoặc widget: đặt lên trên màn đang dở, bấm Quay lại là về đúng chỗ cũ.
    LaunchedEffect(open.value) {
        val to = open.value ?: return@LaunchedEffect
        open.value = null
        when (to) {
            "do:cam", "do:image", "do:file" -> create(to.drop(3))
            "do:note" -> create("")
            "do:rec" -> app.rec.value.takeIf { it.phase in LIVE }?.let { go("rec:${it.noteId}") } ?: record()
            "do:find" -> tab("find")
            "do:home" -> tab("home")
            "do:due" -> tab("due")
            "do:pin" -> { tab("lib"); go("lib:pin") }
            else -> if (stack.last() != to) { stack.remove(to); go(to) }
        }
    }

    val r = stack.last()
    val arg = r.split(':')
    holder.SaveableStateProvider(r) { when (arg[0]) {
        "edit" -> key(r) { Editor(app, arg[1], arg[2], onSaved = { id -> back(); if (stack.last() != "note:$id") savedId = id }, onClose = { back() }) }
        // Chuyển màn trước, tạo bản đang sửa sau: màn hình bị dựng lại giữa chừng thì bước này tự chạy lại và dùng đúng bản đã có.
        "change" -> { Box(Modifier.fillMaxSize()); LaunchedEffect(r) { val c = app.repo.startEdit(arg[1]); if (stack.last() == r) { stack.removeAt(stack.lastIndex); if (c != null) stack.add("edit:$c:") } } }
        "note" -> key(r) { Detail(app, arg[1], ::go, ::back) }
        "view" -> key(r) { Viewer(app, arg[1], arg[2], arg[3].toInt(), arg[4].toInt(), android.net.Uri.decode(arg[5]), ::back) }
        "rec" -> key(r) { RecordScreen(app, arg[1], { back(); go("edit:${arg[1]}:") }, ::back) }
        "unread" -> Unread(app, ::go, ::back)
        "drafts" -> Drafts(app, ::go, ::back)
        "settings" -> Settings(app, ::go, ::back)
        "backup" -> BackupScreen(app, ::back)
        else -> Scaffold(
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    listOf(Triple("home", Ic.home, "Tổng quan"), Triple("lib", Ic.lib, "Thư viện"), Triple("find", Ic.find, "Tìm kiếm"), Triple("due", Ic.bell, "Nhắc lại")).forEach { (k, i, l) ->
                        NavigationBarItem(arg[0] == k, { if (r != k) tab(k) }, { Icon(i, null) }, label = { Text(l) })
                    }
                }
            },
            floatingActionButton = {
                if (r != "find" && r != "due") ExtendedFloatingActionButton({ create("") }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                    Icon(Ic.plus, null); Spacer(Modifier.width(8.dp)); Text("Ghi nhớ", style = MaterialTheme.typography.titleMedium)
                }
            },
            snackbarHost = {
                savedId?.let { id ->
                    LaunchedEffect(id) { delay(8000); savedId = null }
                    Snackbar(Modifier.padding(12.dp), action = {
                        Row {
                            TextButton({ savedId = null; scope.launch { app.repo.trash(listOf(id)) } }) { Text("Hoàn tác", color = MaterialTheme.colorScheme.inversePrimary) }
                            TextButton({ savedId = null; go("note:$id") }) { Text("Xem", color = MaterialTheme.colorScheme.inversePrimary) }
                        }
                    }) { Text("Đã lưu") }
                }
            },
        ) { pad ->
            Box(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize()) {
                when (arg[0]) {
                    "lib" -> Library(app, arg.getOrNull(1), ::go)
                    "find" -> Find(app, ::go)
                    "due" -> Due(app, ::go)
                    else -> Home(app, ::go, ::tab, ::create, ::record)
                }
            }
        }
    } }
}

@Composable
private fun Home(app: App, go: (String) -> Unit, tab: (String) -> Unit, create: (String) -> Unit, record: () -> Unit) {
    val notes by remember { app.repo.dao.active() }.collectAsState(null)
    val drafts by remember { app.repo.dao.drafts() }.collectAsState(emptyList())
    val unread by remember { app.repo.dao.unfinished() }.collectAsState(emptyList())
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 96.dp), Arrangement.spacedBy(16.dp)) {
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Nhớ Nhanh", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            IconBtn(Ic.gear, "Cài đặt") { go("settings") }
        }
        Surface({ tab("find") }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Ic.find, null, tint = MaterialTheme.colorScheme.primary)
                Text("Anh muốn tìm lại điều gì?", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
            Quick(Ic.cam, "Chụp ảnh") { create("cam") }
            Quick(Ic.note, "Ghi chú") { create("") }
            Quick(Ic.audio, "Ghi âm") { record() }
            Box(Modifier.weight(1f)) {
                Row(Modifier.fillMaxSize()) { Quick(Ic.file, "Thêm tệp") { adding = true } }
                DropdownMenu(adding, { adding = false }) {
                    DropdownMenuItem({ Text("Ảnh trong máy") }, { adding = false; create("image") }, leadingIcon = { Icon(Ic.image, null) })
                    DropdownMenuItem({ Text("PDF, âm thanh, tệp khác") }, { adding = false; create("file") }, leadingIcon = { Icon(Ic.doc, null) })
                }
            }
        }
        val rec by app.rec.collectAsState()
        if (rec.phase in LIVE) Surface({ go("rec:${rec.noteId}") }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Ic.audio, null)
                Text((if (rec.phase == vn.tomtom.nhonhanh.RecPhase.PAUSED) "Đã tạm dừng ghi âm " else "Đang ghi âm ") + clock(rec.ms), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("Mở lại")
            }
        }
        val raw by app.rawCount.collectAsState()
        if (raw > 0) Notice("$raw bản ghi âm chưa cất được vào ghi nhớ. Tệp gốc vẫn còn trong máy.", action = "Thử lại") { app.retryRaw() }
        drafts.firstOrNull()?.let { d ->
            Surface({ if (drafts.size > 1) go("drafts") else go("edit:${d.note.id}:") }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text(if (drafts.size > 1) "${drafts.size} bản nháp chưa lưu" else "Có bản nháp chưa lưu", fontWeight = FontWeight.SemiBold)
                    Text(if (drafts.size > 1) "Chạm để chọn bản cần viết tiếp" else "Chạm để viết tiếp: ${d.name}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val all = notes ?: return@Column
        if (all.isEmpty()) {
            Panel(Modifier.fillMaxWidth()) {
                Empty("Chưa có ghi nhớ nào", "Chụp màn hình ở Zalo hay Chrome, bấm Chia sẻ rồi chọn Nhớ Nhanh. Hoặc ghi ngay tại đây.") {
                    Button({ create("") }) { Text("Lưu ghi nhớ đầu tiên") }
                }
            }
            return@Column
        }
        val due = all.filter { it.reminder?.due == true }
        if (due.isNotEmpty()) Section(app, "Cần xem lại", due.take(3), go) { tab("due") }
        if (unread.isNotEmpty()) UnreadLine(unread) { go("unread") }
        val pinned = all.filter { it.note.pinned }
        if (pinned.isNotEmpty()) Section(app, "Đã ghim", pinned.take(3), go) { go("lib:pin") }
        Section(app, "Gần đây", all.take(5), go) { tab("lib") }
        val inbox = all.count { it.note.collectionId == null }
        if (inbox > 0) Text("$inbox ghi nhớ trong Hộp đến, chưa phân nhóm", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun RowScope.Quick(icon: ImageVector, label: String, onClick: () -> Unit) =
    Surface(onClick, Modifier.weight(1f).fillMaxHeight(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.heightIn(min = 84.dp).padding(4.dp, 12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }

@Composable
private fun Section(app: App, title: String, list: List<Full>, go: (String) -> Unit, all: () -> Unit) = Column {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(all) { Text("Xem tất cả") }
    }
    Panel { list.forEachIndexed { i, f ->
        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row2(app, f, "${kindOf(f)}, ${day(f.note.createdAt)}", Modifier.clickable { go("note:${f.note.id}") })
    } }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Library(app: App, start: String?, go: (String) -> Unit) {
    val repo = app.repo
    val scope = rememberCoroutineScope()
    var place by rememberSaveable { mutableStateOf("active") }
    var group by rememberSaveable { mutableStateOf(start ?: "*") }
    var grid by rememberSaveable { mutableStateOf(true) }
    var oldest by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf(setOf<String>()) }
    var moving by remember { mutableStateOf(false) }
    var purge by remember { mutableStateOf<List<String>?>(null) }
    val collections by remember { repo.dao.collections() }.collectAsState(emptyList())
    val src by remember(place) { when (place) { "archived" -> repo.dao.archived(); "trash" -> repo.dao.trash(); else -> repo.dao.active() } }.collectAsState(null)
    val list = src.orEmpty().filter { group == "*" || (group == "pin" && it.note.pinned) || (group == "fav" && it.note.favorite) || (group == "in" && it.note.collectionId == null) || it.note.collectionId == group }
        .let { if (oldest) it.reversed() else it }
    BackHandler(sel.isNotEmpty()) { sel = emptySet() }

    if (moving) MoveDialog(collections, { moving = false }) { to -> moving = false; val ids = sel.toList(); sel = emptySet(); scope.launch { repo.move(ids, to) } }
    purge?.let { ids -> Confirm("Xóa vĩnh viễn ${ids.size} ghi nhớ?", "Tệp chỉ có trong các ghi nhớ này cũng bị xóa. Không khôi phục được.", "Xóa vĩnh viễn", { purge = null }) {
        purge = null; sel = emptySet(); app.scope.launch { ids.forEach { repo.purge(it) } }
    } }

    Column {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (sel.isEmpty()) {
                Text(when (place) { "archived" -> "Lưu trữ"; "trash" -> "Thùng rác"; else -> "Thư viện" }, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                IconBtn(if (grid) Ic.list else Ic.lib, if (grid) "Xem dạng danh sách" else "Xem dạng lưới") { grid = !grid }
                Box {
                    IconBtn(Ic.more, "Tùy chọn") { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(if (oldest) "Mới nhất trước" else "Cũ nhất trước") }, { oldest = !oldest; menu = false })
                        listOf("active" to "Thư viện", "archived" to "Lưu trữ", "trash" to "Thùng rác").filter { it.first != place }.forEach { (k, l) ->
                            DropdownMenuItem({ Text("Mở $l") }, { place = k; group = "*"; menu = false })
                        }
                    }
                }
            } else {
                IconBtn(Ic.close, "Bỏ chọn") { sel = emptySet() }
                Text("Đã chọn ${sel.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            }
        }
        if (sel.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            fun act(f: suspend (List<String>) -> Unit) { val ids = sel.toList(); sel = emptySet(); scope.launch { f(ids) } }
            if (place == "trash") {
                OutlinedButton({ act { ids -> ids.forEach { repo.restore(it) } } }) { Text("Khôi phục") }
                OutlinedButton({ purge = sel.toList() }) { Text("Xóa vĩnh viễn") }
            } else {
                OutlinedButton({ moving = true }) { Text("Đổi nhóm") }
                OutlinedButton({ act { repo.archive(it, place != "archived") } }) { Text(if (place == "archived") "Bỏ lưu trữ" else "Lưu trữ") }
                OutlinedButton({ act { repo.trash(it) } }) { Text("Chuyển vào thùng rác") }
            }
        } else if (place == "active") Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            (listOf("*" to "Tất cả", "pin" to "Đã ghim", "in" to "Hộp đến", "fav" to "Yêu thích") + collections.filter { !it.hidden }.map { it.id to it.name }).forEach { (k, l) ->
                FilterChip(group == k, { group = k }, { Text(l) })
            }
        }
        if (src != null && list.isEmpty()) Empty("Chưa có gì ở đây", if (place == "trash") "Ghi nhớ đã xóa sẽ nằm ở đây cho tới khi được xóa vĩnh viễn." else "Thử chọn nhóm khác hoặc thêm ghi nhớ mới.")
        fun tap(f: Full) { val i = f.note.id; if (sel.isNotEmpty()) sel = if (i in sel) sel - i else sel + i else go("note:$i") }
        val pad = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp)
        if (grid) LazyVerticalGrid(GridCells.Adaptive(150.dp), contentPadding = pad, horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            gridItems(list, { it.note.id }) { f ->
                Panel(Modifier.selectable(f, sel).combinedClickable(onLongClick = { sel = sel + f.note.id }, onLongClickLabel = "Chọn") { tap(f) }) {
                    Thumb(app, f.files.firstOrNull(), iconOf(f), Modifier.fillMaxWidth().height(110.dp))
                    Column(Modifier.padding(12.dp, 10.dp)) {
                        Text(f.name, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${kindOf(f)}, ${day(f.note.createdAt)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else LazyColumn(contentPadding = pad, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.note.id }) { f ->
                Panel(Modifier.selectable(f, sel).combinedClickable(onLongClick = { sel = sel + f.note.id }, onLongClickLabel = "Chọn") { tap(f) }) { Row2(app, f, "${kindOf(f)}, ${day(f.note.createdAt)}") }
            }
        }
    }
}

@Composable
private fun Modifier.selectable(f: Full, sel: Set<String>): Modifier =
    if (f.note.id in sel) border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else this

@Composable
fun MoveDialog(list: List<Collection>, close: () -> Unit, pick: (String?) -> Unit) = AlertDialog(
    onDismissRequest = close, title = { Text("Chuyển sang nhóm") },
    text = { Column(Modifier.verticalScroll(rememberScrollState())) {
        TextButton({ pick(null) }) { Text("Hộp đến") }
        list.forEach { c -> TextButton({ pick(c.id) }) { Text(c.name) } }
    } }, confirmButton = { TextButton(close) { Text("Đóng") } })

@Composable
private fun Find(app: App, go: (String) -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(Kind.ALL) }
    var days by rememberSaveable { mutableIntStateOf(0) }
    var newest by rememberSaveable { mutableStateOf(false) }
    var marked by rememberSaveable { mutableStateOf(false) }
    var reminded by rememberSaveable { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var limit by rememberSaveable(q) { mutableIntStateOf(Repo.PAGE) }
    var more by rememberSaveable { mutableStateOf(false) }
    var found by remember { mutableStateOf<Found?>(null) }
    val unread by remember { app.repo.dao.unfinished() }.collectAsState(emptyList())
    val collections by remember { app.repo.dao.collections() }.collectAsState(emptyList())
    val focus = remember { FocusRequester() }
    val terms = remember(q) { T.terms(q) }
    LaunchedEffect(Unit) { if (q.isEmpty()) focus.requestFocus() }
    LaunchedEffect(q, kind, days, newest, marked, reminded, group, limit, unread.size, unread.sumOf { it.waiting }) {
        if (terms.isEmpty()) { found = null; return@LaunchedEffect }
        delay(120)
        found = app.repo.search(q, Filter(kind, group, if (days == 0) null else System.currentTimeMillis() - days * 86_400_000L, marked, reminded, newest), limit)
    }
    Column(Modifier.imePadding()) {
        Text("Tìm kiếm", Modifier.padding(16.dp, 12.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus), singleLine = true, shape = RoundedCornerShape(16.dp),
            placeholder = { Text("Từ khóa, có dấu hay không đều được") }, leadingIcon = { Icon(Ic.find, null) },
            trailingIcon = { if (q.isNotEmpty()) IconBtn(Ic.close, "Xóa từ khóa") { q = "" } })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 8.dp), Arrangement.spacedBy(8.dp)) {
            FilterChip(more, { more = !more }, { Text("Bộ lọc") })
            Kind.entries.forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k.label) }) }
        }
        // Bộ lọc phụ thu gọn để kết quả có đủ chỗ khi bàn phím đang mở.
        if (more) Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Mọi lúc", 7 to "7 ngày", 30 to "30 ngày", 365 to "1 năm").forEach { (d, l) -> FilterChip(days == d, { days = d }, { Text(l) }) }
            FilterChip(newest, { newest = !newest }, { Text("Mới nhất trước") })
            FilterChip(marked, { marked = !marked }, { Text("Ghim, yêu thích") })
            FilterChip(reminded, { reminded = !reminded }, { Text("Có nhắc") })
            collections.filter { !it.hidden }.forEach { c -> FilterChip(group == c.id, { group = if (group == c.id) null else c.id }, { Text(c.name) }) }
        }
        val h = found?.hits
        val filtered = kind != Kind.ALL || days != 0 || marked || reminded || group != null
        when {
            h == null -> Empty("Gõ từ còn nhớ", "Tìm trong ghi chú, tag, link, tên tệp và chữ máy đọc được từ ảnh, PDF. Đặt trong ngoặc kép để tìm đúng cả cụm.")
            h.isEmpty() -> Empty(if (unread.isEmpty()) "Không có kết quả" else "Chưa thấy trong phần đã đọc", if (unread.isEmpty()) "Thử từ khác hoặc bỏ bớt bộ lọc." else unreadText(unread) + " Từ cần tìm có thể nằm trong đó.") {
                if (unread.isNotEmpty()) Button({ go("unread") }) { Text("Xem tệp chưa đọc xong") }
                if (filtered) OutlinedButton({ kind = Kind.ALL; days = 0; marked = false; reminded = false; group = null }) { Text("Bỏ lọc") }
            }
            else -> LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("${found!!.total} kết quả", color = MaterialTheme.colorScheme.onSurfaceVariant); if (unread.isNotEmpty()) UnreadLine(unread) { go("unread") } }
                items(h, { it.full.note.id }) { x ->
                    val f = x.full
                    val at = f.files.firstOrNull { it.id == x.fileId }
                    Panel(Modifier.fillMaxWidth().clickable { if (at != null && !at.isAudio) go("view:${f.note.id}:${at.id}:${x.page}:0:${android.net.Uri.encode(q)}") else go("note:${f.note.id}") }) {
                        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
                            Thumb(app, at ?: f.files.firstOrNull(), iconOf(f), Modifier.size(60.dp))
                            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                                Text(marked(f.name, terms), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                x.snippet?.let { if (it != f.name) Text(marked(it, terms), maxLines = 3, overflow = TextOverflow.Ellipsis) }
                                Text("${x.where}, ${day(f.note.createdAt)}" + if (f.note.archived) ", đã lưu trữ" else "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (h.size < found!!.total) item { OutlinedButton({ limit += Repo.PAGE }, Modifier.fillMaxWidth()) { Text("Xem thêm, còn ${found!!.total - h.size}") } }
            }
        }
    }
}

private val LIVE = setOf(vn.tomtom.nhonhanh.RecPhase.RECORDING, vn.tomtom.nhonhanh.RecPhase.PAUSED, vn.tomtom.nhonhanh.RecPhase.SAVING)

fun unreadText(l: List<Unfinished>): String {
    val bad = l.count { it.textState == TextState.FAILED || it.failed > 0 }
    val wait = l.size - bad
    return listOfNotNull(if (wait > 0) "$wait tệp chưa đọc chữ" else null, if (bad > 0) "$bad tệp đọc lỗi" else null).joinToString(", ").replaceFirstChar { it.uppercase() } + "."
}

@Composable
private fun UnreadLine(l: List<Unfinished>, open: () -> Unit) = Notice(unreadText(l) + " Tìm kiếm có thể chưa đủ.", action = "Xem", onClick = open)

/** Các tệp chưa đọc xong, để người dùng biết chính xác phần nào chưa tìm được. */
@Composable
private fun Unread(app: App, go: (String) -> Unit, back: () -> Unit) {
    val list by remember { app.repo.dao.unfinished() }.collectAsState(emptyList())
    Column(Modifier.safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.back, "Quay lại") { back() }; Text("Tệp chưa đọc xong", style = MaterialTheme.typography.titleLarge) }
        if (list.isEmpty()) Empty("Đã đọc hết", "Mọi ảnh và PDF đều đã được đọc chữ.")
        LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.id }) { u ->
                Panel(Modifier.clickable { go("note:${u.noteId}") }) {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(u.name, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(when (u.textState) {
                                TextState.PENDING -> "Đang chờ đọc"
                                TextState.RUNNING -> "Đang đọc" + if (u.pages != null) ", còn ${u.waiting}/${u.pages} trang" else ""
                                TextState.FAILED -> u.textError ?: "Không đọc được"
                                else -> listOfNotNull(if (u.waiting > 0) "${u.waiting} trang chưa đọc" else null, if (u.failed > 0) "${u.failed} trang lỗi" else null).joinToString(", ") + " trên ${u.pages} trang"
                            }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (u.textState == TextState.PARTIAL || u.textState == TextState.FAILED) TextButton({ app.scope.launch { app.repo.readAgain(u.id, Repo.ASKED) } }) { Text("Đọc") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Drafts(app: App, go: (String) -> Unit, back: () -> Unit) {
    val list by remember { app.repo.dao.drafts() }.collectAsState(emptyList())
    var drop by remember { mutableStateOf<Full?>(null) }
    drop?.let { d -> Confirm("Bỏ nháp này?", if (d.note.parentId != null) "Ghi nhớ gốc vẫn giữ nguyên." else "Nội dung và tệp trong nháp sẽ mất.", "Bỏ nháp", { drop = null }) { drop = null; app.scope.launch { app.repo.discard(d.note.id) } } }
    Column(Modifier.safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically) { IconBtn(Ic.back, "Quay lại") { back() }; Text("Bản nháp", style = MaterialTheme.typography.titleLarge) }
        LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.note.id }) { d ->
                Panel(Modifier.clickable { go("edit:${d.note.id}:") }) { Row2(app, d, (if (d.note.parentId != null) "Đang sửa ghi nhớ cũ, " else "Chưa lưu, ") + day(d.note.updatedAt)) { IconBtn(Ic.close, "Bỏ nháp") { drop = d } } }
            }
        }
    }
}

@Composable
private fun Settings(app: App, go: (String) -> Unit, back: () -> Unit) {
    val repo = app.repo
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val list by remember { repo.dao.collections() }.collectAsState(emptyList())
    val used by produceState(0L) { value = withContext(Dispatchers.IO) { repo.files.usedBytes() } }
    var editing by remember { mutableStateOf<Collection?>(null) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Collection?>(null) }

    if (adding) NameDialog("Thêm nhóm", "", { adding = false }) { n -> adding = false; scope.launch { repo.addCollection(n, list.size) } }
    editing?.let { c -> NameDialog("Đổi tên nhóm", c.name, { editing = null }) { n -> editing = null; scope.launch { repo.dao.update(c.copy(name = n.trim())) } } }
    removing?.let { c -> AlertDialog(onDismissRequest = { removing = null }, title = { Text("Xóa nhóm ${c.name}?") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Ghi nhớ bên trong không bị xóa. Chuyển chúng sang:")
            (listOf<Pair<String?, String>>(null to "Hộp đến") + list.filter { it.id != c.id }.map { it.id to it.name }).forEach { (id, n) ->
                TextButton({ removing = null; scope.launch { repo.removeCollection(c.id, id) } }) { Text(n) }
            }
        } }, confirmButton = { TextButton({ removing = null }) { Text("Không xóa") } }) }

    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBtn(Ic.back, "Quay lại") { back() }
            Text("Cài đặt", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp)) {
            Text("Nhóm", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Panel { list.forEach { c ->
                var menu by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(c.name + if (c.hidden) " (đang ẩn)" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Box {
                        IconBtn(Ic.more, "Tùy chọn nhóm ${c.name}") { menu = true }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Đổi tên") }, { menu = false; editing = c })
                            DropdownMenuItem({ Text(if (c.hidden) "Hiện lại" else "Ẩn") }, { menu = false; scope.launch { repo.dao.update(c.copy(hidden = !c.hidden)) } })
                            DropdownMenuItem({ Text("Xóa hoặc gộp") }, { menu = false; removing = c })
                        }
                    }
                }
            } }
            OutlinedButton({ adding = true }) { Text("Thêm nhóm") }
            Text("Dữ liệu", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Tệp đã lưu chiếm ${bytes(used)}. Mọi thứ nằm trong máy này, app không có quyền dùng Internet. Chữ trong ảnh được đọc ngay trong máy.")
            OutlinedButton({ go("backup") }) { Text("Sao lưu và khôi phục") }
            Text("Riêng tư", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            LockSettings(app)
            Text("Giới thiệu", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Nhớ Nhanh ${BuildConfig.VERSION_NAME} (${BuildConfig.COMMIT})\nTác giả: Tom Tom\nLưu trong vài giây, tìm lại bất cứ lúc nào.")
            OutlinedButton({ openLink(ctx, "https://github.com/trancuong1982/NhoNhanh/releases") }) { Text("Mở trang tải bản mới") }
        }
    }
}

@Composable
private fun NameDialog(title: String, start: String, close: () -> Unit, ok: (String) -> Unit) {
    var n by remember { mutableStateOf(start) }
    AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { OutlinedTextField(n, { n = it.take(40) }, singleLine = true, label = { Text("Tên nhóm") }) },
        confirmButton = { TextButton({ ok(n) }, enabled = n.isNotBlank()) { Text("Lưu") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}
