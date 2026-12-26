package vn.tomtom.nhonhanh.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.tomtom.nhonhanh.App
import vn.tomtom.nhonhanh.core.*
import vn.tomtom.nhonhanh.data.*
import java.time.LocalDate

fun iconOf(f: Form): Pair<ImageVector, Hue> = when (f) { Form.CONTACT -> Ic.person to Hue.PURPLE; Form.PURCHASE -> Ic.cart to Hue.ORANGE; Form.WARRANTY -> Ic.done to Hue.GREEN; Form.MEETING -> Ic.work to Hue.BLUE; Form.PAPER -> Ic.doc to Hue.INDIGO; Form.TRIP -> Ic.flight to Hue.TEAL }

/** Chọn mẫu. Ghi nhớ thường là mặc định, mẫu chỉ thêm vài ô gợi sẵn. */
@Composable
fun FormChip(now: Form?, enabled: Boolean, pick: (Form?) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        FilterChip(now != null, { menu = true }, { Text(if (now == null) "Mẫu ▾" else "Mẫu: ${now.label} ▾") }, enabled = enabled, leadingIcon = { val (i, h) = now?.let { iconOf(it) } ?: (Ic.note to Hue.SLATE); Icon(i, null, Modifier.size(18.dp), tint = if (enabled) h.ink() else LocalContentColor.current) })
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Ghi nhớ thường") }, { menu = false; pick(null) }, leadingIcon = { Icon(Ic.note, null, tint = Hue.SLATE.ink()) })
            Form.entries.forEach { f -> DropdownMenuItem({ Text(f.label) }, { menu = false; pick(f) }, leadingIcon = { val (i, h) = iconOf(f); Icon(i, null, tint = h.ink()) }) }
        }
    }
}

/** Các ô của mẫu trên màn soạn, cộng những ô đã điền từ mẫu trước. set: fact khác null khi giá trị lấy từ gợi ý, để nhớ nguồn. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormFields(app: App, note: Full, form: Form?, body: String, values: Map<String, String>, taken: Map<String, Fact>, lock: Boolean, set: (String, String, Fact?) -> Unit) {
    val rest = note.fields.filter { form?.slot(it.key) == null && !values[it.key].isNullOrEmpty() }
    if (form == null && rest.isEmpty()) return
    val pieces by remember(note.note.id) { app.repo.dao.watchPieces(note.note.id) }.collectAsState(emptyList())
    var hints by remember { mutableStateOf(emptyMap<String, Fact>()) }
    LaunchedEffect(form, body, pieces, values) { delay(300); hints = if (form == null) emptyMap() else withContext(Dispatchers.Default) { Form.fill(form, values, Facts.of(listOf(Part(body)) + pieces.map { Part(it.text.take(20_000), it.attachmentId, it.page) })) } }
    var look by remember { mutableStateOf<Pair<String, Int>?>(null) }
    look?.let { (f, p) -> SourceView(app, f, p) { look = null } }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    @Composable fun source(key: String) {
        if (values[key].isNullOrBlank()) return
        val t = taken[key]; val old = note.fields.firstOrNull { it.key == key }
        val file = if (t != null) t.file else old?.attachmentId; val page = t?.page ?: old?.page ?: 0
        val from = fromText(note, file, page) ?: return
        FlowRow(verticalArrangement = Arrangement.Center) { Text("Lấy từ $from", Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.bodyMedium, color = soft); TextButton({ look = file!! to page }, Modifier.heightIn(min = 48.dp)) { Text("Xem nguồn") } }
    }
    Panel(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp)) {
        Text(form?.let { "${it.label}: điền ô nào cũng được" } ?: "Thông tin đã điền", fontWeight = FontWeight.SemiBold)
        form?.slots?.forEach { s -> key(s.key) { Column {
            One(s, values[s.key].orEmpty(), lock) { set(s.key, it, null) }
            source(s.key)
            // Ô vừa có chữ thì gợi ý của nó tắt ngay, không đợi lượt tính sau.
            hints[s.key]?.takeIf { values[s.key].isNullOrBlank() }?.let { h -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SuggestionChip({ set(s.key, h.value, h) }, { Text("Gợi ý: ${h.value}") }, enabled = !lock)
                h.file?.let { f -> TextButton({ look = f to h.page }, Modifier.heightIn(min = 48.dp)) { Text("Xem nguồn") } }
            } }
        } } }
        if (form != null && rest.isNotEmpty()) Text("Thông tin từ mẫu trước", style = MaterialTheme.typography.bodyMedium, color = soft)
        rest.forEach { f -> key(f.key) { Column { One(Slot(f.key, f.label, Form.kindOf(f.key), f.value.length > 60), values[f.key].orEmpty(), lock) { set(f.key, it, null) }; source(f.key) } } }
    } }
}

@Composable
private fun One(s: Slot, v: String, lock: Boolean, set: (String) -> Unit) {
    val ctx = LocalContext.current
    val date = s.kind == FactKind.DATE
    val vague = date && v.isNotBlank() && Facts.day(v) == null
    OutlinedTextField(v, { if (!lock) set(it) }, Modifier.fillMaxWidth(), readOnly = lock, label = { Text(s.label) }, singleLine = !s.long && s.kind != FactKind.ADDRESS, minLines = if (s.long) 2 else 1, shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = when (s.kind) { FactKind.PHONE -> KeyboardType.Phone; FactKind.EMAIL -> KeyboardType.Email; FactKind.URL -> KeyboardType.Uri; else -> KeyboardType.Text }),
        supportingText = if (vague) { { Text("Chưa đủ ngày/tháng/năm nên chưa tạo nhắc được") } } else null,
        trailingIcon = if (date) { { IconBtn(Ic.event, "Chọn ngày cho ${s.label}") { if (!lock) { val d = Facts.day(v) ?: LocalDate.now(); DatePickerDialog(ctx, { _, y, m, x -> set("%02d/%02d/%04d".format(x, m + 1, y)) }, d.year, d.monthValue - 1, d.dayOfMonth).show() } } } } else null)
}

/** Các ô đã điền trên màn chi tiết, có thao tác đúng với từng loại. Ô lấy từ gợi ý phải được xác nhận trước khi dùng, nguồn đổi thì phải kiểm lại; ô từ mẫu trước nằm riêng với nhãn cũ. */
@Composable
fun FieldsPanel(app: App, full: Full, pieces: List<Piece>, locked: Boolean, view: (String, Int) -> Unit, remind: (LocalDate, Boolean) -> Unit) {
    val l = full.fields; if (l.isEmpty()) return
    val form = Form.of(full.note.template); val ctx = LocalContext.current; val id = full.note.id
    val parts = remember(full, pieces) { partsOf(full, pieces) }; val waiting = waitingOf(full)
    val traced by produceState<Map<String, Spot>?>(null, parts, l, waiting) { value = withContext(Dispatchers.Default) { l.associate { it.key to Facts.trace(it.raw, it.fromFile, it.attachmentId, it.page, parts, waiting) } } }
    val spots = traced ?: return
    var checking by remember { mutableStateOf<Pair<Field, Use?>?>(null) }
    checking?.let { (f, use) -> val spot = spots[f.key] ?: Spot(Trace.NONE)
        CheckDialog(app, f.label, Form.kindOf(f.key), f.value, f.raw, null, spot, use?.verb, { checking = null }) { v -> checking = null; app.scope.launch { app.repo.checkField(id, f.key, v, spot.lost) }; use?.run?.invoke(v) }
    }
    @Composable fun block(title: String, some: List<Field>) = Column {
        Head(title)
        Panel(Modifier.fillMaxWidth()) { some.forEachIndexed { i, f ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            val spot = spots[f.key] ?: Spot(Trace.WAIT); val k = Form.kindOf(f.key); val use = useOf(ctx, k, f.value, f.key == "expires", locked, remind)
            val fit = f.sure && !spot.lost
            fun go(u: Use) { if (fit) u.run(f.value) else checking = f to u }
            val from = fromText(full, spot.file, spot.page); val src = spot.file?.let { s -> full.files.firstOrNull { it.id == s && !it.isAudio } }
            val shut = !fit && locked
            InfoRow(f.label, f.value, if (!f.sure) "Chưa xác nhận" + (from?.let { ", lấy từ $it" } ?: "") else from?.let { "Lấy từ $it" }, lostText(spot), null,
                if (use.label == "Sao chép" || shut) null else use.label to { go(use) }, listOfNotNull(
                    if (!f.sure && !locked && !spot.lost) "Đúng, xác nhận" to { app.scope.launch { app.repo.checkField(id, f.key, f.value) }; Unit } else null,
                    if (!locked && (spot.lost || !f.sure)) (if (spot.lost) "Kiểm lại" else "Sửa") to { checking = f to null } else null,
                    if (src != null) "Xem nguồn" to { view(src.id, spot.page) } else null)) {
                if (!shut) IconBtn(Ic.copy, "Sao chép ${f.label}", MaterialTheme.colorScheme.onSurfaceVariant) { go(copyUse(ctx)) }
            }
        } }
    }
    val (own, rest) = if (form == null) l to emptyList() else l.partition { form.slot(it.key) != null }
    if (own.isNotEmpty()) block(form?.label ?: "Thông tin đã điền", own)
    if (rest.isNotEmpty()) block("Thông tin từ mẫu trước", rest)
}
