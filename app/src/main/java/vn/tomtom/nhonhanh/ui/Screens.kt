package vn.tomtom.nhonhanh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.SaveState
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*

/** Thanh báo ngắn phía dưới: lời báo và tối đa hai nút. */
class Say(val text: String, vararg val acts: Pair<String, () -> Unit>) { /** Có việc hoàn tác được: hiện cả ở màn con. */ val over get() = acts.any { it.first == "Hoàn tác" } }

@Composable
fun Main(app: App, open: MutableState<String?>) {
    val stack = rememberSaveable(saver = listSaver<SnapshotStateList<String>, String>({ listOf(app.book) + it }, { l ->
        // Android dựng lại màn cũ sau khi đã đổi sổ: các màn đó thuộc sổ trước, nên bắt đầu lại từ Tổng quan.
        if (l.size > 1 && l[0] == app.book) l.drop(1).toMutableStateList() else mutableStateListOf("home") })) { if (app.prefs.greet) mutableStateListOf("home", "guide") else mutableStateListOf("home") }
    val ctx = LocalContext.current
    var say by remember { mutableStateOf<Say?>(null) }
    var planned by remember { mutableStateOf<vn.tomtom.nhonhanh.core.Plan?>(null) }   // lịch vừa hẹn cùng lúc lưu, chỉ để báo lại
    val scope = rememberCoroutineScope()
    fun go(r: String) { if (stack.last() != r) stack.add(r) }
    // Giữ bộ lọc, chỗ cuộn của từng màn khi mở chi tiết rồi quay lại.
    val holder = rememberSaveableStateHolder()
    fun back() { if (stack.size > 1) holder.removeState(stack.removeAt(stack.lastIndex)) }
    /** Đóng đúng màn route. Nếu người dùng đã sang màn khác thì chỉ gỡ route khỏi đường quay lại, không đóng màn đang xem. */
    fun leave(route: String) { if (stack.last() == route) back() else if (stack.remove(route)) holder.removeState(route) }
    fun swap(route: String, to: String) { val i = stack.indexOf(route); if (i < 0) return; if (to in stack) leave(route) else { holder.removeState(route); stack[i] = to } }
    // Mở Tìm kiếm luôn bắt đầu trống, từ khóa cũ nằm sẵn trong Tìm gần đây. Quay lại từ một kết quả thì giữ nguyên.
    fun tab(r: String) { if (r == "find") holder.removeState(r); stack.clear(); stack.add("home"); if (r != "home") stack.add(r) }
    // Chạm nhanh nhiều lần (nút hoặc widget) chỉ mở một ghi nhớ mới.
    var madeAt by remember { mutableLongStateOf(0L) }
    fun once(): Boolean { val t = android.os.SystemClock.elapsedRealtime(); if (t - madeAt < 1500) return false; madeAt = t; return true }
    fun create(start: String, dossier: String? = null) { if (once()) scope.launch { val d = app.repo.newDraft(); if (dossier != null) app.repo.link(dossier, listOf(d)); go("edit:$d:$start") } }
    fun record() { if (once()) go("rec:${java.util.UUID.randomUUID()}") }
    BackHandler(stack.size > 1) { back() }
    // Mở từ thông báo hoặc widget: đặt lên trên màn đang dở, bấm Quay lại là về đúng chỗ cũ.
    LaunchedEffect(open.value) {
        val to = open.value ?: return@LaunchedEffect
        open.value = null
        when (to) {
            "do:cam", "do:image", "do:pic", "do:file" -> create(to.drop(3))
            "do:note" -> create("note")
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
    // Lưu xong khi người dùng đã sang màn khác: báo kết quả, không đóng và không mở màn nào.
    val saves by app.saves.collectAsState()
    LaunchedEffect(saves, r) {
        for (o in saves.values) {
            val mine = "edit:${o.draft}:"
            if (o.shared || o.state == SaveState.SAVING || r.startsWith(mine) || !app.take(o)) continue
            if (o.state == SaveState.DONE || o.state == SaveState.EMPTY) stack.filter { it.startsWith(mine) }.forEach { leave(it) }
            if (o.state == SaveState.EMPTY) continue
            if (o.state == SaveState.NOFILES) { say = Say("Chưa lưu: không chép được tệp nào. Nháp vẫn còn.", "Mở nháp" to { go("edit:${o.draft}:") }); if (arg[0] !in TABS) toast(ctx, say!!.text); continue }
            val ok = o.state == SaveState.DONE
            say = if (ok) Say("Đã lưu ghi nhớ đang viết" + (o.plan?.let { ", sẽ nhắc ${whenText(it)}" } ?: ""), "Xem" to { go("note:${o.saved}") }) else Say("Chưa lưu được ghi nhớ đang viết. Nội dung vẫn còn.", "Thử lại" to { app.save(o.draft, o.title, o.body, o.tags, fields = o.fields, plan = o.plan, temp = o.temp); Unit })
            if (arg[0] !in TABS) toast(ctx, say!!.text)
        }
    }
    // key(r): không cho màn mới dùng lại khung của màn cũ. Nếu dùng lại, Scaffold bị tháo trước khi trạng thái kịp lưu, và Quay lại sẽ mất từ khóa, bộ lọc, chỗ cuộn.
    // Nền và màu chữ mặc định đặt một chỗ cho mọi màn, nếu không chữ sẽ đen trên nền tối.
    val opened = remember { r }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { key(r) { Appear(r == opened) { holder.SaveableStateProvider(r) { when (arg[0]) {
        "edit" -> key(r) { Editor(app, arg[1], arg[2], onSaved = { id -> val done = planned?.let { "Đã lưu, sẽ nhắc ${whenText(it)}" } ?: "Đã lưu"; planned = null; leave(r); val top = stack.last().substringBefore(':'); if (top in TABS) say = Say(done, "Ghi tiếp" to { create("note") }, "Xem" to { go("note:$id") }) else toast(ctx, done) }, onPlan = { planned = it }, onClose = { leave(r) }) }
        // Chuyển màn trước, tạo bản đang sửa sau: màn hình bị dựng lại giữa chừng thì bước này tự chạy lại và dùng đúng bản đã có.
        "change" -> { Box(Modifier.fillMaxSize()); LaunchedEffect(r) { val c = app.repo.startEdit(arg[1]); if (stack.last() == r) { stack.removeAt(stack.lastIndex); if (c != null) stack.add("edit:$c:") } } }
        "guide" -> { val first = remember { app.prefs.greet }; Guide(first, { app.prefs.welcomed(); leave(r); create("note") }) { app.prefs.welcomed(); leave(r) } }
        "note" -> key(r) { Detail(app, arg[1], ::go, ::back, arg.getOrNull(2) == "plan") { say = it } }
        "view" -> key(r) { Viewer(app, arg[1], arg[2], arg[3].toInt(), arg[4].toInt(), android.net.Uri.decode(arg[5]), ::back) }
        "rec" -> key(r) { RecordScreen(app, arg[1], { swap(r, "edit:${arg[1]}:") }, { leave(r) }) }
        "dos" -> key(r) { DossierScreen(app, arg[1], ::go, ::back, { say = it }) { create("note", arg[1]) } }
        "unread" -> Unread(app, ::go, ::back)
        "drafts" -> Drafts(app, ::go, ::back)
        "settings" -> Settings(app, ::go, ::back)
        "groups" -> Groups(app, ::back)
        "backup" -> BackupScreen(app, ::back)
        else -> Scaffold(
            bottomBar = {
                Tabs(arg[0], app.repo.dao) { k -> if (r != k) tab(k) }
            },
            snackbarHost = {
                say?.let { x -> SayBar(x, Modifier) { if (say === x) say = null } }
            },
        ) { pad ->
            Box(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize()) {
                when (arg[0]) {
                    "lib" -> Library(app, arg.getOrNull(1), ::go, { create("note") }) { say = it }
                    "find" -> Find(app, ::go)
                    "due" -> Due(app, ::go) { say = it }
                    else -> Home(app, ::go, ::tab, { create(it) }, ::record)
                }
            }
        }
    } }
        // Màn không có thanh bốn mục cũng phải hiện được nút Hoàn tác.
        if (arg[0] !in TABS) say?.takeIf { it.over }?.let { x -> Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 76.dp), Alignment.BottomCenter) { SayBar(x, Modifier) { if (say === x) say = null } } }
    } } }
}

@Composable
private fun SayBar(x: Say, m: Modifier, done: () -> Unit) {
    LaunchedEffect(x) { delay(8000); done() }
    Snackbar(m.padding(12.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp), actionOnNewLine = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f, action = {
        Row { x.acts.forEach { (l, f) -> TextButton({ done(); f() }) { Text(l, color = MaterialTheme.colorScheme.inversePrimary) } } }
    }) { Text(x.text) }
}

private val TABS = listOf("home", "lib", "find", "due")

/** Thanh bốn mục. Chữ của máy lớn thì nhãn vẫn lớn đúng cỡ và tự xuống hai dòng, thanh cao lên; không thu nhỏ chữ. */
@Composable
private fun Tabs(at: String, dao: NoteDao, open: (String) -> Unit) {
    val due by remember { dao.dueCount() }.collectAsState(0)
    /** Chấm nhỏ khi có ghi nhớ đến hạn. Số cụ thể nằm ở Cần xử lý và màn Nhắc lại. */
    @Composable fun Dot(k: String, body: @Composable () -> Unit) = Box { body(); if (k == "due" && due > 0) Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(MaterialTheme.colorScheme.error, CircleShape)) }
    val l = listOf(Triple("home", Ic.home, "Tổng quan"), Triple("lib", Ic.lib, "Thư viện"), Triple("find", Ic.find, "Tìm kiếm"), Triple("due", Ic.bell, "Nhắc lại"))
    if (androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.15f) {
        val tint = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary, indicatorColor = MaterialTheme.colorScheme.secondaryContainer)
        Column { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) { l.forEach { (k, i, t) -> NavigationBarItem(at == k, { open(k) }, { Dot(k) { Icon(i, null) } }, label = { Text(t, fontWeight = if (at == k) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false) }, colors = tint) } }
        }
        return
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets).height(IntrinsicSize.Min).selectableGroup()) {
            l.forEach { (k, i, t) ->
                val on = at == k
                Column(Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.Tab) { open(k) }.padding(horizontal = 8.dp, vertical = 8.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                    Surface(shape = CircleShape, color = if (on) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent) { Box(Modifier.padding(horizontal = 16.dp, vertical = 3.dp)) { Dot(k) { Icon(i, null, Modifier.size(24.dp), tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) } } }
                    Text(t, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp), fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

fun unreadText(l: List<Unfinished>): String {
    val bad = l.count { it.textState == TextState.FAILED || it.failed > 0 }
    val wait = l.size - bad
    return listOfNotNull(if (wait > 0) "$wait tệp chưa đọc chữ" else null, if (bad > 0) "$bad tệp đọc lỗi" else null).joinToString(", ").replaceFirstChar { it.uppercase() } + "."
}

@Composable
internal fun UnreadLine(l: List<Unfinished>, open: () -> Unit) = Notice(unreadText(l) + " Tìm kiếm có thể chưa đủ.", action = "Xem", onClick = open)

/** Các tệp chưa đọc xong, để người dùng biết chính xác phần nào chưa tìm được. */
@Composable
private fun Unread(app: App, go: (String) -> Unit, back: () -> Unit) {
    val list by remember { app.repo.dao.unfinished() }.collectAsState(emptyList())
    Column(Modifier.safeDrawingPadding()) {
        Bar("Tệp chưa đọc xong", back)
        if (list.isEmpty()) Empty("Đã đọc hết", "Mọi ảnh và PDF đều đã được đọc chữ.", Ic.done, Hue.GREEN)
        LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.id }) { u ->
                Panel(Modifier.clickable { go("note:${u.noteId}") }) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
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
        Bar("Bản nháp", back)
        LazyColumn(contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.note.id }) { d ->
                Panel(Modifier.clickable { go("edit:${d.note.id}:") }) { Row2(app, d, (if (d.note.parentId != null) "Đang sửa ghi nhớ cũ, " else "Chưa lưu, ") + day(d.note.updatedAt)) { IconBtn(Ic.close, "Bỏ nháp") { drop = d } } }
            }
        }
    }
}
