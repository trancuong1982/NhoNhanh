package vn.tomtom.nhonhanh.ui

import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.data.Intake
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.core.Suggest
import vn.tomtom.nhonhanh.core.Suggestion
import vn.tomtom.nhonhanh.data.Full
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Editor(app: App, id: String, start: String = "", shared: Boolean = false, onSaved: (String) -> Unit, onClose: () -> Unit) {
    val repo = app.repo
    // Nhận từ app khác khi đang bật khóa: chỉ cho thêm mới, không để lộ gì của sổ cũ.
    val bare = shared && app.lock.on
    val ctx = LocalContext.current
    val window = LocalWindowInfo.current
    val ui = rememberCoroutineScope()
    val full by remember(id) { repo.dao.watch(id) }.collectAsState(null)
    val intake by remember(id) { repo.dao.watchIntake(id) }.collectAsState(emptyList())
    val pending = intake.count { it.state == Intake.WAITING }
    val failed = intake.filter { it.state == Intake.FAILED }
    var waiting by remember(id) { mutableStateOf(false) }
    val collections by remember { repo.dao.collections() }.collectAsState(emptyList())

    var loaded by remember(id) { mutableStateOf(false) }
    var isNew by remember(id) { mutableStateOf(true) }
    var title by remember(id) { mutableStateOf("") }
    var body by remember(id) { mutableStateOf("") }
    var tags by remember(id) { mutableStateOf("") }
    var kept by remember(id) { mutableStateOf(Triple("", "", "")) }
    var talking by remember { mutableStateOf(false) }
    val same by remember(id) { repo.dao.sameFiles(id) }.collectAsState(emptyList())
    var saving by remember(id) { mutableStateOf(false) }
    var details by rememberSaveable(id) { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var camera by rememberSaveable { mutableStateOf<String?>(null) }
    var started by rememberSaveable(id) { mutableStateOf(false) }

    val shoot = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        camera?.let { if (ok) app.import(id, listOf(Uri.parse(it))) }
        camera = null
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { app.import(id, it) }
    val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) app.import(id, listOf(u)) }
    val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { app.import(id, it) }
    fun takePhoto() {
        val dir = File(ctx.cacheDir, "cam").apply { mkdirs() }
        val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(dir, "Anh_${System.currentTimeMillis()}.jpg"))
        camera = u.toString()
        runCatching { shoot.launch(u) }.onFailure { camera = null; toast(ctx, "Máy không có app chụp ảnh") }
    }
    fun pickImages() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    /** Chỉ đọc bộ nhớ tạm đúng lúc người dùng bấm Dán. */
    fun paste() {
        val c = runCatching { ctx.getSystemService(ClipboardManager::class.java).primaryClip }.getOrNull()
        val items = List(c?.itemCount ?: 0) { c!!.getItemAt(it) }
        val text = items.mapNotNull { it.text?.toString() ?: it.htmlText?.let { h -> android.text.Html.fromHtml(h, 0).toString() } }.joinToString("\n").trim()
        val files = items.mapNotNull { it.uri }.filter { it.scheme == "content" }
        if (files.isNotEmpty()) app.import(id, files)
        if (text.isNotEmpty()) body = if (body.isBlank()) text else body.trimEnd() + "\n" + text
        if (files.isEmpty() && text.isEmpty()) toast(ctx, "Chưa có gì để dán. Hãy sao chép ở app khác trước.")
    }
    val focus = remember { FocusRequester() }
    var typing by remember(id) { mutableStateOf(false) }

    LaunchedEffect(id) {
        val f = withTimeoutOrNull(5000) { repo.dao.watch(id).filterNotNull().first() }
        if (f == null || f.note.state != "draft") { onClose(); return@LaunchedEffect }
        isNew = f.note.parentId == null
        title = f.note.title
        body = f.note.body
        tags = f.tags.joinToString(", ") { it.name }
        kept = Triple(title, body, tags)
        details = details || title.isNotEmpty() || tags.isNotEmpty()
        loaded = true
        if (!started) {
            started = true
            when (start) { "cam" -> takePhoto(); "image" -> pickImages(); "pic" -> single.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)); "talk" -> talking = true; "paste" -> { withTimeoutOrNull(2000) { snapshotFlow { window.isWindowFocused }.first { it } }; paste() }; "note" -> typing = true; "file" -> docs.launch(arrayOf("*/*")) }
        }
    }

    // Lưu nháp liên tục khi gõ, và ghi ngay khi app bị ẩn hoặc máy bị khóa.
    LaunchedEffect(title, body, tags, loaded, saving) {
        val v = Triple(title, body, tags)
        if (loaded && !saving && v != kept) { delay(400); repo.typing(id, title, body, tags); kept = v }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, id) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE && loaded && !saving && Triple(title, body, tags) != kept) runBlocking { repo.typing(id, title, body, tags) }
        }
        owner.lifecycle.addObserver(o)
        // Trước khi thay sổ, app gọi hàm này để chữ đang gõ nằm trọn trong sổ cũ.
        val flush = { if (loaded && !saving && Triple(title, body, tags) != kept) runBlocking { repo.typing(id, title, body, tags) } }
        app.flushers += flush
        onDispose {
            app.flushers -= flush
            owner.lifecycle.removeObserver(o)
            // Rời màn hình bằng bất cứ đường nào (kể cả bấm thông báo) thì chữ vừa gõ cũng đã nằm trong nháp.
            if (loaded && !saving && Triple(title, body, tags) != kept) runBlocking { repo.typing(id, title, body, tags) }
        }
    }

    fun save() {
        if (saving) return
        saving = true
        app.scope.launch {
            val ok = runCatching { repo.save(id, title, body, tags) }
            // Nhận từ app khác: quyền đọc tệp mất khi màn này đóng, nên chờ chép xong rồi mới rời đi.
            val saved = ok.getOrNull()
            if (saved != null) withContext(Dispatchers.Main) { waiting = true }
            val left = if (saved == null) emptyList() else repo.dao.watchIntake(saved).first { l -> !shared || l.none { it.state == Intake.WAITING } }
            withContext(Dispatchers.Main) {
                if (saved != null) {
                    val bad = left.count { it.state == Intake.FAILED }
                    if (bad > 0) toast(ctx, "Đã lưu, nhưng $bad trên ${left.size} tệp chưa chép được. Mở ghi nhớ để chọn lại.")
                    else if (shared) toast(ctx, "Đã lưu vào Nhớ Nhanh")
                }
                saved?.let(onSaved) ?: run {
                    saving = false
                    toast(ctx, if (ok.isSuccess) "Chưa có gì để lưu" else "Chưa lưu được, nội dung vẫn còn trong nháp")
                }
            }
        }
    }
    fun leave() {
        if (saving) return
        if (!loaded) { onClose(); return }
        ui.launch {
            repo.typing(id, title, body, tags)
            if (repo.changed(id)) asking = true
            else { saving = true; app.scope.launch { repo.discard(id) }; onClose() }
        }
    }
    BackHandler { leave() }

    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(if (isNew) "Giữ lại nháp này?" else "Giữ lại phần đang sửa?") },
        text = { Text(if (isNew) "Nháp nằm ở Tổng quan để viết tiếp khi cần." else "Nếu bỏ, chữ, ảnh, tag và nhóm đều giữ như trước khi sửa.") },
        confirmButton = { TextButton({
            asking = false; onClose()
        }) { Text("Lưu nháp") } },
        dismissButton = { TextButton({ asking = false; saving = true; app.scope.launch { repo.discard(id) }; onClose() }) { Text("Bỏ") } })

    if (talking) Talk({ talking = false }) { t -> talking = false; body = if (body.isBlank()) t else body.trimEnd() + "\n" + t }

    Scaffold(
        topBar = {
            Row(Modifier.statusBarsPadding().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (isNew) "Lưu nhanh" else "Sửa ghi nhớ", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                IconBtn(Ic.close, "Đóng") { leave() }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.imePadding().navigationBarsPadding().padding(16.dp, 12.dp)) {
                    if (pending > 0) Text(if (waiting) "Đã lưu chữ, đang chép nốt $pending tệp. Đừng đóng app." else "Đang chép ${intake.size - pending}/${intake.size} tệp", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button({ save() }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = loaded && !saving, shape = RoundedCornerShape(14.dp)) {
                        Text("Lưu", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        },
    ) { pad ->
        if (loaded) Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            if (shared && full?.note?.source?.isNotEmpty() == true) Text("Nhận từ ${full!!.note.source}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            val files = full?.files.orEmpty()
            if (files.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                files.forEach { a ->
                    Column(Modifier.width(112.dp)) {
                        Box {
                            Thumb(app, a, iconOf(a), Modifier.size(112.dp))
                            FilledTonalIconButton({ app.scope.launch { repo.detach(a) } }, Modifier.align(Alignment.TopEnd).size(48.dp).padding(6.dp)) {
                                Icon(Ic.close, "Bỏ tệp ${a.name}", Modifier.size(18.dp))
                            }
                        }
                        Text(a.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Missing(app, id, intake)
            if (!bare) same.firstOrNull()?.let { Notice("Tệp này đã có trong ghi nhớ “${it.name}”. Vẫn lưu mới được, máy chỉ giữ một bản tệp.") }
            OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Nội dung, mô tả hoặc link") }, minLines = 5, shape = RoundedCornerShape(16.dp))
            // Bấm Ghi chú là gõ được ngay, không phải chạm thêm vào ô.
            LaunchedEffect(typing) { if (typing) { focus.requestFocus(); typing = false } }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ paste() }, { Text("Dán") }, leadingIcon = { Icon(Ic.paste, null, Modifier.size(20.dp)) })
                AssistChip({ talking = true }, { Text("Nói") }, leadingIcon = { Icon(Ic.mic, null, Modifier.size(20.dp)) })
                AssistChip({ takePhoto() }, { Text("Chụp ảnh") }, leadingIcon = { Icon(Ic.cam, null, Modifier.size(20.dp)) })
                AssistChip({ pickImages() }, { Text("Chọn ảnh") }, leadingIcon = { Icon(Ic.image, null, Modifier.size(20.dp)) })
                AssistChip({ docs.launch(arrayOf("*/*")) }, { Text("Tệp") }, leadingIcon = { Icon(Ic.file, null, Modifier.size(20.dp)) })
                AssistChip({ body = (if (body.isBlank() || body.endsWith("\n")) body else body + "\n") + Checks.OFF }, { Text("Thêm ô đánh dấu") }, leadingIcon = { Icon(Ic.check, null, Modifier.size(20.dp)) })
            }
            if (!bare && isNew) Hints(app, full, title, body, collections) { g, t ->
                if (g != null) ui.launch { repo.move(listOf(id), g) }
                if (t != null) tags = if (tags.isBlank()) t else tags.trimEnd(' ', ',') + ", " + t
            }
            val chosen = listOfNotNull(full?.note?.collectionId?.let { g -> collections.firstOrNull { it.id == g }?.name }?.let { "Nhóm $it" }, tags.takeIf { it.isNotBlank() }?.let { "Tag: $it" })
            if (!details && !bare && chosen.isNotEmpty()) Text(chosen.joinToString(". "), color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton({ details = !details }) { Text(if (details) "Ẩn chi tiết" else "Thêm chi tiết: tiêu đề, nhóm, tag") }
            if (details) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Tiêu đề (có thể để trống)") }, shape = RoundedCornerShape(16.dp))
                OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(), label = { Text("Tag, cách nhau bằng dấu phẩy") }, shape = RoundedCornerShape(16.dp))
                if (bare) Text("App đang bật khóa nên không hiện các nhóm đã có. Có thể xếp nhóm sau khi mở app.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Text("Nhóm", style = MaterialTheme.typography.titleSmall)
                if (!bare) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val cur = full?.note?.collectionId
                    FilterChip(cur == null, { ui.launch { repo.move(listOf(id), null) } }, { Text("Hộp đến") })
                    collections.filter { !it.hidden || it.id == cur }.forEach { c ->
                        FilterChip(cur == c.id, { ui.launch { repo.move(listOf(id), c.id) } }, { Text(c.name) })
                    }
                }
            }
        }
    }
}

/** Gợi ý nhóm và tag từ chữ vừa gõ hoặc chữ đọc được trong tệp. Chạm mới nhận, không tự điền. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hints(app: App, full: Full?, title: String, body: String, collections: List<vn.tomtom.nhonhanh.data.Collection>, take: (String?, String?) -> Unit) {
    val f = full ?: return
    val known by remember { app.repo.dao.knownTags() }.collectAsState(emptyList())
    val pieces by remember(f.note.id) { app.repo.dao.watchPieces(f.note.id) }.collectAsState(emptyList())
    var x by remember { mutableStateOf<Suggestion?>(null) }
    LaunchedEffect(title, body, pieces, known, collections, f.note.collectionId, f.tags) {
        delay(300)
        x = withContext(Dispatchers.Default) { Suggest.of(title, body, pieces.joinToString("\n") { it.text }.take(20_000), f.note.collectionId != null, f.tags.map { it.name }, known, collections.filter { !it.hidden }.map { it.name }) }
    }
    val s = x ?: return
    if (s.collection == null && s.tags.isEmpty()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        s.collection?.let { c -> SuggestionChip({ take(collections.firstOrNull { it.name == c }?.id, null); x = s.copy(collection = null) }, { Text("Gợi ý nhóm: $c") }) }
        s.tags.forEach { t -> SuggestionChip({ take(null, t); x = s.copy(tags = s.tags - t) }, { Text("Gợi ý: #$t") }) }
    }
}

/** Tệp đã giao nhưng chưa chép được. Nói rõ thiếu bao nhiêu và cho chọn lại, không bao giờ coi là đã đủ. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Missing(app: App, noteId: String, intake: List<Intake>) {
    val failed = intake.filter { it.state == Intake.FAILED }
    if (failed.isEmpty()) return
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> val i = target; if (u != null && i != null) app.scope.launch { app.repo.refill(i, u) } }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { u -> if (u.isNotEmpty()) app.scope.launch { app.repo.refillMany(noteId, u) } }
    var drop by remember { mutableStateOf(false) }
    if (drop) Confirm("Bỏ ${failed.size} tệp thiếu?", "Ghi nhớ sẽ chỉ còn ${intake.size - failed.size} trên ${intake.size} tệp và không nhắc về phần thiếu nữa.", "Bỏ ${failed.size} tệp", { drop = false }) { drop = false; app.scope.launch { app.repo.giveUp(noteId) } }
    val done = intake.count { it.state == Intake.DONE }
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text("Đã lưu $done/${intake.size} tệp, ${failed.size} tệp chưa hoàn tất", fontWeight = FontWeight.SemiBold)
            failed.take(10).forEach { i ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((i.name ?: "Tệp thứ ${i.position + 1}") + (i.size?.let { " (${bytes(it)})" } ?: ""), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        i.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }
                    TextButton({ target = i.id; one.launch(arrayOf("*/*")) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)) { Text("Chọn lại") }
                }
            }
            if (failed.size > 10) Text("và ${failed.size - 10} tệp khác")
            FlowRow {
                val c = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
                if (failed.size > 1) TextButton({ many.launch(arrayOf("*/*")) }, colors = c) { Text("Chọn nhiều tệp") }
                TextButton({ app.scope.launch { app.repo.retryIntake(noteId) } }, colors = c) { Text("Thử lại") }
                TextButton({ drop = true }, colors = c) { Text("Bỏ phần thiếu") }
            }
        }
    }
}
