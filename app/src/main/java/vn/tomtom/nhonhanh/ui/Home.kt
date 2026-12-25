package vn.tomtom.nhonhanh.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

fun hueOfQuick(k: String) = when (k) { "cam" -> Hue.BLUE; "pic" -> Hue.TEAL; "note" -> Hue.ORANGE; "talk" -> Hue.PURPLE; "rec" -> Hue.RED; "file" -> Hue.GREEN; else -> Hue.SLATE }
fun quickOf(k: String): Pair<ImageVector, String> = when (k) {
    "cam" -> Ic.cam to "Chụp ảnh"; "pic" -> Ic.image to "Chọn ảnh"; "note" -> Ic.note to "Ghi chú"; "talk" -> Ic.mic to "Nói thành chữ"
    "rec" -> Ic.audio to "Ghi âm"; "file" -> Ic.file to "Thêm tệp"; else -> Ic.paste to "Dán"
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

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 96.dp), Arrangement.spacedBy(16.dp)) {
        Column(Modifier.padding(top = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Nhớ Nhanh", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconBtn(Ic.gear, "Cài đặt") { go("settings") }
            }
            // Tìm lại là việc chính của app nên đứng đầu và nổi nhất.
            Surface({ tab("find") }, Modifier.padding(top = 4.dp), shape = RoundedCornerShape(22.dp), color = Hue.INDIGO.solid) {
                // Chữ lớn thì bỏ dòng dẫn và viền dày, nhường chỗ cho nội dung.
                val big = LocalDensity.current.fontScale > 1.3f
                Column(Modifier.background(Brand).padding(if (big) 6.dp else 16.dp), Arrangement.spacedBy(12.dp)) {
                    if (!big) Text("Tìm trong ghi chú, ảnh, PDF", color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(16.dp)).heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Icon(Ic.find, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Bạn muốn tìm lại điều gì?", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        BoxWithConstraints {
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
                                    DropdownMenuItem({ Text("Nhiều ảnh trong máy") }, { adding = false; create("image") }, leadingIcon = { Icon(Ic.image, null) })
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
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Ic.audio, null)
                Text((if (rec.phase == RecPhase.PAUSED) "Đã tạm dừng ghi âm " else "Đang ghi âm ") + clock(rec.ms), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                Text("Mở lại")
            }
        }
        // Lỗi dữ liệu đứng riêng, nổi bật hơn việc thường.
        val raw by app.rawCount.collectAsState()
        if (raw > 0) Notice("$raw bản ghi âm chưa cất được vào ghi nhớ. Tệp gốc vẫn còn trong máy.", action = "Thử lại") { app.retryRaw() }

        // Mỗi ghi nhớ chỉ hiện một lần trên trang đầu.
        val b = if (showSeen) seen.take(2) else emptyList(); val ib = b.map { it.note.id }.toSet()
        val a = pinned.filter { it.note.id !in ib }.take(3); val ia = ib + a.map { it.note.id }
        if (b.isNotEmpty()) Section(app, "Tiếp tục", b, go, { it.note.viewedAt ?: it.note.createdAt })
        if (due > 0 || drafts.isNotEmpty() || unread.isNotEmpty()) Column {
            Head("Cần xử lý")
            val jobs = ArrayList<Need>()
            if (due > 0) jobs += Need(Ic.bell, Hue.AMBER, "$due ghi nhớ đến hạn xem lại", "Chạm để xem") { tab("due") }
            drafts.firstOrNull()?.let { d ->
                jobs += Need(Ic.edit, Hue.ORANGE, if (drafts.size > 1) "${drafts.size} bản nháp chưa lưu" else "Có bản nháp chưa lưu", if (drafts.size > 1) "Chạm để chọn bản cần viết tiếp" else "Viết tiếp: ${d.name}") { if (drafts.size > 1) go("drafts") else go("edit:${d.note.id}:") }
            }
            if (unread.isNotEmpty()) jobs += Need(Ic.doc, Hue.TEAL, unreadText(unread).trimEnd('.'), "Tìm kiếm có thể chưa đủ") { go("unread") }
            Panel { jobs.forEachIndexed { i, x -> if (i > 0) Split(); Line(x.icon, x.hue, x.title, x.sub, Modifier.clickable(onClick = x.open)) { Chevron() } } }
        }
        // Có bản mới thì báo ở đây, không chen lên trước việc của người dùng.
        val fresh by app.update.found.collectAsState()
        fresh?.let { n -> UpdateCard(n) }
        val all = newest ?: return@Column
        if (all.isEmpty() && pinned.isEmpty() && seen.isEmpty()) {
            Panel(Modifier.fillMaxWidth()) {
                Empty("Chưa có ghi nhớ nào", "Chụp màn hình ở Zalo hay Chrome, bấm Chia sẻ rồi chọn Nhớ Nhanh. Hoặc ghi ngay tại đây.", Ic.bulb, Hue.AMBER) {
                    Button({ create("note") }) { Text("Lưu ghi nhớ đầu tiên") }
                }
            }
            return@Column
        }
        val folders by remember { dao.folders() }.collectAsState(emptyList())
        folders.filter { it.d.pinned }.take(3).let { l -> if (l.isNotEmpty()) Column {
            Row(verticalAlignment = Alignment.CenterVertically) { Head("Hồ sơ đã ghim", Modifier.weight(1f)); TextButton({ go("lib:dos") }) { Text("Tất cả hồ sơ") } }
            Panel { l.forEachIndexed { i, f -> if (i > 0) HorizontalDivider(Modifier.padding(start = 82.dp), color = MaterialTheme.colorScheme.outlineVariant); FolderRow(app, f) { go("dos:${f.d.id}") } } }
        } }
        val names = collections.associate { it.id to it.name }
        val count = groups.associate { it.id to it.n }
        val chips = (pins ?: groups.filter { g -> g.id != null && collections.any { it.id == g.id && !it.hidden } }.take(4).map { it.id!! }).filter { it.startsWith("#") || it in names }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) { Head("Nhóm và tag hay dùng", Modifier.weight(1f)); TextButton({ choosing = true }) { Text("Chọn") } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chips.forEach { k -> AssistChip({ go("lib:" + if (k.startsWith("#")) "#" + T.index(k) else k) }, { Text(names[k]?.let { n -> n + (count[k]?.let { " ($it)" } ?: "") } ?: k) }, leadingIcon = { val (i, h) = names[k]?.let { faceOf(it) } ?: (Ic.tag to Hue.SLATE); Icon(i, null, Modifier.size(18.dp), tint = h.ink()) }) }
                val inbox = count[null] ?: 0
                if (inbox > 0) AssistChip({ go("lib:in") }, { Text("Dọn Hộp đến ($inbox)") }, leadingIcon = { Icon(Ic.inbox, null, Modifier.size(18.dp), tint = Hue.INDIGO.ink()) })
            }
        }
        val c = all.filter { it.note.id !in ia }.take(5)
        if (a.isNotEmpty()) Section(app, "Đã ghim", a, go, { it.note.createdAt }) { go("lib:pin") }
        if (c.isNotEmpty()) Section(app, "Mới lưu", c, go, { it.note.createdAt }) { tab("lib") }
    }
}

private class Need(val icon: ImageVector, val hue: Hue, val title: String, val sub: String, val open: () -> Unit)

@Composable
private fun Quick(icon: ImageVector, label: String, hue: Hue, onClick: () -> Unit) =
    Surface(onClick, Modifier.fillMaxSize(), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.heightIn(min = 84.dp).padding(4.dp, 12.dp), Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
            Tile(icon, hue, 44.dp)
            Text(label, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }

@Composable
private fun Section(app: App, title: String, list: List<Full>, go: (String) -> Unit, at: (Full) -> Long, all: (() -> Unit)? = null) = Column {
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Head(title, Modifier.weight(1f))
        if (all != null) TextButton(all) { Text("Xem tất cả") }
    }
    Panel { list.forEachIndexed { i, f ->
        if (i > 0) HorizontalDivider(Modifier.padding(start = 78.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row2(app, f, "${kindOf(f)}, ${day(at(f))}", Modifier.clickable { go("note:${f.note.id}") })
    } }
}

/** Một dòng chọn được, đủ cao cho ngón tay và đọc đúng bằng TalkBack. */
@Composable
fun CheckLine(on: Boolean, label: String, enabled: Boolean = true, set: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Checkbox, onClick = set).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, null, Modifier.padding(end = 10.dp), enabled = enabled); Text(label)
    }

@Composable
private fun PinDialog(app: App, collections: List<Collection>, close: () -> Unit) {
    val known by remember { app.repo.dao.knownTags() }.collectAsState(emptyList())
    val now by app.prefs.pins.collectAsState()
    var sel by remember { mutableStateOf(now.orEmpty()) }
    AlertDialog(onDismissRequest = close, title = { Text("Ghim lên Tổng quan") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Chọn tối đa 8. Không chọn gì thì app tự hiện các nhóm dùng nhiều.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            (collections.filter { !it.hidden }.map { it.id to it.name } + known.take(40).map { "#$it" to "#$it" }).forEach { (k, l) ->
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
