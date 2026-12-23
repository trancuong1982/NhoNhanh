package vn.tomtom.nhonhanh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.data.Attachment
import vn.tomtom.nhonhanh.data.Full

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Detail(app: App, id: String, go: (String) -> Unit, back: () -> Unit) {
    val repo = app.repo
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by remember(id) { repo.dao.watch(id) }.collectAsState(null)
    val collections by remember { repo.dao.collections() }.collectAsState(emptyList())
    var menu by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var purge by remember { mutableStateOf(false) }
    val f = state ?: return Box(Modifier.fillMaxSize())
    val n = f.note
    val trashed = n.deletedAt != null

    if (moving) MoveDialog(collections, { moving = false }) { to -> moving = false; scope.launch { repo.move(listOf(id), to) } }
    if (sharing) ShareDialog(f, { sharing = false }) { text, files ->
        sharing = false
        scope.launch { runCatching { share(app, ctx, text, files) }.onFailure { toast(ctx, "Không chia sẻ được") } }
    }
    if (purge) Confirm("Xóa vĩnh viễn?", "Không khôi phục được ghi nhớ này.", "Xóa vĩnh viễn", { purge = false }) { purge = false; app.scope.launch { repo.purge(id) }; back() }

    Scaffold(
        topBar = {
            Row(Modifier.statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBtn(Ic.back, "Quay lại") { back() }
                Spacer(Modifier.weight(1f))
                if (!trashed) {
                    val off = MaterialTheme.colorScheme.onSurfaceVariant
                    val on = MaterialTheme.colorScheme.primary
                    IconBtn(Ic.star, if (n.favorite) "Bỏ yêu thích" else "Yêu thích", if (n.favorite) on else off) { scope.launch { repo.edit(id) { it.copy(favorite = !it.favorite) } } }
                    IconBtn(Ic.pin, if (n.pinned) "Bỏ ghim" else "Ghim", if (n.pinned) on else off) { scope.launch { repo.edit(id) { it.copy(pinned = !it.pinned) } } }
                    Box {
                        IconBtn(Ic.more, "Tùy chọn khác") { menu = true }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Đổi nhóm") }, { menu = false; moving = true })
                            DropdownMenuItem({ Text(if (n.archived) "Bỏ lưu trữ" else "Lưu trữ") }, { menu = false; scope.launch { repo.archive(listOf(id), !n.archived) } })
                            DropdownMenuItem({ Text("Chuyển vào thùng rác") }, { menu = false; app.scope.launch { repo.trash(listOf(id)) }; toast(ctx, "Đã chuyển vào thùng rác"); back() })
                        }
                    }
                }
            }
        },
        bottomBar = {
            Row(Modifier.navigationBarsPadding().padding(16.dp, 12.dp), Arrangement.spacedBy(8.dp)) {
                val m = Modifier.weight(1f).heightIn(min = 48.dp)
                if (trashed) {
                    Button({ scope.launch { repo.restore(id) } }, m) { Text("Khôi phục") }
                    OutlinedButton({ purge = true }, m) { Text("Xóa vĩnh viễn") }
                } else {
                    FilledTonalButton({ go("edit:$id:") }, m) { Text("Sửa, thêm tệp") }
                    FilledTonalButton({ sharing = true }, m) { Text("Chia sẻ") }
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            Column {
                SelectionContainer { Text(f.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold) }
                val group = collections.firstOrNull { it.id == n.collectionId }?.name ?: "Hộp đến"
                Text(listOf(group, day(n.createdAt), n.source.takeIf { it.isNotEmpty() }?.let { "từ $it" }).filterNotNull().joinToString(", "), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (n.draftBody != null || n.draftTitle != null) Surface({ go("edit:$id:") }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                Text("Có phần đang sửa chưa lưu. Chạm để sửa tiếp.", Modifier.fillMaxWidth().padding(14.dp))
            }
            if (f.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                f.tags.forEach { Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) { Text("#" + it.name, Modifier.padding(10.dp, 6.dp)) } }
            }
            if (n.body.isNotBlank() && n.body.trim() != f.name) Panel(Modifier.fillMaxWidth()) {
                if (Checks.has(n.body)) Column(Modifier.padding(8.dp)) {
                    n.body.split("\n").forEachIndexed { i, l ->
                        val on = l.startsWith(Checks.ON)
                        if (on || l.startsWith(Checks.OFF)) Row(
                            Modifier.fillMaxWidth().clickable(enabled = !trashed, role = androidx.compose.ui.semantics.Role.Checkbox) { scope.launch { repo.toggleCheck(id, i) } }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) { Checkbox(on, null, Modifier.padding(horizontal = 10.dp)); Text(l.drop(2)) }
                        else if (l.isNotBlank()) Text(l, Modifier.padding(8.dp, 4.dp))
                    }
                } else SelectionContainer { Text(n.body, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            n.url?.let { u -> OutlinedButton({ openLink(ctx, u) }) { Icon(Ic.link, null); Spacer(Modifier.width(8.dp)); Text("Mở link bằng trình duyệt") } }
            f.files.forEachIndexed { i, a ->
                if (a.isImage) BigImage(app, a, i, f.files.size) { go("view:$id:$i") }
                else Panel(Modifier.fillMaxWidth().clickable { scope.launch { runCatching { openFile(app, ctx, a) }.onFailure { toast(ctx, "Không mở được tệp") } } }) {
                    Row(Modifier.padding(14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Thumb(app, a, iconOf(a), Modifier.size(52.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, fontWeight = FontWeight.Medium)
                            Text("${bytes(a.size)}, chạm để mở bằng app khác", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BigImage(app: App, a: Attachment, i: Int, count: Int, open: () -> Unit) {
    val img by rememberThumb(app, a)
    Column(Modifier.clickable(onClickLabel = "Xem toàn màn hình", onClick = open)) {
        val b = img
        if (b != null) Image(b, "Ảnh ${i + 1}, ${a.name}", Modifier.fillMaxWidth().heightIn(max = 340.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)))
        else Thumb(app, null, Ic.image, Modifier.fillMaxWidth().height(120.dp))
        if (count > 1) Text("Ảnh ${i + 1} trên $count", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ShareDialog(f: Full, close: () -> Unit, ok: (String, List<Attachment>) -> Unit) {
    val full = listOf(f.note.title, f.note.body).filter { it.isNotBlank() }.joinToString("\n\n")
    var text by remember { mutableStateOf(full.isNotEmpty()) }
    val pick = remember { mutableStateMapOf<String, Boolean>().apply { f.files.forEach { put(it.id, true) } } }
    AlertDialog(onDismissRequest = close, title = { Text("Chọn nội dung chia sẻ") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            @Composable fun line(on: Boolean, label: String, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { set(!on) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(on, null, Modifier.padding(end = 10.dp)); Text(label, maxLines = 4)
            }
            if (full.isNotEmpty()) line(text, full.take(200)) { text = it }
            f.files.forEach { a -> line(pick[a.id] == true, "${a.name} (${bytes(a.size)})") { pick[a.id] = it } }
        } },
        confirmButton = { TextButton({ ok(if (text) full else "", f.files.filter { pick[it.id] == true }) }, enabled = text || pick.values.any { it }) { Text("Tiếp tục") } },
        dismissButton = { TextButton(close) { Text("Đóng") } })
}

@Composable
fun Viewer(app: App, id: String, start: Int, back: () -> Unit) {
    val f by remember(id) { app.repo.dao.watch(id) }.collectAsState(null)
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    BackHandler { back() }
    val note = f ?: return Box(Modifier.fillMaxSize().background(Color.Black))
    val images = note.files.filter { it.isImage }
    if (images.isEmpty()) { LaunchedEffect(Unit) { back() }; return }
    val first = images.indexOf(note.files.getOrNull(start)).coerceAtLeast(0)
    val pager = rememberPagerState(first) { images.size }
    var zoomed by remember { mutableStateOf(false) }
    val turns = remember { mutableStateMapOf<String, Int>() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed) { p ->
            val a = images[p]
            var loading by remember(a.id) { mutableStateOf(true) }
            val img by produceState<ImageBitmap?>(null, a.sha256) {
                value = withContext(Dispatchers.IO) { app.repo.files.decode(a.sha256, 2048)?.asImageBitmap() }
                loading = false
            }
            var scale by remember { mutableFloatStateOf(1f) }
            var off by remember { mutableStateOf(Offset.Zero) }
            LaunchedEffect(pager.settledPage) { if (pager.settledPage != p) { scale = 1f; off = Offset.Zero } else zoomed = scale > 1f }
            Box(Modifier.fillMaxSize()
                .pointerInput(a.id) {
                    detectTapGestures(onDoubleTap = { if (scale > 1f) { scale = 1f; off = Offset.Zero } else scale = 2.5f; zoomed = scale > 1f })
                }
                .pointerInput(a.id) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val e = awaitPointerEvent()
                            if (e.changes.count { it.pressed } > 1 || scale > 1f) {
                                scale = (scale * e.calculateZoom()).coerceIn(1f, 8f)
                                val max = Offset(size.width * (scale - 1) / 2, size.height * (scale - 1) / 2)
                                val o = off + e.calculatePan()
                                off = Offset(o.x.coerceIn(-max.x, max.x), o.y.coerceIn(-max.y, max.y))
                                zoomed = scale > 1f
                                e.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (e.changes.any { it.pressed })
                    }
                }, Alignment.Center) {
                val b = img
                if (b != null) Image(b, "Ảnh ${p + 1}, ${a.name}", Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = off.x, translationY = off.y, rotationZ = 90f * (turns[a.id] ?: 0)))
                else if (loading) CircularProgressIndicator(color = Color.White)
                else Text("Máy không hiện được ảnh này. Tệp gốc vẫn còn, anh có thể mở bằng app khác.", Modifier.padding(32.dp), color = Color.White, textAlign = TextAlign.Center)
            }
        }
        Row(Modifier.fillMaxWidth().background(Color(0x99000000)).statusBarsPadding(), verticalAlignment = Alignment.CenterVertically) {
            val a = images[pager.currentPage.coerceIn(images.indices)]
            IconBtn(Ic.back, "Quay lại", Color.White) { back() }
            Text("${pager.currentPage + 1} trên ${images.size}", Modifier.weight(1f), color = Color.White)
            IconBtn(Ic.turn, "Xoay ảnh", Color.White) { turns[a.id] = (turns[a.id] ?: 0) + 1 }
            IconBtn(Ic.share, "Mở bằng app khác", Color.White) { scope.launch { runCatching { openFile(app, ctx, a) }.onFailure { toast(ctx, "Không mở được tệp") } } }
        }
    }
}
