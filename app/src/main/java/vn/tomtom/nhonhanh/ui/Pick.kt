package vn.tomtom.nhonhanh.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay

/** Chọn tệp bằng trình chọn của hệ thống. Đầu vào true: đi đường thứ hai, qua app quản lý tệp của máy. */
class PickFiles(private val many: Boolean) : ActivityResultContract<Boolean, List<Uri>>() {
    override fun createIntent(context: Context, input: Boolean): Intent = Intent(if (input) Intent.ACTION_GET_CONTENT else Intent.ACTION_OPEN_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> = if (resultCode != Activity.RESULT_OK || intent == null) emptyList() else
        (List(intent.clipData?.itemCount ?: 0) { intent.clipData!!.getItemAt(it).uri } + intent.data).filterNotNull().distinct()
}

/**
 * Theo dõi từ lúc bấm tới lúc màn chọn của hệ thống hiện ra. Lần đầu sau khi mở máy, màn đó có thể lên chậm vài giây;
 * trong lúc ấy app đã bị tạm dừng, không nhận chạm, nên phải nói rõ là đang mở để không ai tưởng app treo.
 */
class Opening {
    /** NONE: không chờ gì. WAIT: đang mở. SLOW: đã lâu mà chưa thấy lên. */
    enum class Step { NONE, WAIT, SLOW }
    var step by mutableStateOf(Step.NONE)
    internal var n by mutableIntStateOf(0)
    fun begin() { step = Step.WAIT; n++ }
    fun end() { step = Step.NONE }
}

@Composable
fun rememberOpening(): Opening {
    val o = remember { Opening() }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        // Bị che hẳn nghĩa là màn chọn đã lên. Chỉ tạm dừng thì chưa chắc: hệ thống tạm dừng app trước rồi mới dựng màn kia.
        val l = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) o.end() }
        owner.lifecycle.addObserver(l); onDispose { owner.lifecycle.removeObserver(l) }
    }
    LaunchedEffect(o.n) { if (o.step == Opening.Step.WAIT) { delay(SLOW); if (o.step == Opening.Step.WAIT) o.step = Opening.Step.SLOW } }
    return o
}
private const val SLOW = 4000L

class Picker(val opening: Opening, private val start: (Boolean) -> Unit, lost: State<Boolean>) {
    /** Lần mở vừa rồi không lấy được tệp nào: mời thử đường khác. */
    val lost by lost
    /** Đang mở rồi thì bấm thêm không mở chồng màn thứ hai. */
    fun open() { if (opening.step != Opening.Step.WAIT) start(false) }
    fun other() = start(true)
}

@Composable
fun rememberPicker(many: Boolean = true, got: (List<Uri>) -> Unit): Picker {
    val ctx = LocalContext.current
    val opening = rememberOpening()
    val lost = rememberSaveable { mutableStateOf(false) }
    val go = rememberLauncherForActivityResult(remember(many) { PickFiles(many) }) { l -> opening.end(); lost.value = l.isEmpty(); if (l.isNotEmpty()) got(l) }
    val start = rememberUpdatedState { other: Boolean ->
        opening.begin()
        // Máy thiếu trình chọn chuẩn thì tự chuyển sang đường kia. Cả hai đều không có mới báo.
        if (runCatching { go.launch(other) }.isFailure && (other || runCatching { go.launch(true) }.isFailure)) { opening.end(); toast(ctx, "Máy không có app để chọn tệp") }
    }
    return remember { Picker(opening, { start.value(it) }, lost) }
}

/** Dòng trạng thái dưới các nút chọn tệp. Không có gì để nói thì không chiếm chỗ. */
@Composable
fun PickNote(p: Picker, enabled: Boolean = true, also: Opening? = null) {
    val s = maxOf(p.opening.step, also?.step ?: Opening.Step.NONE)
    // Máy mở nhanh thì không chớp dòng này lên rồi tắt ngay: chỉ hiện khi đã chờ quá một phần tư giây.
    val busy = s != Opening.Step.NONE; var shown by remember { mutableStateOf(false) }
    LaunchedEffect(busy) { if (busy) delay(250); shown = busy }
    if (busy && shown) Row(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(if (s == Opening.Step.WAIT) "Đang mở nơi chọn…" else "Máy mở nơi chọn hơi lâu, đợi thêm một chút.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (p.lost && s == Opening.Step.NONE || p.opening.step == Opening.Step.SLOW) TextButton({ p.other() }, enabled = enabled) { Text("Không chọn được tệp? Thử cách khác") }
}
