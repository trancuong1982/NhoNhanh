package vn.tomtom.nhonhanh.ui

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Days
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*
import java.time.*

/** Kết quả gắn chặt với từ khóa và bộ lọc đã sinh ra nó. */
private class Answer(val q: String, val filter: Filter, val found: Found)

/** Ngày hôm nay và múi giờ của máy. Tự đổi khi qua nửa đêm hoặc khi người dùng đổi múi giờ, kể cả lúc màn đang mở. */
@Composable
private fun today(): Pair<LocalDate, ZoneId> {
    val ctx = LocalContext.current
    fun read() = LocalDate.now() to ZoneId.systemDefault()
    var v by remember { mutableStateOf(read()) }
    DisposableEffect(ctx) {
        val r = object : android.content.BroadcastReceiver() { override fun onReceive(c: Context, i: android.content.Intent) { v = read() } }
        androidx.core.content.ContextCompat.registerReceiver(ctx, r, android.content.IntentFilter().apply { listOf(android.content.Intent.ACTION_TIME_TICK, android.content.Intent.ACTION_TIME_CHANGED, android.content.Intent.ACTION_TIMEZONE_CHANGED).forEach { addAction(it) } }, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { ctx.unregisterReceiver(r) }
    }
    val o = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(o) {
        val l = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) v = read() }
        o.lifecycle.addObserver(l); onDispose { o.lifecycle.removeObserver(l) }
    }
    return v
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Find(app: App, go: (String) -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(Kind.ALL) }
    var days by rememberSaveable { mutableIntStateOf(0) }                 // 0: mọi lúc, -1: khoảng tự chọn
    var from by rememberSaveable { mutableStateOf<Long?>(null) }          // ngày (số thứ tự ngày), không phải thời khắc, nên đổi múi giờ vẫn đúng ngày đã chọn
    var to by rememberSaveable { mutableStateOf<Long?>(null) }            // gồm cả ngày này
    var newest by rememberSaveable { mutableStateOf(false) }
    var marked by rememberSaveable { mutableStateOf(false) }
    var reminded by rememberSaveable { mutableStateOf(false) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var source by rememberSaveable { mutableStateOf<String?>(null) }
    var dossier by rememberSaveable { mutableStateOf<String?>(null) }
    var limit by rememberSaveable(q) { mutableIntStateOf(Repo.PAGE) }
    var more by rememberSaveable { mutableStateOf(false) }
    var found by remember { mutableStateOf<Answer?>(null) }
    val scroll = rememberLazyListState()
    val ctx = LocalContext.current
    val keys = LocalSoftwareKeyboardController.current
    val unread by remember { app.repo.dao.unfinished() }.collectAsState(emptyList())
    val collections by remember { app.repo.dao.collections() }.collectAsState(emptyList())
    val tags by remember { app.repo.dao.allTags() }.collectAsState(emptyList())
    val folders by remember { app.repo.dao.folders() }.collectAsState(emptyList())
    val sources by remember { app.repo.dao.sources() }.collectAsState(emptyList())
    val focus = remember { FocusRequester() }
    val terms = remember(q) { T.terms(q) }
    fun clear() { kind = Kind.ALL; days = 0; from = null; to = null; marked = false; reminded = false; group = null; tag = null; source = null; dossier = null }
    LaunchedEffect(Unit) { if (q.isEmpty() && found == null) focus.requestFocus() }
    val (day0, zone) = today()
    val filter = Filter(kind, group, when (days) { 0 -> null; -1 -> from?.let { Days.start(LocalDate.ofEpochDay(it), zone) }; else -> Days.since(days, day0, zone) }, marked, reminded, newest, if (days == -1) to?.let { Days.start(LocalDate.ofEpochDay(it + 1), zone) } else null, tag?.let { T.index(it) }, source, dossier)
    LaunchedEffect(q, filter, limit, unread.size, unread.sumOf { it.waiting }) {
        if (terms.isEmpty() && !filter.narrows) { found = null; return@LaunchedEffect }
        if (found != null) delay(120)
        found = Answer(q, filter, app.repo.search(q, filter, limit))
    }
    /** Chỉ mở khi kết quả còn thuộc đúng từ khóa và bộ lọc đang hiện; xét lại ngay lúc chạm. */
    val ask by rememberUpdatedState(filter)
    fun open(from: Answer, x: Hit) {
        if (from.q != q || from.filter != ask) return
        app.prefs.searched(from.q)
        val at = x.full.files.firstOrNull { it.id == x.fileId }
        if (at != null && !at.isAudio) go("view:${x.full.note.id}:${at.id}:${x.page}:0:${android.net.Uri.encode(from.q)}") else go("note:${x.full.note.id}")
    }
    // Mỗi điều kiện đang bật là một chip, chạm để bỏ riêng điều kiện đó.
    val on = listOfNotNull<Pair<String, () -> Unit>>(
        if (kind != Kind.ALL) kind.label to { kind = Kind.ALL } else null,
        group?.let { g -> (collections.firstOrNull { it.id == g }?.name ?: "Nhóm") to { group = null } },
        tag?.let { "#$it" to { tag = null } },
        if (days > 0) (if (days == 365) "1 năm" else "$days ngày") to { days = 0 } else if (days == -1) span(from, to) to { days = 0; from = null; to = null } else null,
        dossier?.let { d -> (folders.firstOrNull { it.d.id == d }?.d?.name ?: "Hồ sơ") to { dossier = null } },
        source?.let { "Từ $it" to { source = null } },
        if (marked) "Ghim, yêu thích" to { marked = false } else null,
        if (reminded) "Có nhắc" to { reminded = false } else null)

    // Bảng đầy đủ của một loại điều kiện: tên bảng, các mục, mục đang chọn, việc cần làm khi chọn.
    var whole by remember { mutableStateOf<String?>(null) }
    val lists = mapOf(
        "Nhóm" to collections.filter { !it.hidden }.map { Choice(it.id, it.name, faceOf(it.name)) },
        "Hồ sơ" to folders.map { Choice(it.d.id, it.d.name, Ic.folder to Hue.INDIGO) },
        "Tag" to tags.map { Choice(it, "#$it") },
        "Nguồn lưu" to sources.map { Choice(it, it) })
    fun chosen(k: String) = when (k) { "Nhóm" -> group; "Hồ sơ" -> dossier; "Tag" -> tag; else -> source }
    fun choose(k: String, v: String?) = when (k) { "Nhóm" -> group = v; "Hồ sơ" -> dossier = v; "Tag" -> tag = v; else -> source = v }

    if (more) Sheet("Bộ lọc", { more = false }, {
        if (on.isNotEmpty()) TextButton({ clear() }) { Text("Xóa tất cả") }
        Button({ more = false }, Modifier.weight(1f).heightIn(min = 52.dp)) { Text("Xem kết quả") }
    }) {
        whole?.let { k -> PickOne(k, lists[k].orEmpty(), chosen(k), { whole = null }) { v -> choose(k, v); whole = null } }
        @Composable fun part(t: String, body: @Composable FlowRowScope.() -> Unit) { Text(t, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), content = body) }
        // Hiện vài mục hay dùng, mục đang chọn luôn có mặt. Phần còn lại nằm sau nút Xem tất cả, không mục nào bị bỏ.
        @Composable fun some(k: String) { val l = lists[k].orEmpty(); if (l.isNotEmpty()) part(k) {
            val now = chosen(k); val top = l.take(SOME).let { t -> if (now == null || t.any { it.key == now }) t else t + l.filter { it.key == now } }
            top.forEach { x -> FilterChip(x.key == now, { choose(k, if (x.key == now) null else x.key) }, { Text(x.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }) }
            if (l.size > SOME) TextButton({ whole = k }, Modifier.heightIn(min = 48.dp)) { Text("Xem tất cả (${l.size})") }
        } }
        found?.takeIf { it.q == q && it.filter == filter }?.let { Text("Đang có ${it.found.total} kết quả", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        part("Loại nội dung") { Kind.entries.forEach { k -> FilterChip(kind == k, { kind = k }, { Text(k.label) }) } }
        some("Nhóm"); some("Hồ sơ"); some("Tag")
        part("Ngày lưu, tính cả hôm nay") {
            listOf(0 to "Mọi lúc", 7 to "7 ngày", 30 to "30 ngày", 365 to "1 năm").forEach { (d, l) -> FilterChip(days == d, { days = d }, { Text(l) }) }
            FilterChip(days == -1, { pickDay(ctx, "Từ ngày") { a -> pickDay(ctx, "Đến ngày", a) { b -> val (x, y) = if (b < a) b to a else a to b; from = x.toEpochDay(); to = y.toEpochDay(); days = -1 } } }, { Text(if (days == -1) span(from, to) else "Chọn khoảng") })
        }
        some("Nguồn lưu")
        part("Khác") {
            FilterChip(marked, { marked = !marked }, { Text("Ghim, yêu thích") }); FilterChip(reminded, { reminded = !reminded }, { Text("Có nhắc") }); FilterChip(newest, { newest = !newest }, { Text("Mới nhất trước") })
        }
    }

    Column(Modifier.imePadding()) {
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).focusRequester(focus), singleLine = true, shape = RoundedCornerShape(16.dp),
            placeholder = { Text("Gõ từ còn nhớ", maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(Ic.find, null) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { app.prefs.searched(q); keys?.hide() }),
            trailingIcon = { if (q.isNotEmpty()) IconBtn(Ic.close, "Xóa từ khóa") { q = "" } })
        // Một dòng duy nhất cho bộ lọc, để kết quả còn chỗ khi bàn phím đang mở.
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            FilterChip(on.isNotEmpty(), { keys?.hide(); more = true }, { Text(if (on.isEmpty()) "Bộ lọc" else "Bộ lọc (${on.size})") }, leadingIcon = { Icon(Ic.tune, null, Modifier.size(18.dp)) })
            on.forEach { (l, off) -> InputChip(true, off, { Text(l) }, trailingIcon = { Icon(Ic.close, "Bỏ lọc $l", Modifier.size(18.dp)) }) }
            if (on.size > 1) TextButton({ clear() }) { Text("Xóa tất cả") }
            if (on.isEmpty()) listOf(Kind.IMAGE, Kind.DOC, Kind.AUDIO).forEach { k -> FilterChip(false, { kind = k }, { Text(k.label) }, leadingIcon = { val (i, h) = faceOfKind(k); Icon(i, null, Modifier.size(18.dp), tint = h.ink()) }) }
        }
        // Giữ kết quả của lượt vẽ này: danh sách vẽ trễ hơn, lúc đó từ khóa có thể đã bị xóa.
        val idle = terms.isEmpty() && !filter.narrows
        val ans = found.takeIf { !idle }
        val now = ans?.found
        val h = now?.hits
        val fresh = ans != null && ans.q == q && ans.filter == filter
        when {
            !idle && (now == null || (h!!.isEmpty() && !fresh)) -> Text("Đang tìm…", Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            now == null || h == null -> Start(app, collections, { q = it }, { dossier = it }) { group = it }
            h.isEmpty() -> Empty(if (unread.isEmpty()) "Không có kết quả" else "Chưa thấy trong phần đã đọc", if (unread.isEmpty()) (if (on.isEmpty()) "Thử từ khác hoặc ít từ hơn." else "Thử từ khác hoặc bỏ bớt bộ lọc.") else unreadText(unread) + " Từ cần tìm có thể nằm trong đó.", Ic.find) {
                if (unread.isNotEmpty()) Button({ go("unread") }) { Text("Xem tệp chưa đọc xong") }
                if (on.isNotEmpty()) OutlinedButton({ clear() }) { Text("Bỏ lọc") }
            }
            else -> LazyColumn(state = scroll, contentPadding = PaddingValues(16.dp, 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text(if (!fresh) "Đang tìm…" else if (now.parts > 0) partsText(now) else if (now.near.isEmpty()) "${now.total} kết quả" else "${now.total} kết quả gần đúng", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (fresh && now.near.isNotEmpty()) Notice("Không có ghi nhớ nào khớp đúng “${ans.q.trim()}”" + (if (on.isEmpty()) "" else " trong phạm vi đang lọc") + ". Đây là kết quả gần đúng, theo từ: ${now.near.take(4).joinToString(", ")}.", Modifier.padding(vertical = 6.dp))
                    if (fresh && now.parts > 0 && now.parts == now.total) Notice("Không có số nào đúng trọn “${ans.q.trim()}”. Các ghi nhớ dưới đây chỉ trùng một phần.", Modifier.padding(vertical = 6.dp))
                    if (unread.isNotEmpty()) UnreadLine(unread) { go("unread") } }
                items(h, { it.full.note.id }) { x ->
                    val f = x.full
                    // Đang tìm từ mới: kết quả cũ mờ đi và không bấm được.
                    Panel(Modifier.fillMaxWidth().alpha(if (fresh) 1f else 0.45f).clickable(enabled = fresh) { open(ans, x) }) {
                        Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp)) {
                            Thumb(app, f.files.firstOrNull { it.id == x.fileId } ?: f.files.firstOrNull(), iconOf(f), Modifier.size(60.dp), hueOf(f))
                            Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                                Text(marked(f.name, x.marks), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                x.snippet?.let { if (it != f.name) Text(marked(it, x.marks), maxLines = 3, overflow = TextOverflow.Ellipsis) }
                                if (x.part) Text(PART, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                                Text(listOfNotNull(x.where.ifEmpty { kindOf(f) }, day(f.note.createdAt), if (f.note.archived) "đã lưu trữ" else null).joinToString(", "), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (h.size < now.total) item { OutlinedButton({ limit += Repo.PAGE }, Modifier.fillMaxWidth()) { Text("Xem thêm, còn ${now.total - h.size}") } }
            }
        }
    }
}

/** Số mục hiện sẵn cho mỗi loại điều kiện. */
private const val SOME = 8

/** Dùng chung cho mọi chỗ hiện kết quả tìm. */
internal const val PART = "Chỉ trùng một phần số, mã"
internal fun partsText(f: Found) = if (f.parts == f.total) "${f.total} kết quả chỉ trùng một phần" else "${f.total - f.parts} kết quả khớp đủ, ${f.parts} chỉ trùng một phần"

/** Khi chưa gõ gì: từ khóa đã dùng và nhóm hay mở. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Start(app: App, collections: List<vn.tomtom.nhonhanh.data.Collection>, word: (String) -> Unit, dossier: (String) -> Unit, group: (String) -> Unit) {
    val recent by app.prefs.searches.collectAsState()
    val counts by remember { app.repo.dao.groupCounts() }.collectAsState(emptyList())
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        if (recent.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tìm gần đây", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton({ app.prefs.setSearches(emptyList()) }) { Text("Xóa hết") }
            }
            recent.forEach { t ->
                Row(Modifier.fillMaxWidth().clickable { word(t) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.history, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(t, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconBtn(Ic.close, "Xóa từ khóa $t", MaterialTheme.colorScheme.onSurfaceVariant) { app.prefs.setSearches(recent - t) }
                }
            }
        }
        val top = counts.mapNotNull { c -> collections.firstOrNull { it.id == c.id && !it.hidden } }.take(6)
        if (top.isNotEmpty()) {
            Text("Nhóm hay dùng", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { top.forEach { c -> AssistChip({ group(c.id) }, { Text(c.name) }, leadingIcon = { val (i, h) = faceOf(c.name); Icon(i, null, Modifier.size(18.dp), tint = h.ink()) }) } }
        }
        val dos by remember { app.repo.dao.folders() }.collectAsState(emptyList())
        if (dos.isNotEmpty()) {
            Text("Tìm trong hồ sơ", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { dos.take(4).forEach { x -> AssistChip({ dossier(x.d.id) }, { Text(x.d.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, leadingIcon = { Icon(Ic.folder, null, Modifier.size(18.dp), tint = Hue.INDIGO.ink()) }) } }
        }
        Text("Gõ có dấu hay không đều được. App tìm trong ghi chú, nhóm, hồ sơ, tag, link, tên tệp và chữ máy đọc được từ ảnh, PDF. Gõ sai nhẹ vẫn gợi ý kết quả gần đúng; riêng số và mã phải gõ đúng. Đặt trong ngoặc kép để tìm đúng cả cụm.", Modifier.padding(top = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun dm(t: Long) = LocalDate.ofEpochDay(t).let { "%d/%d/%02d".format(it.dayOfMonth, it.monthValue, it.year % 100) }
private fun span(a: Long?, b: Long?) = if (a == null || b == null) "Chọn khoảng" else "${dm(a)} – ${dm(b)}"
private fun pickDay(c: Context, title: String, start: LocalDate = LocalDate.now(), ok: (LocalDate) -> Unit) =
    DatePickerDialog(c, { _, y, m, d -> ok(LocalDate.of(y, m + 1, d)) }, start.year, start.monthValue - 1, start.dayOfMonth).apply { setMessage(title); datePicker.maxDate = System.currentTimeMillis() }.show()
