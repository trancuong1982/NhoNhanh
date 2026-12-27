package vn.tomtom.nhonhanh.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.Prefs
import vn.tomtom.nhonhanh.RecPhase
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*
import vn.tomtom.nhonhanh.data.Collection

val LIVE = setOf(RecPhase.RECORDING, RecPhase.PAUSED, RecPhase.SAVING)

fun hueOfQuick(k: String) = when (k) { "cam", "pic" -> Hue.BLUE; "note" -> Hue.ORANGE; "talk" -> Hue.INDIGO; "rec" -> Hue.RED; "file" -> Hue.TEAL; else -> Hue.SLATE }
fun quickOf(k: String): Pair<ImageVector, String> = when (k) {
    "cam" -> Ic.cam to "Chụp ảnh"; "pic" -> Ic.image to "Chọn ảnh"; "note" -> Ic.note to "Ghi chú"; "talk" -> Ic.mic to "Nói thành chữ"
    "rec" -> Ic.audio to "Ghi âm"; "file" -> Ic.doc to "Ảnh/tệp"; else -> Ic.paste to "Dán"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Home(app: App, go: (String) -> Unit, tab: (String) -> Unit, create: (String) -> Unit, record: () -> Unit) {
    val dao = app.repo.dao
    val newest by remember { dao.newest(12) }.collectAsState(null)
    val pinned by remember { dao.pinned(4) }.collectAsState(emptyList())
    val showSeen by app.prefs.showSeen.collectAsState()
    val seen by remember { dao.seen(7) }.collectAsState(emptyList())
    val due by remember { dao.dueCount() }.collectAsState(0)
    val drafts by remember { dao.drafts() }.collectAsState(emptyList())
    val unread by remember { dao.unfinished() }.collectAsState(emptyList())
    val groups by remember { dao.groupCounts() }.collectAsState(emptyList())
    val collections by remember { dao.collections() }.collectAsState(emptyList())
    val quick by app.prefs.quick.collectAsState()
    val pins by app.prefs.pins.collectAsState()
    var adding by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    if (choosing) PinDialog(app, collections) { choosing = false }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.padding(end = 12.dp).size(36.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)), Alignment.Center) { Icon(Ic.bolt, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimary) }
                Title("Nhớ Nhanh", Modifier.weight(1f))
                IconBtn(Ic.gear, "Cài đặt") { go("settings") }
            }
            // Tìm lại là việc chính của app nên đứng đầu. Viền trung tính; viền indigo chỉ có khi đang gõ ở màn Tìm kiếm.
            Surface({ tab("find") }, Modifier.padding(top = 4.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Icon(Ic.find, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Bạn muốn tìm lại điều gì?", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        BoxWithConstraints(Modifier.padding(top = 4.dp, bottom = 4.dp)) {
            // Bốn nút một hàng; màn hẹp hoặc chữ lớn thì tự thành hai hàng.
            val two = maxWidth / 4 / LocalDensity.current.fontScale < 66.dp
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                quick.chunked(if (two) 2 else 4).forEach { line ->
                    Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                        line.forEach { k ->
                            val (i, l) = quickOf(k)
                            Box(Modifier.weight(1f)) {
                                Quick(i, l, hueOfQuick(k)) { when (k) { "rec" -> record(); "file" -> adding = true; else -> create(k) } }
                                if (k == "file") DropdownMenu(adding, { adding = false }) {
                                    DropdownMenuItem({ Text("Ảnh trong máy") }, { adding = false; create("image") }, leadingIcon = { Icon(Ic.image, null) })
                                    DropdownMenuItem({ Text("PDF, âm thanh, tệp khác") }, { adding = false; create("file") }, leadingIcon = { Icon(Ic.doc, null) })
                                }
                            }
                        }
                    }
                }
            }
        }
        val rec by app.rec.collectAsState()
        if (rec.phase in LIVE) Surface({ go("rec:${rec.noteId}") }, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Ic.audio, null)
                Text((if (rec.phase == RecPhase.PAUSED) "Đã tạm dừng ghi âm " else "Đang ghi âm ") + clock(rec.ms), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("Mở lại")
            }
        }
        // Lỗi dữ liệu đứng riêng, nổi bật hơn việc thường.
        val raw by app.rawCount.collectAsState()
        if (raw > 0) Notice("$raw bản ghi âm chưa cất được vào ghi nhớ. Tệp gốc vẫn còn trong máy.", action = "Thử lại") { app.retryRaw() }

        val all = newest
        if (all != null && all.isEmpty() && pinned.isEmpty() && seen.isEmpty()) Panel(Modifier.fillMaxWidth()) {
            Empty("Chưa có ghi nhớ nào", "Chụp màn hình ở Zalo hay Chrome, bấm Chia sẻ rồi chọn Nhớ Nhanh. Hoặc ghi ngay tại đây.", Ic.bulb, Hue.AMBER) {
                Button({ create("note") }) { Text("Lưu ghi nhớ đầu tiên") }
                TextButton({ go("guide") }) { Text("Xem hướng dẫn") }
            }
        }
        // Thứ tự: mở lại nhanh, việc đang chờ người dùng, mới lưu, rồi hồ sơ và nhóm. Mỗi ghi nhớ chỉ hiện một lần trên trang đầu.
        val open by remember { dao.openTemps() }.collectAsState(0)
        val need: @Composable () -> Unit = { Fold(app, "need", "Cần xử lý") {
            val jobs = ArrayList<Need>()
            if (due > 0) jobs += Need(Ic.bell, Hue.INDIGO, "$due ghi nhớ đến hạn xem lại", "Chạm để xem") { tab("due") }
            if (open > 0) jobs += Need(Ic.done, Hue.GREEN, "$open ghi nhớ tạm cần hoàn thành", "Chạm để xem") { tab("due") }
            drafts.firstOrNull()?.let { d ->
                jobs += Need(Ic.edit, Hue.ORANGE, if (drafts.size > 1) "${drafts.size} bản nháp chưa lưu" else "Có bản nháp chưa lưu", if (drafts.size > 1) "Chạm để chọn bản cần viết tiếp" else "Viết tiếp: ${d.name}") { if (drafts.size > 1) go("drafts") else go("edit:${d.note.id}:") }
            }
            if (unread.isNotEmpty()) jobs += Need(Ic.doc, Hue.TEAL, unreadText(unread).trimEnd('.'), "Tìm kiếm có thể chưa đủ") { go("unread") }
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onSurface) { Column {
                jobs.forEachIndexed { i, x -> if (i > 0) Split(); Line(x.icon, x.hue, x.title, x.sub, Modifier.clickable(onClick = x.open), MaterialTheme.colorScheme.surfaceContainerLowest) { Chevron(MaterialTheme.colorScheme.primary) } }
            } }
        } }
        // Việc chờ người dùng thì đứng ngay sau Vừa xem. Chỉ còn tệp máy đang đọc dở thì để cuối trang, vì đọc xong là tự hết.
        val waits = due > 0 || open > 0 || drafts.isNotEmpty()
        var whole by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        val off by app.prefs.hidden.collectAsState()
        val b = if (showSeen) seen.take(if (whole) 7 else 2) else emptyList(); val ib = b.map { it.note.id }.toSet()
        val a = if ("pin" in off) emptyList() else pinned.filter { it.note.id !in ib }.take(3); val ia = ib + a.map { it.note.id }
        val c = if ("new" in off) emptyList() else all.orEmpty().filter { it.note.id !in ia }.take(4)
        if (b.isNotEmpty()) Fold(app, "seen", "Vừa xem", if (seen.size > 2) (if (whole) "Thu bớt" else "Xem thêm") to { whole = !whole } else null) { Rows(app, b, go) { it.note.viewedAt ?: it.note.createdAt } }
        if (waits) need()
        if (c.isNotEmpty()) Fold(app, "new", "Mới lưu", "Xem tất cả" to { tab("lib") }) { Rows(app, c, go) { it.note.createdAt } }
        if (a.isNotEmpty()) Fold(app, "pin", "Đã ghim", "Xem tất cả" to { go("lib:pin") }) { Rows(app, a, go) { it.note.createdAt } }
        val folders by remember { dao.folders() }.collectAsState(emptyList())
        if ("dos" !in off) folders.filter { it.d.pinned }.take(3).let { l -> if (l.isNotEmpty()) Fold(app, "dos", "Hồ sơ đã ghim", "Tất cả hồ sơ" to { go("lib:dos") }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { l.forEach { f -> Panel { FolderRow(app, f) { go("dos:${f.d.id}") } } } }
        } }
        val names = collections.associate { it.id to it.name }
        val count = groups.associate { it.id to it.n }
        val chips = (pins ?: groups.filter { g -> g.id != null && collections.any { it.id == g.id && !it.hidden } }.take(4).map { it.id!! }).filter { it.startsWith("#") || it in names }
        val inbox = count[null] ?: 0
        if ("grp" !in off && (chips.isNotEmpty() || inbox > 0)) Fold(app, "grp", "Nhóm và tag hay dùng", "Chọn" to { choosing = true }) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chips.forEach { k -> AssistChip({ go("lib:" + if (k.startsWith("#")) "#" + T.index(k) else k) }, { Text(names[k]?.let { n -> n + (count[k]?.let { " ($it)" } ?: "") } ?: k) }, leadingIcon = { val (i, h) = names[k]?.let { faceOf(it) } ?: (Ic.tag to Hue.SLATE); Icon(i, null, Modifier.size(18.dp), tint = h.ink()) }) }
                if (inbox > 0) AssistChip({ go("lib:in") }, { Text("Dọn Hộp đến ($inbox)") }, leadingIcon = { Icon(Ic.inbox, null, Modifier.size(18.dp), tint = Hue.INDIGO.ink()) })
            }
        }
        if (!waits && unread.isNotEmpty()) need()
        // Có bản mới thì báo ở đây, không chen lên trước việc của người dùng.
        val fresh by app.update.found.collectAsState()
        fresh?.let { n -> UpdateCard(n) }
    }
}

private class Need(val icon: ImageVector, val hue: Hue, val title: String, val sub: String, val open: () -> Unit)

@Composable
private fun Quick(icon: ImageVector, label: String, hue: Hue, onClick: () -> Unit) =
    Surface(onClick, Modifier.fillMaxSize(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.heightIn(min = 84.dp).padding(4.dp, 12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Tile(icon, hue, 40.dp)
            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }

@Composable
private fun Rows(app: App, list: List<Full>, go: (String) -> Unit, at: (Full) -> Long) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { list.forEach { f ->
    Panel(Modifier.clip(RoundedCornerShape(16.dp)).clickable { go("note:${f.note.id}") }) { Row2(app, f, dots(kindOf(f), day(at(f)))) { Chevron() } }
} }

/** Một dòng chọn được, đủ cao cho ngón tay và đọc đúng bằng TalkBack. */
@Composable
fun CheckLine(on: Boolean, label: String, enabled: Boolean = true, set: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Checkbox, onClick = set).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, null, Modifier.padding(end = 12.dp), enabled = enabled); Text(label)
    }

@Composable
private fun PinDialog(app: App, collections: List<Collection>, close: () -> Unit) {
    val known by remember { app.repo.dao.allTags() }.collectAsState(emptyList())
    var q by remember { mutableStateOf("") }
    val now by app.prefs.pins.collectAsState()
    var sel by remember { mutableStateOf(now.orEmpty()) }
    AlertDialog(onDismissRequest = close, title = { Text("Ghim lên Tổng quan") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Chọn tối đa 8. Không chọn gì thì app tự hiện các nhóm dùng nhiều.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val every = collections.filter { !it.hidden }.map { it.id to it.name } + known.map { "#$it" to "#$it" }; val w = T.index(q).trim()
            if (every.size > 12) OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), singleLine = true, label = { Text("Tìm nhóm hoặc tag") })
            val fit = every.filter { (k, l) -> k in sel || w.isEmpty() || w in T.index(l) }.sortedBy { it.first !in sel }
            if (fit.size > 40) Text("Đang hiện 40 trên ${fit.size}. Gõ tên để tìm mục khác.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            fit.take(40).forEach { (k, l) ->
                CheckLine(k in sel, l, k in sel || sel.size < 8) { sel = if (k in sel) sel - k else sel + k }
            }
        }
    }, confirmButton = { TextButton({ app.prefs.setPins(sel.takeIf { it.isNotEmpty() }); close() }) { Text("Xong") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}

/** Chọn đúng bốn nút, theo thứ tự chạm. */
@Composable
fun QuickDialog(app: App, close: () -> Unit) {
    var sel by remember { mutableStateOf(app.prefs.quick.value) }
    AlertDialog(onDismissRequest = close, title = { Text("Nút ghi nhanh") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Chọn 4 nút. Thứ tự hiện theo thứ tự chọn. Đã chọn ${sel.size}/4.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Prefs.ACTIONS.forEach { k -> val at = sel.indexOf(k)
                CheckLine(at >= 0, quickOf(k).second + if (at >= 0) " (vị trí ${at + 1})" else "", at >= 0 || sel.size < 4) { sel = if (at >= 0) sel - k else sel + k }
            }
        }
    }, confirmButton = { TextButton({ app.prefs.setQuick(sel); close() }, enabled = sel.size == 4) { Text("Lưu") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}
