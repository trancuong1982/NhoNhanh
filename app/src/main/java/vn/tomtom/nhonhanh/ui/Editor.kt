package vn.tomtom.nhonhanh.ui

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
import androidx.compose.ui.platform.LocalContext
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
import vn.tomtom.nhonhanh.Import
import vn.tomtom.nhonhanh.core.Checks
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Editor(app: App, id: String, start: String = "", shared: Boolean = false, onSaved: (String) -> Unit, onClose: () -> Unit) {
    val repo = app.repo
    val ctx = LocalContext.current
    val ui = rememberCoroutineScope()
    val full by remember(id) { repo.dao.watch(id) }.collectAsState(null)
    val imports by app.imports.collectAsState()
    val imp = imports[id] ?: Import()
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
    val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { app.import(id, it) }
    fun takePhoto() {
        val dir = File(ctx.cacheDir, "cam").apply { mkdirs() }
        val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(dir, "Anh_${System.currentTimeMillis()}.jpg"))
        camera = u.toString()
        runCatching { shoot.launch(u) }.onFailure { camera = null; toast(ctx, "Máy không có app chụp ảnh") }
    }
    fun pickImages() = pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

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
            when (start) { "cam" -> takePhoto(); "image" -> pickImages(); "file" -> docs.launch(arrayOf("*/*")) }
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
        onDispose { owner.lifecycle.removeObserver(o) }
    }

    fun save() {
        if (saving) return
        saving = true
        app.scope.launch {
            val ok = runCatching { repo.save(id, title, body, tags) }
            withContext(Dispatchers.Main) {
                ok.getOrNull()?.let(onSaved) ?: run {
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
            if (imp.pending > 0 || repo.changed(id)) asking = true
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
                    if (imp.pending > 0) Text("Đang chép ${imp.pending} tệp vào máy…", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button({ save() }, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = loaded && !saving && imp.pending == 0, shape = RoundedCornerShape(14.dp)) {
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
            if (imp.errors.isNotEmpty()) Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                Column(Modifier.fillMaxWidth().padding(14.dp)) {
                    Text("${imp.errors.size} tệp chưa chép được", fontWeight = FontWeight.SemiBold)
                    imp.errors.distinct().forEach { Text(it) }
                    TextButton({ app.clearErrors(id) }) { Text("Đã hiểu") }
                }
            }
            same.firstOrNull()?.let { Notice("Tệp này đã có trong ghi nhớ “${it.name}”. Vẫn lưu mới được, máy chỉ giữ một bản tệp.") }
            OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("Nội dung, mô tả hoặc link") }, minLines = 5, shape = RoundedCornerShape(16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip({ talking = true }, { Text("Nói") }, leadingIcon = { Icon(Ic.mic, null, Modifier.size(20.dp)) })
                AssistChip({ takePhoto() }, { Text("Chụp ảnh") }, leadingIcon = { Icon(Ic.cam, null, Modifier.size(20.dp)) })
                AssistChip({ pickImages() }, { Text("Chọn ảnh") }, leadingIcon = { Icon(Ic.image, null, Modifier.size(20.dp)) })
                AssistChip({ docs.launch(arrayOf("*/*")) }, { Text("Tệp") }, leadingIcon = { Icon(Ic.file, null, Modifier.size(20.dp)) })
                AssistChip({ body = (if (body.isBlank() || body.endsWith("\n")) body else body + "\n") + Checks.OFF }, { Text("Thêm ô đánh dấu") }, leadingIcon = { Icon(Ic.check, null, Modifier.size(20.dp)) })
            }
            TextButton({ details = !details }) { Text(if (details) "Ẩn chi tiết" else "Thêm chi tiết: tiêu đề, nhóm, tag") }
            if (details) {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Tiêu đề (có thể để trống)") }, shape = RoundedCornerShape(16.dp))
                OutlinedTextField(tags, { tags = it }, Modifier.fillMaxWidth(), label = { Text("Tag, cách nhau bằng dấu phẩy") }, shape = RoundedCornerShape(16.dp))
                Text("Nhóm", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
