package vn.tomtom.nhonhanh.ui

import android.content.ClipboardManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import vn.tomtom.nhonhanh.SaveState
import vn.tomtom.nhonhanh.data.Intake
import vn.tomtom.nhonhanh.core.Checks
import vn.tomtom.nhonhanh.core.Fact
import vn.tomtom.nhonhanh.core.Form
import vn.tomtom.nhonhanh.core.Suggest
import vn.tomtom.nhonhanh.core.Suggestion
import vn.tomtom.nhonhanh.data.Full
import java.io.File

/** Phần đang gõ trên màn, so với phần đã cất vào nháp. */
private data class Typed(val title: String, val body: String, val tags: String, val fields: Map<String, String>, val taken: Map<String, Fact> = emptyMap())

private const val TEMP = "Lưu tạm đến khi hoàn thành"
/** Lưu xong nhưng thiếu tệp: got trên all tệp vào được. */
private data class Part(val got: Int, val all: Int, val plan: vn.tomtom.nhonhanh.core.Plan?)
/** Lịch vừa chọn trên màn soạn chỉ có giờ gốc, kiểu lặp và múi giờ. */
private val WISH = androidx.compose.runtime.saveable.listSaver<vn.tomtom.nhonhanh.core.Plan?, String>({ p -> if (p?.at == null) emptyList() else listOf("${p.base}", p.repeat.name, "${p.at}", p.zone) },
    { l -> vn.tomtom.nhonhanh.core.Plan(l[0].toLong(), vn.tomtom.nhonhanh.core.Repeat.valueOf(l[1]), l[2].toLong(), zone = l[3]) })
private fun held(f: Full, wish: vn.tomtom.nhonhanh.core.Plan?, temp: Boolean) = f.copy(note = f.note.copy(temp = temp), reminder = if (wish == null) f.reminder else vn.tomtom.nhonhanh.data.Reminder.of(f.note.id, wish))

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Editor(app: App, id: String, start: String = "", shared: Boolean = false, note: String? = null, onPlan: (vn.tomtom.nhonhanh.core.Plan) -> Unit = {}, onSaved: (String) -> Unit, onClose: () -> Unit) {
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
    var fields by remember(id) { mutableStateOf(emptyMap<String, String>()) }
    /** Ô nào vừa nhận từ gợi ý nào, để nhớ nguồn. Đã cất vào nháp rồi thì nguồn nằm trong nháp. */
    var taken by remember(id) { mutableStateOf(emptyMap<String, Fact>()) }
    var kept by remember(id) { mutableStateOf(Typed("", "", "", emptyMap())) }
    var talking by remember { mutableStateOf(false) }
    var peek by rememberSaveable(id) { mutableStateOf<String?>(null) }   // tệp đang xem thử
    var filing by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }
    val same by remember(id) { repo.dao.sameFiles(id) }.collectAsState(emptyList())
    // Việc lưu thuộc về nháp, không thuộc về màn hình: dựng lại màn hay mở màn khác vẫn thấy đúng trạng thái.
    val op = app.saves.collectAsState().value[id]
    val saving = op?.busy == true
    var closing by remember(id) { mutableStateOf(false) }
    val lock = saving || closing || app.changing.collectAsState().value
    var error by rememberSaveable(id) { mutableStateOf<String?>(null) }   // màn hình dựng lại thì vẫn thấy là chưa lưu
    var slow by remember(id) { mutableStateOf(false) }
    var details by rememberSaveable(id) { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var camera by rememberSaveable { mutableStateOf<String?>(null) }
    var started by rememberSaveable(id) { mutableStateOf(false) }

    val shoot = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        camera?.let { if (ok) app.import(id, listOf(Uri.parse(it))) }
        camera = null
    }
    val gallery = rememberOpening()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { gallery.end(); if (it.isNotEmpty()) app.import(id, it) }
    val single = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> gallery.end(); if (u != null) app.import(id, listOf(u)) }
    val docs = rememberPicker { app.import(id, it) }
    // Sắp thêm ảnh hay tệp thì hạ bàn phím, để lúc quay lại thấy ngay tệp vừa thêm.
    val focusing = androidx.compose.ui.platform.LocalFocusManager.current
    fun takePhoto() {
        focusing.clearFocus()
        val dir = File(ctx.cacheDir, "cam").apply { mkdirs() }
        val u = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", File(dir, "Anh_${System.currentTimeMillis()}.jpg"))
        camera = u.toString()
        runCatching { shoot.launch(u) }.onFailure { camera = null; toast(ctx, "Máy không có app chụp ảnh") }
    }
    val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    /** Mở thư viện ảnh. Đang mở rồi thì bấm thêm không mở chồng; máy không có thì chuyển sang chọn tệp. */
    fun openGallery(open: () -> Unit) { if (gallery.step == Opening.Step.WAIT) return; focusing.clearFocus(); gallery.begin(); if (runCatching(open).isFailure) { gallery.end(); docs.open() } }
    fun pickImages() = openGallery { pick.launch(images) }
    fun pickFiles() { focusing.clearFocus(); docs.open() }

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
        if (app.saves.value[id]?.busy == true) return@LaunchedEffect    // vừa lưu xong, để phần nhận kết quả bên dưới xử lý
        if (f == null || f.note.state != "draft") { onClose(); return@LaunchedEffect }
        isNew = f.note.parentId == null
        title = f.note.title
        body = f.note.body
        tags = f.tags.joinToString(", ") { it.name }
        fields = f.fields.associate { it.key to it.value }
        kept = Typed(title, body, tags, fields)
        // Ghi nhớ mới luôn mở gọn: chỉ cần nội dung và nút Lưu. Sửa ghi nhớ cũ thì thấy ngay phần đã điền.
        details = details || !isNew && (title.isNotEmpty() || tags.isNotEmpty())
        loaded = true
        if (!started) {
            started = true
            when (start) { "cam" -> takePhoto(); "image" -> pickImages(); "pic" -> openGallery { single.launch(images) }; "talk" -> talking = true; "paste" -> { withTimeoutOrNull(2000) { snapshotFlow { window.isWindowFocused }.first { it } }; paste() }; "note" -> typing = true; "file" -> pickFiles() }
        }
    }

    // Lưu nháp liên tục khi gõ, và ghi ngay khi app bị ẩn hoặc máy bị khóa.
    LaunchedEffect(title, body, tags, fields, taken, loaded, lock) {
        val v = Typed(title, body, tags, fields, taken)
        if (loaded && !lock && v != kept) { delay(400); runCatching { repo.typing(id, v.title, v.body, v.tags, v.fields, v.taken); kept = v }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it } }   // máy đầy thì không dừng app; lần cất sau hoặc nút Lưu sẽ thử lại
    }
    /**
     * Cất ngay chữ chưa kịp vào nháp. Gọi trên luồng chính nên chỉ đợi tối đa một giây; việc ghi vẫn chạy tiếp ngoài màn hình.
     * Đang đổi sổ thì không đợi: phần đổi sổ sẽ đợi việc ghi này xong rồi mới đóng van.
     */
    fun keep() {
        if (!loaded || closing || app.saves.value[id]?.busy == true) return
        val v = Typed(title, body, tags, fields, taken); val old = kept
        if (v == old) return
        kept = v
        val j = app.write { runCatching { repo.typing(id, v.title, v.body, v.tags, v.fields, v.taken) }.onFailure { kept = old } }
        if (!app.changing.value) runBlocking { withTimeoutOrNull(1000) { j.join() } }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, id) {
        val o = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) keep()
        }
        owner.lifecycle.addObserver(o)
        // Trước khi thay sổ, app gọi hàm này để chữ đang gõ nằm trọn trong sổ cũ.
        val flush = { keep() }
        app.flushers += flush
        onDispose {
            app.flushers -= flush
            owner.lifecycle.removeObserver(o)
            // Rời màn hình bằng bất cứ đường nào (kể cả bấm thông báo) thì chữ vừa gõ cũng đã nằm trong nháp.
            keep()
        }
    }

    /** Cất chữ đang gõ trước rồi mới đổi mẫu, để không ô nào vừa điền bị bỏ sót. */
    fun form(f: Form?) { val v = Typed(title, body, tags, fields, taken); ui.launch { repo.typing(id, v.title, v.body, v.tags, v.fields, v.taken); repo.form(id, f) } }
    // Giờ nhắc của lần Lưu & nhắc chưa thành công. Bình thường nó đã nằm trong nháp; giữ thêm ở đây cho trường hợp cả nháp cũng không ghi được.
    var wish by rememberSaveable(id, stateSaver = WISH) { mutableStateOf<vn.tomtom.nhonhanh.core.Plan?>(null) }
    val stored = full?.reminder?.plan
    LaunchedEffect(stored, wish) { if (wish != null && stored == wish) wish = null }
    // Chế độ lưu đi cùng giờ nhắc theo đúng cách đó.
    var wishTemp by rememberSaveable(id) { mutableStateOf<Boolean?>(null) }
    val kind = full?.note?.temp
    LaunchedEffect(kind, wishTemp) { if (wishTemp != null && kind == wishTemp) wishTemp = null }
    val temp = wishTemp ?: kind ?: false
    var modes by remember { mutableStateOf(false) }
    val plan = (wish ?: stored)?.takeIf { it.next != null && isNew }
    var late by rememberSaveable(id) { mutableStateOf(false) }
    var alarm by rememberSaveable(id) { mutableStateOf(false) }
    fun save(p: vn.tomtom.nhonhanh.core.Plan? = wish, t: Boolean? = wishTemp) {
        if (!loaded || lock) return
        error = null
        // Giờ đã chọn mà nay đã qua thì hỏi lại, không lặng lẽ bỏ và cũng không báo ngay lập tức.
        if (((p ?: plan)?.next ?: Long.MAX_VALUE) <= System.currentTimeMillis()) { focusing.clearFocus(); late = true; alarm = true; return }
        app.save(id, title, body, tags, shared, fields, taken, p, t)
    }
    fun noFiles(n: Int) = "Chưa lưu: " + (if (n > 1) "cả $n tệp đều" else "tệp") + " không chép được. Hãy chọn lại tệp ở trên" + if (shared) ", hoặc chia sẻ lại từ app kia." else "."
    /** Chưa có gì để lưu thì báo ngay, không mời chọn giờ rồi mới báo. */
    fun saveAndRemind() {
        if (!loaded || lock) return
        if (title.isBlank() && body.isBlank() && full?.files.isNullOrEmpty() && intake.isEmpty() && fields.values.all { it.isBlank() }) { error = "Chưa có gì để lưu"; return }
        if (body.isBlank() && full?.files.isNullOrEmpty() && fields.values.all { it.isBlank() } && failed.isNotEmpty() && pending == 0) { error = noFiles(failed.size); return }
        error = null; focusing.clearFocus(); late = false; alarm = true
    }
    var part by remember(id) { mutableStateOf<Part?>(null) }
    LaunchedEffect(op?.no) { slow = false; if (op != null) { delay(3000); slow = true } }
    // Nhận kết quả của đúng lần lưu này. Màn đã đổi thì hàm này không còn chạy, và Main nhận thay mà không đóng màn nào.
    LaunchedEffect(op?.no, op?.state) {
        val o = op ?: return@LaunchedEffect
        when (o.state) {
            SaveState.SAVING -> {}
            SaveState.DONE -> {
                // Nhận từ app khác: quyền đọc tệp mất khi màn này đóng, nên chờ chép xong rồi mới rời đi.
                waiting = true
                val left = if (shared) repo.dao.watchIntake(o.saved!!).first { l -> l.none { it.state == Intake.WAITING } } else repo.dao.intakeOf(o.saved!!)
                val bad = left.count { it.state == Intake.FAILED }
                // Lưu thiếu thì phải thấy và bấm Đóng mới rời màn. Chưa bấm thì kết quả vẫn để đó, màn hình dựng lại sẽ hiện lại.
                if (bad > 0 && shared) { part = Part(left.size - bad, left.size, o.plan ?: repo.dao.get(o.saved!!)?.reminder?.plan); return@LaunchedEffect }
                if (!app.take(o)) return@LaunchedEffect
                closing = true
                if (bad > 0) toast(ctx, "Đã lưu, còn $bad trên ${left.size} tệp chưa chép được. Mở ghi nhớ để chọn lại.")
                else if (shared) toast(ctx, "Đã lưu vào Nhớ Nhanh" + (o.plan?.let { ", sẽ nhắc ${whenText(it)}" } ?: ""))
                o.plan?.let(onPlan)
                onSaved(o.saved!!)
            }
            SaveState.EMPTY -> if (app.take(o)) error = "Chưa có gì để lưu"
            SaveState.FAILED -> if (app.take(o)) { wish = o.plan; wishTemp = o.temp; error = "Chưa lưu được. Nội dung vẫn còn ở đây, hãy kiểm tra dung lượng máy rồi bấm Lưu lại." + if (o.plan != null) " Giờ nhắc đã chọn vẫn được giữ." else "" }
            SaveState.NOFILES -> { val n = repo.dao.intakeOf(id).count { it.state == Intake.FAILED }; if (app.take(o)) { wish = o.plan; wishTemp = o.temp; error = noFiles(n) + if (o.plan != null) " Chưa hẹn nhắc, giờ đã chọn vẫn được giữ." else "" } }
        }
    }
    fun leave() {
        // Đang lưu mà muốn đi: việc lưu vẫn chạy tiếp và app sẽ báo kết quả. Riêng nhận từ app khác phải ở lại cho tới khi chép xong tệp.
        if (saving) { if (!shared) onClose(); return }
        if (closing) return
        if (!loaded) { onClose(); return }
        ui.launch {
            // Không cất được (máy đầy) thì ở lại màn này, chữ và giờ nhắc vẫn còn.
            if (runCatching { repo.typing(id, title, body, tags, fields, taken); wish?.let { repo.remind(id, it, wishTemp) } }.isFailure) { error = "Chưa cất được nháp. Hãy kiểm tra dung lượng máy rồi thử lại."; return@launch }
            if (repo.changed(id)) asking = true
            else { closing = true; app.scope.launch { repo.discard(id) }; onClose() }
        }
    }
    BackHandler { leave() }

    part?.let { p ->
        fun done() { val o = op; part = null; closing = true; if (o != null && app.take(o)) onSaved(o.saved!!) else onClose() }
        AlertDialog(onDismissRequest = ::done, title = { Text("Mới lưu được một phần") }, text = {
            Text((if (p.got > 0) "Đã lưu ${p.got} trên ${p.all} tệp. Còn ${p.all - p.got} tệp chưa chép được." else "Đã lưu phần chữ. " + (if (p.all > 1) "Cả ${p.all} tệp" else "Tệp gửi kèm") + " chưa chép được.") +
                " Mở ghi nhớ trong Nhớ Nhanh để chọn lại, hoặc chia sẻ lại từ app kia." + (p.plan?.takeIf { it.next != null }?.let { "\n\nGhi nhớ này vẫn được nhắc ${whenText(it)}." } ?: ""))
        }, confirmButton = { TextButton(::done) { Text("Đóng") } })
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(if (isNew) "Giữ lại nháp này?" else "Giữ lại phần đang sửa?") },
        text = { Text(if (isNew) "Nháp nằm ở Tổng quan để viết tiếp khi cần." else "Nếu bỏ, chữ, ảnh, tag và nhóm đều giữ như trước khi sửa.") },
        confirmButton = { TextButton({
            asking = false; onClose()
        }) { Text("Lưu nháp") } },
        dismissButton = { TextButton({ asking = false; closing = true; app.scope.launch { repo.discard(id) }; onClose() }) { Text("Bỏ") } })

    if (filing) FileIntoDialog(app, listOf(id), { filing = false })
    // Lịch nhắc nằm sẵn trong nháp, chỉ bắt đầu chạy khi đã bấm Lưu.
    if (planning) full?.let { f -> PlanDialog(app, held(f, wish, temp), chosen = { wish = null; wishTemp = null }) { planning = false } }
    // Chọn giờ trước khi lưu. Quay lại thì chưa có gì được lưu hay hẹn, nội dung đang nhập còn nguyên.
    if (alarm && loaded) full?.let { f -> PlanDialog(app, held(f, wish, temp), save = { p, t -> save(p, t) }, skip = if (late) ({ wish = null; ui.launch { repo.remind(id, null); if (!lock) app.save(id, title, body, tags, shared, fields, taken, temp = wishTemp) }; Unit }) else null) { alarm = false } }
    if (modes) AlertDialog({ modes = false }, { TextButton({ modes = false }) { Text("Xong") } }, title = { Text("Chế độ lưu") }, text = { ModeRows(temp) { t -> wishTemp = null; ui.launch { repo.mode(id, t) } } })
    // Xem thử ảnh hoặc PDF trước khi lưu. Màn soạn vẫn nằm đó: chữ đang gõ, giờ nhắc, chỗ cuộn đều còn khi quay lại.
    val scroll = rememberScrollState()
    val looking = peek?.let { k -> full?.files?.firstOrNull { it.id == k } }
    if (looking != null && !saving) { Viewer(app, id, looking.id, app.prefs.place(looking.id), 0, "") { peek = null }; return }
    if (talking) Talk({ talking = false }) { t -> talking = false; body = if (body.isBlank()) t else body.trimEnd() + "\n" + t }

    Scaffold(
        topBar = {
            Row(Modifier.statusBarsPadding().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Title(if (isNew) "Lưu nhanh" else "Sửa ghi nhớ", Modifier.weight(1f))
                IconBtn(Ic.close, "Đóng") { leave() }
            }
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Column(Modifier.imePadding().navigationBarsPadding().padding(16.dp, 12.dp)) {
                    if (pending > 0) Text(if (waiting) "Đã lưu chữ, đang chép nốt $pending tệp. Đừng đóng app." else "Đang chép ${intake.size - pending}/${intake.size} tệp", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    error?.let { Text(it, Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Assertive }, color = MaterialTheme.colorScheme.error) }
                    if (saving && slow && !waiting) Text("Máy đang ghi chậm. Nội dung đã được giữ" + if (shared) "." else ", có thể quay lại, lưu xong app sẽ báo.", Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                        val big = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
                        val m = Modifier.weight(1f).fillMaxHeight().heightIn(min = 56.dp)
                        if (isNew) FilledTonalButton({ saveAndRemind() }, m, enabled = loaded && !lock, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                            // Chữ rất lớn thì nhường chỗ của hình chuông cho chữ.
                            if (!big) { Icon(Ic.bell, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
                            Text("Lưu & nhắc", style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        Button({ save() }, m.semantics { liveRegion = LiveRegionMode.Polite }, enabled = loaded && !lock, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(if (saving) "Đang lưu…" else "Lưu", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        },
    ) { pad ->
        if (loaded) Column(Modifier.padding(pad).verticalScroll(scroll).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            if (note != null) Notice(note)
            val files = full?.files.orEmpty()
            val coming = intake.filter { it.state == Intake.WAITING }
            val from = full?.note?.source?.takeIf { shared && it.isNotEmpty() }
            if (files.isNotEmpty() || coming.isNotEmpty() || from != null) Text(listOfNotNull(countFiles(files, coming.size), from?.let { "nhận từ $it" }).joinToString(", ").replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            // Bản ghi âm nghe thử được ngay trước khi lưu.
            val sounds = files.filter { it.isAudio }; val looks = files.filter { !it.isAudio }
            sounds.forEach { a -> key(a.id) { Column {
                Player(app, a)
                TextButton({ app.scope.launch { repo.detach(a) } }, enabled = !lock) { Text("Bỏ bản ghi này", Modifier.semantics { contentDescription = "Bỏ tệp ${a.name}" }) }
            } } }
            // Một ảnh thì xem to, nhiều ảnh thì xếp hàng. Mỗi tệp tự nói đang chép, đang đọc chữ hay đã xong.
            val side = if (looks.size == 1 && coming.isEmpty() && !looks[0].let { !it.isImage && !it.isPdf }) 160.dp else 112.dp
            if (looks.isNotEmpty() || coming.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                looks.forEach { a ->
                    Column(Modifier.width(side), Arrangement.spacedBy(2.dp)) {
                        Box {
                            Thumb(app, a, iconOf(a), Modifier.size(side).clickable(onClickLabel = "Xem thử") { focusing.clearFocus(); if (a.isImage || a.isPdf) peek = a.id else ui.launch { runCatching { openFile(app, ctx, a) }.onFailure { toast(ctx, "Không mở được tệp") } } }.semantics { contentDescription = "Xem ${a.name}" })
                            FilledTonalIconButton({ app.scope.launch { repo.detach(a) } }, Modifier.align(Alignment.TopEnd).size(48.dp).padding(8.dp), enabled = !lock) {
                                Icon(Ic.close, "Bỏ tệp ${a.name}", Modifier.size(18.dp))
                            }
                        }
                        Text(a.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        stateOf(a)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                coming.forEach { c -> key(c.id) {
                    Column(Modifier.width(112.dp)) {
                        Surface(Modifier.size(112.dp), shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) { Box(contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp)) } }
                        Text(c.name ?: "Tệp thứ ${c.position + 1}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Đang chép", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } }
            }
            Missing(app, id, intake)
            if (!bare) same.firstOrNull()?.let { Notice("Tệp này đã có trong ghi nhớ “${it.name}”. Vẫn lưu mới được, máy chỉ giữ một bản tệp.") }
            if (isNew && !details && sounds.isNotEmpty()) OutlinedTextField(title, { if (!lock) title = it }, Modifier.fillMaxWidth(), readOnly = lock, singleLine = true, label = { Text("Tên bản ghi (có thể để trống)") }, shape = RoundedCornerShape(16.dp))
            OutlinedTextField(body, { if (!lock) body = it }, Modifier.fillMaxWidth().focusRequester(focus), readOnly = lock, label = { Text("Nội dung, mô tả hoặc link") }, minLines = 5, shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest))
            // Bấm Ghi chú là gõ được ngay, không phải chạm thêm vào ô.
            LaunchedEffect(typing) { if (typing) { focus.requestFocus(); typing = false } }
            // Sáu công cụ trong một khối: chữ thường thì một hàng, chữ lớn thì tự chia hàng.
            Tools(!lock, listOf(
                Tool(Ic.paste, Hue.SLATE, "Dán") { paste() }, Tool(Ic.mic, Hue.INDIGO, "Nói thành chữ") { talking = true }, Tool(Ic.cam, Hue.BLUE, "Chụp ảnh") { takePhoto() }, Tool(Ic.image, Hue.BLUE, "Chọn ảnh") { pickImages() },
                Tool(Ic.file, Hue.TEAL, "Thêm tệp") { pickFiles() }, Tool(Ic.check, Hue.GREEN, "Ô đánh dấu") { body = (if (body.isBlank() || body.endsWith("\n")) body else body + "\n") + Checks.OFF }))
            PickNote(docs, !lock, gallery)
            val held by remember(id) { repo.dao.watchDossiersOf(id) }.collectAsState(emptyList())
            val folders by remember { repo.dao.folders() }.collectAsState(emptyList())
            // Mọi thứ không bắt buộc nằm sau một nút. Đã chọn gì thì tóm tắt ngay dưới nút, không cần mở ra.
            val groupName = collections.firstOrNull { it.id == full?.note?.collectionId }?.name?.takeIf { !bare }
            Column {
                AssistChip({ details = !details }, { Text(if (details) "Thu gọn thông tin" else "Thêm thông tin") }, leadingIcon = { Icon(Ic.tune, null, Modifier.size(20.dp)) }, trailingIcon = { Icon(Ic.next, null, Modifier.size(20.dp).rotate(if (details) 90f else 0f)) })
                val chosen = if (details || bare) emptyList() else listOfNotNull(title.takeIf { it.isNotBlank() && sounds.isEmpty() }?.let { "Tiêu đề: $it" }, groupName?.let { "Nhóm: $it" }, tags.takeIf { it.isNotBlank() }?.let { "Tag: $it" }, Form.of(full?.note?.template)?.let { "Mẫu: ${it.label}" }, plan?.let { "Nhắc: ${whenText(it)}" }, if (temp) TEMP else null)
                chosen.forEach { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (bare && !details && plan != null) Text("Nhắc: ${whenText(plan)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (bare && !details && temp) Text(TEMP, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!bare && held.isNotEmpty()) Text("Lưu vào hồ sơ " + folders.filter { it.d.id in held }.joinToString(", ") { it.d.name }, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (details) {
                OutlinedTextField(title, { if (!lock) title = it }, Modifier.fillMaxWidth(), readOnly = lock, label = { Text("Tiêu đề (có thể để trống)") }, shape = RoundedCornerShape(16.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!bare) GroupChip(app, collections, full?.note?.collectionId, !lock) { g -> ui.launch { repo.move(listOf(id), g) } }
                    FormChip(Form.of(full?.note?.template), !lock) { form(it) }
                    if (!bare) FilterChip(held.isNotEmpty(), { filing = true }, { Text(if (held.isEmpty()) "Hồ sơ" else "Hồ sơ (${held.size})") }, enabled = !lock, leadingIcon = { Icon(Ic.folder, null, Modifier.size(18.dp)) })
                    if (isNew && (!bare || plan != null)) FilterChip(plan != null, { planning = true }, { Text(plan?.let { "Nhắc: ${whenText(it)}" } ?: "Nhắc lại") }, enabled = !lock, leadingIcon = { Icon(Ic.bell, null, Modifier.size(18.dp)) })
                    FilterChip(temp, { modes = true }, { Text(if (temp) "Lưu tạm" else "Lưu lâu dài") }, enabled = !lock, leadingIcon = { Icon(if (temp) Ic.done else Ic.lib, null, Modifier.size(18.dp)) })
                }
                OutlinedTextField(tags, { if (!lock) tags = it }, Modifier.fillMaxWidth(), readOnly = lock, label = { Text("Tag, cách nhau bằng dấu phẩy") }, shape = RoundedCornerShape(16.dp))
            }
            if (bare) Text("App đang bật khóa nên không hiện các nhóm đã có. Có thể xếp nhóm sau khi mở app.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            full?.let { f -> FormFields(app, f, Form.of(f.note.template), title + "\n" + body, fields, taken, lock) { k, v, from -> fields = fields + (k to v); if (from != null) taken = taken + (k to from) else if (v.isBlank()) taken = taken - k } }
            if (!bare && isNew && !lock) Hints(app, full, title, body, collections, { form(it) }) { g, t, name ->
                if (name != null) title = name
                if (g != null) ui.launch { repo.move(listOf(id), g) }
                if (t != null) tags = if (tags.isBlank()) t else tags.trimEnd(' ', ',') + ", " + t
            }
        }
    }
}

/** "2 ảnh, 1 PDF, đang chép 3 tệp". null khi chưa có tệp nào. */
private fun countFiles(l: List<vn.tomtom.nhonhanh.data.Attachment>, coming: Int): String? = listOfNotNull(
    l.count { it.isImage }.takeIf { it > 0 }?.let { "$it ảnh" }, l.count { it.isPdf }.takeIf { it > 0 }?.let { "$it PDF" }, l.count { it.isAudio }.takeIf { it > 0 }?.let { "$it bản ghi âm" },
    l.count { !it.isImage && !it.isPdf && !it.isAudio }.takeIf { it > 0 }?.let { "$it tệp khác" }, coming.takeIf { it > 0 }?.let { "đang chép $it tệp" }).joinToString(", ").ifEmpty { null }

/** Chỉ nói việc đọc chữ tới đâu. Tệp đã vào máy hay chưa thì nhìn hình là biết: đang chép có vòng quay và chữ Đang chép. */
private fun stateOf(a: vn.tomtom.nhonhanh.data.Attachment): String? = if (!a.isImage && !a.isPdf) bytes(a.size) else when (a.textState) {
    vn.tomtom.nhonhanh.data.TextState.PENDING, vn.tomtom.nhonhanh.data.TextState.RUNNING -> "Đang đọc chữ"
    vn.tomtom.nhonhanh.data.TextState.FAILED -> "Chưa đọc được chữ"
    else -> "Đã đọc chữ"
}

private class Tool(val icon: androidx.compose.ui.graphics.vector.ImageVector, val hue: Hue, val label: String, val run: () -> Unit)

@Composable
private fun Tools(enabled: Boolean, list: List<Tool>) = Panel(Modifier.fillMaxWidth()) {
    BoxWithConstraints(Modifier.padding(4.dp)) {
        val each = maxWidth / 6 / androidx.compose.ui.platform.LocalDensity.current.fontScale
        val n = if (each >= 48.dp) 6 else if (each >= 26.dp) 3 else 2
        Column { list.chunked(n).forEach { l -> Row(Modifier.height(IntrinsicSize.Min)) { l.forEach { t ->
            Surface(t.run, Modifier.weight(1f).fillMaxHeight(), enabled = enabled, shape = RoundedCornerShape(12.dp), color = androidx.compose.ui.graphics.Color.Transparent) {
                Column(Modifier.heightIn(min = 60.dp).padding(2.dp, 8.dp), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                    Icon(t.icon, null, Modifier.size(24.dp), tint = if (enabled) t.hue.ink() else MaterialTheme.colorScheme.outline)
                    Text(t.label, style = MaterialTheme.typography.labelMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        } } } }
    }
}

/** Gợi ý nhóm và tag từ chữ vừa gõ hoặc chữ đọc được trong tệp. Chạm mới nhận, không tự điền. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hints(app: App, full: Full?, title: String, body: String, collections: List<vn.tomtom.nhonhanh.data.Collection>, form: (Form) -> Unit, take: (String?, String?, String?) -> Unit) {
    val f = full ?: return
    val known by remember { app.repo.dao.knownTags() }.collectAsState(emptyList())
    val pieces by remember(f.note.id) { app.repo.dao.watchPieces(f.note.id) }.collectAsState(emptyList())
    var x by remember { mutableStateOf<Suggestion?>(null) }
    var fit by remember { mutableStateOf<Form?>(null) }
    LaunchedEffect(title, body, pieces, known, collections, f.note.collectionId, f.note.template, f.tags) {
        delay(300)
        val m = if (f.note.template != null || f.rawFields.isNotEmpty()) null else withContext(Dispatchers.Default) { Form.fit(title + "\n" + body + "\n" + pieces.joinToString("\n") { it.text }.take(20_000)) }
        val n = withContext(Dispatchers.Default) { Suggest.of(title, body, pieces.joinToString("\n") { it.text }.take(20_000), f.note.collectionId != null, f.tags.map { it.name }, known, collections.filter { !it.hidden }.map { it.name }) }
        // Đổi cùng một lúc, để hàng gợi ý không nhảy chỗ đúng lúc sắp chạm.
        fit = m; x = n
    }
    val s = x ?: return
    if (s.title == null && s.collection == null && s.tags.isEmpty() && fit == null) return
    // Một hàng nhỏ, vuốt ngang để xem hết, không đẩy các phần khác xuống.
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        s.title?.let { t -> SuggestionChip({ take(null, null, t); x = s.copy(title = null) }, { Text("Gợi ý tiêu đề: $t") }) }
        s.collection?.let { c -> SuggestionChip({ take(collections.firstOrNull { it.name == c }?.id, null, null); x = s.copy(collection = null) }, { Text("Gợi ý nhóm: $c") }) }
        fit?.let { m -> SuggestionChip({ fit = null; form(m) }, { Text("Gợi ý mẫu: ${m.label}") }) }
        s.tags.forEach { t -> SuggestionChip({ take(null, t, null); x = s.copy(tags = s.tags - t) }, { Text("Gợi ý: #$t") }) }
    }
}

/** Tệp đã giao nhưng chưa chép được. Nói rõ thiếu bao nhiêu và cho chọn lại, không bao giờ coi là đã đủ. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Missing(app: App, noteId: String, intake: List<Intake>) {
    val failed = intake.filter { it.state == Intake.FAILED }
    if (failed.isEmpty()) return
    var target by rememberSaveable { mutableStateOf<String?>(null) }
    val one = rememberPicker(false) { u -> target?.let { i -> app.scope.launch { app.repo.refill(i, u.first()) } } }
    val many = rememberPicker { u -> app.scope.launch { app.repo.refillMany(noteId, u) } }
    var drop by remember { mutableStateOf(false) }
    if (drop) Confirm("Bỏ ${failed.size} tệp thiếu?", "Ghi nhớ sẽ chỉ còn ${intake.size - failed.size} trên ${intake.size} tệp và không nhắc về phần thiếu nữa.", "Bỏ ${failed.size} tệp", { drop = false }) { drop = false; app.scope.launch { app.repo.giveUp(noteId) } }
    val done = intake.count { it.state == Intake.DONE }
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text((if (done == 0) "Chưa chép được tệp nào, " else "Đã lưu $done/${intake.size} tệp, ") + "${failed.size} tệp chưa hoàn tất", fontWeight = FontWeight.SemiBold)
            failed.take(10).forEach { i ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((i.name ?: "Tệp thứ ${i.position + 1}") + (i.size?.let { " (${bytes(it)})" } ?: ""), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        i.error?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    }
                    TextButton({ target = i.id; one.open() }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)) { Text("Chọn lại") }
                }
            }
            if (failed.size > 10) Text("và ${failed.size - 10} tệp khác")
            PickNote(if (many.lost || many.opening.step != Opening.Step.NONE) many else one)
            FlowRow {
                val c = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onTertiaryContainer)
                if (failed.size > 1) TextButton({ many.open() }, colors = c) { Text("Chọn nhiều tệp") }
                TextButton({ app.scope.launch { app.repo.retryIntake(noteId) } }, colors = c) { Text("Thử lại") }
                TextButton({ drop = true }, colors = c) { Text("Bỏ phần thiếu") }
            }
        }
    }
}
