package vn.tomtom.nhonhanh.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.core.Layout
import vn.tomtom.nhonhanh.core.Suggest
import vn.tomtom.nhonhanh.core.Text as T
import vn.tomtom.nhonhanh.data.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Detail(app: App, id: String, go: (String) -> Unit, back: () -> Unit, plan: Boolean = false, say: (Say) -> Unit = {}) {
    val repo = app.repo
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by remember(id) { repo.dao.watch(id) }.collectAsState(null)
    val copy by remember(id) { repo.dao.watchCopy(id) }.collectAsState(null)
    val pieces by remember(id) { repo.dao.watchPieces(id) }.collectAsState(emptyList())
    val collections by remember { repo.dao.collections() }.collectAsState(emptyList())
    var menu by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var purge by remember { mutableStateOf(false) }
    var tagging by remember { mutableStateOf(false) }
    var filing by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }
    // Mở từ Hoàn tác khi giờ nhắc cũ đã qua: đưa thẳng tới hộp chọn giờ, đúng một lần.
    var asked by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (plan && !asked) { asked = true; planning = true } }
    var ending by remember { mutableStateOf(false) }
    var preset by remember { mutableStateOf<Pair<java.time.LocalDate, Boolean>?>(null) }
    var copying by remember { mutableStateOf(false) }
    LaunchedEffect(id) { repo.dao.viewed(id, System.currentTimeMillis()) }
    var gone by remember { mutableStateOf(false) }
    LaunchedEffect(state == null) { if (state == null) { delay(1500); gone = true } }
    val f = state ?: return Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        IconBtn(Ic.back, "Quay lại") { back() }
        if (gone) Empty("Không còn ghi nhớ này", "Ghi nhớ đã bị xóa vĩnh viễn hoặc dữ liệu vừa được khôi phục từ bản khác.")
    }
    val intake by remember(id) { repo.dao.watchIntake(id) }.collectAsState(emptyList())
    val n = f.note
    val trashed = n.deletedAt != null
    fun change() = go("change:$id")

    if (moving) MoveDialog(collections, { moving = false }) { to -> moving = false; scope.launch { repo.move(listOf(id), to) } }
    if (tagging) TagDialog(app, { tagging = false }) { t -> tagging = false; app.scope.launch { repo.addTags(listOf(id), t) } }
    if (filing) FileIntoDialog(app, listOf(id), { filing = false })
    if (copying) CopyDialog(app, id, { copying = false }) { c -> toast(ctx, "Đang mở bản sao. Sửa ở đây không đổi bản cũ."); go("note:$c") }
    if (planning) PlanDialog(app, f, preset) { planning = false; preset = null }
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
                    IconBtn(if (n.favorite) Ic.star else Ic.starOff, if (n.favorite) "Bỏ yêu thích" else "Yêu thích", if (n.favorite) Hue.AMBER.ink() else off) { scope.launch { repo.edit(id) { it.copy(favorite = !it.favorite) } } }
                    IconBtn(if (n.pinned) Ic.pin else Ic.pinOff, if (n.pinned) "Bỏ ghim" else "Ghim", if (n.pinned) on else off) { scope.launch { repo.edit(id) { it.copy(pinned = !it.pinned) } } }
                    Box {
                        IconBtn(Ic.more, "Tùy chọn khác") { menu = true }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Đổi nhóm") }, { menu = false; moving = true })
                            DropdownMenuItem({ Text("Thêm vào hồ sơ") }, { menu = false; filing = true })
                            DropdownMenuItem({ Text("Thêm tag") }, { menu = false; tagging = true })
                            DropdownMenuItem({ Text("Tạo bản sao") }, { menu = false; copying = true })
                            DropdownMenuItem({ Text(if (n.isPrivate) "Cho hiện tên trong thông báo" else "Ẩn tên trong thông báo") }, { menu = false; scope.launch { repo.edit(id) { it.copy(isPrivate = !it.isPrivate) } } })
                            DropdownMenuItem({ Text(if (n.archived) "Bỏ lưu trữ" else "Lưu trữ") }, { menu = false; val was = n.archived; app.scope.launch { repo.archive(listOf(id), !was) }; say(Say(if (was) "Đã bỏ lưu trữ" else "Đã lưu trữ", "Hoàn tác" to { app.scope.launch { repo.archive(listOf(id), was) } })) })
                            DropdownMenuItem({ Text("Chuyển vào thùng rác") }, { menu = false; app.scope.launch { repo.trash(listOf(id)) }; say(Say("Đã chuyển vào thùng rác", "Hoàn tác" to { app.scope.launch { repo.restore(id) } })); back() })
                        }
                    }
                }
            }
        },
        bottomBar = {
            // Cùng nền với thanh bốn mục và thanh Lưu, để nội dung là phần nổi nhất.
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) { Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp, 8.dp).height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                val m = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp)
                val p = PaddingValues(8.dp)
                if (trashed) {
                    Button({ scope.launch { repo.recover(id) } }, m) { Text("Khôi phục") }
                    OutlinedButton({ purge = true }, m) { Text("Xóa vĩnh viễn") }
                } else {
                    TextButton({ change() }, m, contentPadding = p) { Act(Ic.edit, "Sửa") }
                    val words = listOf(n.title, n.body, f.fields.joinToString("\n") { "${it.label}: ${it.value}" }).filter { it.isNotBlank() }.joinToString("\n\n").ifEmpty { pieces.filter { it.text.isNotBlank() }.joinToString("\n\n") { it.text } }
                    TextButton({ if (words.isEmpty()) toast(ctx, "Ghi nhớ này chưa có chữ để sao chép") else copyText(ctx, words) }, m, contentPadding = p) { Act(Ic.copy, "Sao chép") }
                    TextButton({ planning = true }, m, contentPadding = p) { Act(Ic.bell, "Nhắc lại") }
                    TextButton({ sharing = true }, m, contentPadding = p) { Act(Ic.share, "Chia sẻ") }
                }
            } }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            Column {
                val shown = nameOf(app, f)
                SelectionContainer { Title(shown) }
                if (f.unnamed && shown != f.name) Text("Nhãn gợi ý từ chữ trong ảnh, chưa phải tiêu đề", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val group = collections.firstOrNull { it.id == n.collectionId }?.name ?: "Hộp đến"
                Text(listOfNotNull(group, day(n.createdAt), n.source.takeIf { it.isNotEmpty() }?.let { "từ $it" }, if (n.temp) "lưu tạm" else "lưu lâu dài").joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (f.tags.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    f.tags.forEach { Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.primaryContainer) { Text("#" + it.name, Modifier.padding(8.dp, 4.dp), style = MaterialTheme.typography.bodyMedium) } }
                }
            }
            Missing(app, id, intake)
            intake.count { it.state == Intake.WAITING }.let { if (it > 0) Text("Đang chép $it tệp vào máy", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (copy != null && !trashed) Notice("Có phần đang sửa chưa lưu.", action = "Sửa tiếp") { change() }
            if (n.temp && !trashed) Panel(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                Text("Lưu tạm đến khi hoàn thành", fontWeight = FontWeight.SemiBold)
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                    // ending: bấm dồn cũng chỉ hoàn thành và rời màn đúng một lần.
                    Button({ if (!ending) { ending = true; finishNote(app, ctx, id, go, say); back() } }, Modifier.weight(1f).fillMaxHeight()) { Text("Đã hoàn thành", textAlign = TextAlign.Center) }
                    FilledTonalButton({ keepNote(app, ctx, id, go, say) }, Modifier.weight(1f).fillMaxHeight()) { Text(KEEP, textAlign = TextAlign.Center) }
                }
            } }
            f.reminder?.plan?.takeIf { !trashed && (it.due || it.next != null) }?.let { p ->
                if (p.due) Notice("Đến lúc xem lại ghi nhớ này.", action = "Đã xem") { scope.launch { app.remind.seen(id) } }
                else Row(Modifier.clickable { planning = true }.heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Icon(Ic.bell, null, tint = MaterialTheme.colorScheme.primary); Text("Nhắc xem lại: " + whenText(p))
                }
            }
            if (Checks.has(n.body) || (n.body.isNotBlank() && n.body.trim() != f.name)) Panel(Modifier.fillMaxWidth()) {
                if (Checks.has(n.body)) Column(Modifier.padding(8.dp)) {
                    n.body.split("\n").forEachIndexed { i, l ->
                        val on = l.startsWith(Checks.ON)
                        if (on || l.startsWith(Checks.OFF)) Row(
                            Modifier.fillMaxWidth().clickable(enabled = !trashed, role = Role.Checkbox) { scope.launch { repo.toggleCheck(id, i) } }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) { Checkbox(on, null, Modifier.padding(horizontal = 12.dp)); Text(l.drop(2)) }
                        else if (l.isNotBlank()) Text(l, Modifier.padding(8.dp, 4.dp))
                    }
                } else SelectionContainer { Text(n.body, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            n.url?.let { u -> Panel(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp, 12.dp), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Ic.link, null, tint = Hue.PURPLE.ink())
                    Column(Modifier.weight(1f)) {
                        android.net.Uri.parse(u).host?.removePrefix("www.")?.let { Text(it, fontWeight = FontWeight.SemiBold) }
                        Text(u, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
                OutlinedButton({ openLink(ctx, u) }) { Text("Mở link bằng trình duyệt") }
            } } }
            FieldsPanel(app, f, pieces, trashed, { file, page -> go("view:$id:$file:$page:0:") }) { d, end -> preset = d to end; planning = true }
            // Xếp theo loại: ảnh, PDF, ghi âm, tệp khác. Chỉ ghi tên loại khi có từ hai loại trở lên.
            val parts = f.files.groupBy { if (it.isImage) 0 else if (it.isPdf) 1 else if (it.isAudio) 2 else 3 }.toSortedMap()
            parts.forEach { (k, l) ->
              if (parts.size > 1) Text(listOf("Ảnh", "PDF", "Ghi âm", "Tệp khác")[k] + " (${l.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
              if (k == 0 && l.size > 1) Photos(app, l, { a -> go("view:$id:${a.id}:0:0:") }) { a -> key(a.id) {
                  val mine = pieces.filter { it.attachmentId == a.id }
                  Read(app, a, mine, trashed) { page -> go("view:$id:${a.id}:$page:${if (mine.any { it.page == page && it.userText != null }) 2 else 1}:") }
              } } else l.forEachIndexed { i, a -> key(a.id) {
                val mine = pieces.filter { it.attachmentId == a.id }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        a.isImage || a.isPdf -> BigImage(app, a, i, l.size) { go("view:$id:${a.id}:${app.prefs.place(a.id)}:0:") }
                        a.isAudio -> Player(app, a)
                        else -> FileRow(app, a)
                    }
                    if (a.isImage || a.isPdf || a.isAudio) Read(app, a, mine, trashed) { page -> go("view:$id:${a.id}:$page:${if (mine.any { it.page == page && it.userText != null }) 2 else 1}:") }
                }
              } }
            }
            // Nội dung trước, phần máy nhận ra và gợi ý sau.
            FactsPanel(app, f, pieces, trashed, { file, page -> go("view:$id:$file:$page:0:") }) { d, end -> preset = d to end; planning = true }
            if (!trashed && !n.suggestOff) Suggestions(app, f, pieces, collections)
            if (!trashed) DossiersOf(app, id, go)
            if (!trashed) RelatedPanel(app, f, pieces) { go("note:$it") }
        }
    }
}

/** Icon trên, chữ dưới: chữ lớn 200% vẫn còn chỗ. */
@Composable
private fun Act(icon: androidx.compose.ui.graphics.vector.ImageVector, t: String) = Column(Modifier.padding(vertical = 4.dp), Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) { Icon(icon, null, Modifier.size(22.dp)); Text(t, textAlign = TextAlign.Center) }

@Composable
private fun FileRow(app: App, a: Attachment) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    Panel(Modifier.fillMaxWidth().clickable { scope.launch { runCatching { openFile(app, ctx, a) }.onFailure { toast(ctx, "Không mở được tệp") } } }) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Thumb(app, null, iconOf(a), Modifier.size(52.dp), hueOf(a))
            Column(Modifier.weight(1f)) {
                Text(a.name, fontWeight = FontWeight.Medium)
                Text("${bytes(a.size)}, chạm để mở bằng app khác", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Chữ máy đọc, tách khỏi nội dung người dùng viết. */
@Composable
private fun Read(app: App, a: Attachment, pieces: List<Piece>, locked: Boolean, open: (Int) -> Unit) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<Piece?>(null) }
    editing?.let { p -> EditText(app, a, p) { editing = null } }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    if (a.isAudio) {
        val p = pieces.firstOrNull()
        Panel(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp, 12.dp)) {
            Text("Tóm tắt", fontWeight = FontWeight.SemiBold)
            if (p?.userText != null) SelectionContainer { Text(p.userText) }
            else Text("Bản này chưa tự chép lời từ file ghi âm. File gốc vẫn giữ đủ, có thể nghe lại và viết tóm tắt để tìm kiếm.", color = soft)
            if (!locked) TextButton({ editing = p ?: Piece(a.id, 0, "manual", updatedAt = 0) }) { Text(if (p?.userText != null) "Sửa tóm tắt" else "Viết tóm tắt") }
        } }
        return
    }
    val wait = pieces.count { it.state == PageState.WAITING || it.state == PageState.READING }
    val bad = pieces.filter { it.state == PageState.FAILED }
    when (a.textState) {
        TextState.PENDING -> Text("Đang chờ đọc chữ", color = soft)
        TextState.RUNNING -> Text("Đang đọc chữ" + if (a.pages != null) " ${a.pages - wait}/${a.pages} trang" else "", color = soft)
        TextState.FAILED -> Notice("${a.textError ?: "Không đọc được chữ"}. ${if (a.isPdf) "PDF" else "Ảnh"} gốc vẫn được giữ nguyên.", action = "Đọc lại") { app.scope.launch { app.repo.readAgain(a.id) } }
        TextState.PARTIAL -> Notice(listOfNotNull(if (wait > 0) "$wait trang chưa đọc" else null, if (bad.isNotEmpty()) "không đọc được trang ${bad.take(8).joinToString(", ") { "${it.page + 1}" }}${if (bad.size > 8) "…" else ""}" else null)
            .joinToString(", ").replaceFirstChar { it.uppercase() } + ". Tìm kiếm chưa gồm các trang này.", action = if (wait > 0) "Đọc" else "Đọc lại") { app.scope.launch { app.repo.readAgain(a.id, Repo.ASKED) } }
    }
    val withText = pieces.filter { it.text.isNotBlank() }
    if (withText.isEmpty()) {
        if (a.textState == TextState.DONE) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (a.isPdf) "Máy không nhận ra chữ trong PDF này" else "Máy không nhận ra chữ trong ảnh này. Ảnh mờ hoặc nghiêng nhiều có thể vẫn có chữ.", Modifier.weight(1f), color = soft)
            if (!locked && a.isImage) TextButton({ editing = pieces.firstOrNull() ?: Piece(a.id, 0, "manual", updatedAt = 0) }) { Text("Tự nhập") }
            if (!locked) TextButton({ app.scope.launch { app.repo.readAgain(a.id) } }) { Text("Đọc lại") }
        }
        return
    }
    val p = withText.first()
    var whole by remember(p.attachmentId) { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth().clickable { open(p.page) }) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Text((if (p.userText != null) "Chữ đã sửa" else if (p.source == "pdf") "Chữ có sẵn trong PDF" else "Chữ máy đọc") + if (a.isPdf) ", trang ${p.page + 1}" else "", fontWeight = FontWeight.SemiBold)
            Text(if (whole) p.text else p.text.replace("\n", " "), Modifier.padding(top = 4.dp), maxLines = if (whole) Int.MAX_VALUE else 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                if (p.text.length > 120) TextButton({ whole = !whole }) { Text(if (whole) "Thu gọn" else "Hiện hết") }
                TextButton({ open(p.page) }) { Text(if (locked) "Xem chữ" else "Xem và sửa chữ") }
                TextButton({
                    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Nhớ Nhanh", withText.joinToString("\n\n") { it.text })); toast(ctx, "Đã sao chép")
                }) { Text("Sao chép chữ") }
            }
        }
    }
}

@Composable
private fun EditText(app: App, a: Attachment, p: Piece, close: () -> Unit) {
    var t by androidx.compose.runtime.saveable.rememberSaveable(p.attachmentId, p.page) { mutableStateOf(p.text) }
    AlertDialog(onDismissRequest = {}, title = { Text(if (a.isAudio) "Tóm tắt bản ghi âm" else "Sửa chữ máy đọc") },
        text = { OutlinedTextField(t, { t = it }, Modifier.fillMaxWidth(), minLines = 5) },
        confirmButton = { TextButton({ close(); app.scope.launch { app.repo.userText(a.id, p.page, t.trim().ifEmpty { null }) } }) { Text("Lưu") } },
        dismissButton = { Row {
            if (p.userText != null && p.machineText != null) TextButton({ close(); app.scope.launch { app.repo.userText(a.id, p.page, null) } }) { Text("Dùng bản máy đọc") }
            TextButton(close) { Text("Đóng") }
        } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Suggestions(app: App, f: Full, pieces: List<Piece>, collections: List<vn.tomtom.nhonhanh.data.Collection>) {
    val scope = rememberCoroutineScope()
    val known by remember { app.repo.dao.knownTags() }.collectAsState(emptyList())
    val x = remember(f, pieces, collections, known) {
        Suggest.of(f.note.title, f.note.body, pieces.joinToString("\n") { it.text }.take(20_000), f.note.collectionId != null, f.tags.map { it.name }, known, collections.filter { !it.hidden }.map { it.name })
    }
    if (x.title == null && x.collection == null && x.tags.isEmpty()) return
    val id = f.note.id
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Gợi ý, chạm để nhận", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ scope.launch { app.repo.edit(id) { it.copy(suggestOff = true) } } }) { Text("Ẩn gợi ý") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            x.title?.let { t -> SuggestionChip({ scope.launch { app.repo.accept(id, title = t) } }, { Text("Tiêu đề: $t") }) }
            x.collection?.let { c -> SuggestionChip({ scope.launch { app.repo.accept(id, collection = collections.first { it.name == c }.id) } }, { Text("Nhóm: $c") }) }
            x.tags.forEach { t -> SuggestionChip({ scope.launch { app.repo.accept(id, tag = t) } }, { Text("#$t") }) }
        }
    }
}

@Composable
internal fun Player(app: App, a: Attachment) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var bad by remember(a.sha256) { mutableStateOf(false) }
    val mp = remember(a.sha256) {
        runCatching { MediaPlayer().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            setDataSource(app.repo.files.file(a.sha256).path); prepare()
        } }.getOrNull().also { if (it == null) bad = true }
    }
    val len = mp?.duration?.coerceAtLeast(1) ?: 1
    // Nhớ chỗ đang nghe; nghe gần hết thì lần sau bắt đầu lại từ đầu.
    fun keep(ms: Int) = app.prefs.setPlace(a.id, if (ms > len - 3000) 0 else ms)
    DisposableEffect(mp) { onDispose { mp?.let { runCatching { keep(it.currentPosition) }; it.release() } } }
    if (bad || mp == null) { FileRow(app, a); return }
    var playing by remember(mp) { mutableStateOf(false) }
    var pos by remember(mp) { mutableIntStateOf(app.prefs.place(a.id).coerceIn(0, len)) }
    LaunchedEffect(mp) { if (pos > 0) mp.seekTo(pos.toLong(), MediaPlayer.SEEK_CLOSEST) }
    var speed by remember(mp) { mutableFloatStateOf(1f) }
    LaunchedEffect(playing) { while (playing) { pos = mp.currentPosition; if (!mp.isPlaying) { playing = false; if (len - pos < 400) pos = 0 }; delay(100) } }
    fun seek(ms: Int) { pos = ms.coerceIn(0, len); mp.seekTo(pos.toLong(), MediaPlayer.SEEK_CLOSEST) }
    Panel(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp, 12.dp)) {
            Text(a.name, fontWeight = FontWeight.Medium)
            Slider(pos.toFloat(), { seek(it.toInt()) }, valueRange = 0f..len.toFloat())
            Row { Text(clock(pos.toLong()), Modifier.weight(1f)); Text(clock(len.toLong())) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                TextButton({
                    speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; 2f -> .75f; else -> 1f }
                    if (playing) mp.playbackParams = mp.playbackParams.setSpeed(speed)
                }) { Text("${speed.toString().removeSuffix(".0").replace('.', ',')}×") }
                TextButton({ seek(pos - 10_000) }) { Text("-10 giây") }
                FilledIconButton({
                    if (playing) { mp.pause(); playing = false; keep(mp.currentPosition) } else { mp.start(); mp.playbackParams = mp.playbackParams.setSpeed(speed); playing = true }
                }, Modifier.size(56.dp)) { Icon(if (playing) Ic.pause else Ic.play, if (playing) "Dừng phát" else "Phát") }
                TextButton({ seek(pos + 10_000) }) { Text("+10 giây") }
                IconBtn(Ic.share, "Mở bằng app khác") { scope.launch { runCatching { openFile(app, ctx, a) }.onFailure { toast(ctx, "Không mở được tệp") } } }
            }
        }
    }
}

/** Nhiều ảnh: một khung, vuốt ngang qua từng ảnh. Phần chữ bên dưới luôn là của ảnh đang xem. */
@Composable
private fun Photos(app: App, l: List<Attachment>, open: (Attachment) -> Unit, words: @Composable (Attachment) -> Unit) {
    val pager = rememberPagerState { l.size }
    val now = pager.currentPage.coerceIn(l.indices)
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalPager(pager, Modifier.fillMaxWidth().height(320.dp), pageSpacing = 12.dp, key = { l.getOrNull(it)?.id ?: it }) { i -> l.getOrNull(i)?.let { a ->
            val img by rememberThumb(app, a); val b = img
            Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClickLabel = "Xem toàn màn hình") { open(a) }, Alignment.Center) {
                if (b != null) Image(b, "Ảnh ${i + 1}, ${a.name}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) else Icon(Ic.image, "Ảnh ${i + 1}, ${a.name}", Modifier.size(42.dp), tint = Hue.BLUE.ink())
            }
        } }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Ảnh ${now + 1} trên ${l.size}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ scope.launch { pager.animateScrollToPage(now - 1) } }, enabled = now > 0) { Text("Ảnh trước") }
            TextButton({ scope.launch { pager.animateScrollToPage(now + 1) } }, enabled = now < l.lastIndex) { Text("Ảnh sau") }
        }
        words(l[now])
    }
}

@Composable
private fun BigImage(app: App, a: Attachment, i: Int, count: Int, open: () -> Unit) {
    val img by rememberThumb(app, a)
    Column(Modifier.clickable(onClickLabel = "Xem toàn màn hình", onClick = open)) {
        val b = img
        if (b != null) Image(b, if (a.isPdf) "PDF ${a.name}" else "Ảnh ${i + 1}, ${a.name}", Modifier.fillMaxWidth().heightIn(max = 340.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp)))
        else Thumb(app, null, iconOf(a), Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = if (a.isPdf) "PDF ${a.name}" else "Ảnh ${i + 1}, ${a.name}" }, hueOf(a))
        val t = if (a.isPdf) a.name + (a.pages?.let { ", $it trang" } ?: "") + app.prefs.place(a.id).let { if (it > 0) " · Đọc tiếp trang ${it + 1}" else "" } else if (count > 1) "Ảnh ${i + 1} trên $count" else null
        if (t != null) Text(t, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ShareDialog(f: Full, close: () -> Unit, ok: (String, List<Attachment>) -> Unit) {
    val full = listOf(f.note.title, f.note.body, f.fields.joinToString("\n") { "${it.label}: ${it.value}" }).filter { it.isNotBlank() }.joinToString("\n\n")
    var text by remember { mutableStateOf(full.isNotEmpty()) }
    val pick = remember { mutableStateMapOf<String, Boolean>().apply { f.files.forEach { put(it.id, true) } } }
    AlertDialog(onDismissRequest = close, title = { Text("Chọn nội dung chia sẻ") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            @Composable fun line(on: Boolean, label: String, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { set(!on) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(on, null, Modifier.padding(end = 12.dp)); Text(label, maxLines = 4)
            }
            if (full.isNotEmpty()) line(text, full.take(200)) { text = it }
            f.files.forEach { a -> line(pick[a.id] == true, "${a.name} (${bytes(a.size)})") { pick[a.id] = it } }
        } },
        confirmButton = { TextButton({ ok(if (text) full else "", f.files.filter { pick[it.id] == true }) }, enabled = text || pick.values.any { it }) { Text("Tiếp tục") } },
        dismissButton = { TextButton(close) { Text("Đóng") } })
}

private class Sheet(val a: Attachment, val page: Int, val label: String)

/** Xem ảnh và PDF toàn màn hình, từng trang. Chỗ khớp từ khóa được tô nếu máy biết vị trí dòng chữ. */
@Composable
fun Viewer(app: App, id: String, fileId: String, page: Int, startTab: Int, q: String, back: () -> Unit) {
    var tab by remember { mutableIntStateOf(startTab) }
    var editing by remember { mutableStateOf<Piece?>(null) }
    val f by remember(id) { app.repo.dao.watch(id) }.collectAsState(null)
    val pieces by remember(id) { app.repo.dao.watchPieces(id) }.collectAsState(emptyList())
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    BackHandler { back() }
    // Mở thẳng từ tìm kiếm cũng tính là đã xem.
    LaunchedEffect(id) { app.repo.dao.viewed(id, System.currentTimeMillis()) }
    val note = f ?: return Box(Modifier.fillMaxSize().background(Color.Black))
    val counts by produceState<Map<String, Int>?>(null, note.files.map { it.id }) {
        value = withContext(Dispatchers.IO) { note.files.filter { it.isPdf }.associate { a -> a.id to (a.pages ?: runCatching { Pdf.pages(app.repo.files.file(a.sha256)) }.getOrDefault(0)) } }
    }
    val pages = counts ?: return Box(Modifier.fillMaxSize().background(Color.Black))
    // Ảnh vuốt qua nhau; PDF xem riêng theo trang của chính nó.
    val first = note.files.firstOrNull { it.id == fileId }
    val sheets = if (first?.isPdf == true) List(pages[first.id] ?: 0) { Sheet(first, it, "Trang ${it + 1} trên ${pages[first.id]}") }
        else note.files.filter { it.isImage }.let { l -> l.mapIndexed { i, a -> Sheet(a, 0, "${i + 1} trên ${l.size}") } }
    if (sheets.isEmpty()) {
        LaunchedEffect(Unit) { if (first != null) runCatching { openFile(app, ctx, first) }; back() }
        return
    }
    // Tìm ngay trong tệp đang xem. Chưa gõ gì thì vẫn tô theo từ khóa đã dẫn tới đây.
    var seek by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val terms = remember(q, seek) { T.terms(seek?.takeIf { it.isNotBlank() } ?: q) }
    var jump by remember { mutableStateOf(false) }
    val at = if (first?.isPdf == true) page else sheets.indexOfFirst { it.a.id == first?.id }
    val pager = rememberPagerState(at.coerceIn(sheets.indices)) { sheets.size }
    var zoomed by remember { mutableStateOf(false) }
    if (first?.isPdf == true) LaunchedEffect(pager.settledPage) { app.prefs.setPlace(first.id, pager.settledPage) }
    /** Các trang (hoặc ảnh) có đủ mọi từ đang tìm. */
    val spots = remember(pieces, terms, seek, sheets.size) {
        if (seek.isNullOrBlank() || terms.isEmpty()) emptyList() else sheets.indices.filter { i -> val t = pieces.firstOrNull { it.attachmentId == sheets[i].a.id && it.page == sheets[i].page }?.text.orEmpty(); t.isNotEmpty() && terms.all { w -> T.hits(t, listOf(w)).isNotEmpty() } }
    }
    LaunchedEffect(spots) { if (spots.isNotEmpty() && pager.currentPage !in spots) pager.scrollToPage(spots.firstOrNull { it >= pager.currentPage } ?: spots.first()) }
    if (jump) PageDialog(sheets.size, pager.currentPage, first?.isPdf == true, { jump = false }) { jump = false; scope.launch { pager.scrollToPage(it) } }
    val turns = remember { mutableStateMapOf<Int, Int>() }
    val mark = Color(0x66FFD400)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed) { p ->
            val s = sheets[p]
            var loading by remember(s.a.id, s.page) { mutableStateOf(true) }
            val img by produceState<ImageBitmap?>(null, s.a.sha256, s.page) {
                value = withContext(Dispatchers.IO) { (if (s.a.isPdf) Pdf.render(app.repo.files.file(s.a.sha256), s.page, 1600) else app.repo.files.decode(s.a.sha256, 2048))?.asImageBitmap() }
                loading = false
            }
            val boxes = remember(pieces, terms) {
                if (terms.isEmpty()) emptyList() else Layout.unpack(pieces.firstOrNull { it.attachmentId == s.a.id && it.page == s.page }?.boxes).filter { T.hits(it.text, terms).isNotEmpty() }
            }
            var scale by remember { mutableFloatStateOf(1f) }
            var off by remember { mutableStateOf(Offset.Zero) }
            LaunchedEffect(pager.settledPage) { if (pager.settledPage != p) { scale = 1f; off = Offset.Zero } else zoomed = scale > 1f }
            Box(Modifier.fillMaxSize()
                .pointerInput(s.a.id) {
                    detectTapGestures(onDoubleTap = { if (scale > 1f) { scale = 1f; off = Offset.Zero } else scale = 2.5f; zoomed = scale > 1f })
                }
                .pointerInput(s.a.id) {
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
                if (b != null) Box(Modifier.graphicsLayer(scaleX = scale, scaleY = scale, translationX = off.x, translationY = off.y, rotationZ = 90f * (turns[p] ?: 0)).aspectRatio(b.width / b.height.toFloat())) {
                    Image(b, if (s.a.isPdf) "Trang ${s.page + 1}, ${s.a.name}" else "Ảnh ${p + 1}, ${s.a.name}", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    if (boxes.isNotEmpty() && tab == 0) Canvas(Modifier.fillMaxSize()) {
                        boxes.forEach { drawRect(mark, Offset(it.l * size.width, it.t * size.height), Size((it.r - it.l) * size.width, (it.b - it.t) * size.height)) }
                    }
                } else if (loading) CircularProgressIndicator(color = Color.White)
                else Text("Máy không hiện được ${if (s.a.isPdf) "trang" else "ảnh"} này. Tệp gốc vẫn còn, có thể mở bằng app khác.", Modifier.padding(32.dp), color = Color.White, textAlign = TextAlign.Center)
            }
        }
        // Ba lớp của cùng một trang: bản gốc, chữ máy đọc, chữ người dùng sửa.
        val cur = sheets[pager.currentPage.coerceIn(sheets.indices)]
        val piece = pieces.firstOrNull { it.attachmentId == cur.a.id && it.page == cur.page }
        editing?.let { p -> EditText(app, cur.a, p) { editing = null; tab = 2 } }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC000000)).navigationBarsPadding()) {
            if (tab > 0) Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest).verticalScroll(rememberScrollState()).padding(16.dp, 12.dp)) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    val t = if (tab == 1) piece?.machineText else piece?.userText
                    if (!t.isNullOrBlank()) SelectionContainer { Text(marked(t, terms)) }
                    else Text(when {
                        tab == 2 -> "Chưa sửa. Tìm kiếm đang dùng chữ máy đọc."
                        piece?.state == PageState.FAILED -> "Máy không đọc được trang này."
                        piece == null || piece.state == PageState.WAITING || piece.state == PageState.READING -> "Trang này chưa đọc chữ."
                        else -> "Máy không nhận ra chữ trên trang này."
                    }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (note.note.deletedAt == null) Row {
                        TextButton({ editing = piece ?: Piece(cur.a.id, cur.page, "manual", updatedAt = 0) }) { Text("Sửa chữ") }
                        TextButton({ app.scope.launch { if (cur.a.isPdf) app.repo.readPage(cur.a.id, cur.page) else app.repo.readAgain(cur.a.id) }; toast(ctx, "Đang đọc lại, bản đã sửa vẫn giữ nguyên") }) { Text(if (cur.a.isPdf) "Đọc lại trang này" else "Đọc lại") }
                    }
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp, 4.dp), Arrangement.spacedBy(8.dp)) {
                listOf("Bản gốc", "Chữ máy đọc", "Chữ đã sửa").forEachIndexed { i, l ->
                    androidx.compose.material3.FilterChip(tab == i, { tab = i }, { Text(l) }, colors = FilterChipDefaults.filterChipColors(labelColor = Color.White), shape = RoundedCornerShape(12.dp))
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Color(if (seek == null) 0x99000000 else 0xE6000000)).statusBarsPadding()) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            val n = pager.currentPage.coerceIn(sheets.indices)
            IconBtn(Ic.back, "Quay lại", Color.White) { back() }
            Box(Modifier.weight(1f)) { if (sheets.size > 1) TextButton({ jump = true }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(sheets[n].label, color = Color.White) } else Text(sheets[n].label, color = Color.White) }
            if (pieces.any { it.text.isNotBlank() }) IconBtn(Ic.find, if (first?.isPdf == true) "Tìm trong PDF" else "Tìm trong ảnh", Color.White) { seek = if (seek == null) "" else null }
            IconBtn(Ic.turn, "Xoay", Color.White) { turns[n] = (turns[n] ?: 0) + 1 }
            IconBtn(Ic.share, "Mở bằng app khác", Color.White) { scope.launch { runCatching { openFile(app, ctx, sheets[n].a) }.onFailure { toast(ctx, "Không mở được tệp") } } }
          }
          seek?.let { s ->
            val focus = remember { androidx.compose.ui.focus.FocusRequester() }
            LaunchedEffect(Unit) { if (s.isEmpty()) runCatching { focus.requestFocus() } }
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(s, { seek = it }, Modifier.weight(1f).focusRequester(focus), singleLine = true, shape = RoundedCornerShape(12.dp), placeholder = { Text("Từ cần tìm", maxLines = 1) },
                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest, focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface))
                val k = spots.indexOf(pager.currentPage)
                fun to(d: Int) { if (spots.isNotEmpty()) scope.launch { pager.scrollToPage(spots[Math.floorMod((if (k < 0) 0 else k) + d, spots.size)]) } }
                TextButton({ to(-1) }, enabled = spots.size > 1) { Text("Trước", color = if (spots.size > 1) Color.White else Color.Gray) }
                TextButton({ to(1) }, enabled = spots.size > 1) { Text("Sau", color = if (spots.size > 1) Color.White else Color.Gray) }
            }
            if (s.isNotBlank()) {
                val lack = pieces.any { p -> p.state != PageState.DONE && sheets.any { it.a.id == p.attachmentId && it.page == p.page } }
                Text((if (spots.isEmpty()) "Không thấy trong phần đã đọc" else "Có ở ${spots.size} ${if (first?.isPdf == true) "trang" else "ảnh"}") + if (lack) ". Còn trang chưa đọc xong." else "", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White)
            }
          }
        }
    }
}

/** Gõ số trang để tới thẳng. */
@Composable
private fun PageDialog(size: Int, now: Int, pdf: Boolean, close: () -> Unit, ok: (Int) -> Unit) {
    val what = if (pdf) "trang" else "ảnh"
    var t by remember { mutableStateOf("${now + 1}") }
    val n = t.toIntOrNull()?.takeIf { it in 1..size }
    AlertDialog(onDismissRequest = close, title = { Text("Tới $what") }, text = {
        OutlinedTextField(t, { v -> t = v.filter { it.isDigit() }.take(5) }, singleLine = true, isError = n == null, label = { Text("Số $what, từ 1 đến $size") }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
    }, confirmButton = { TextButton({ ok(n!! - 1) }, enabled = n != null) { Text("Tới") } }, dismissButton = { TextButton(close) { Text("Đóng") } })
}
