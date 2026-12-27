package vn.tomtom.nhonhanh

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.tomtom.nhonhanh.data.Full
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Cấu hình riêng của từng widget. Mặc định riêng tư: không hiện nội dung cho tới khi người dùng tự bật. */
class WidgetConf(c: Context, private val id: Int) {
    private val p = c.getSharedPreferences("widget", Context.MODE_PRIVATE)
    var show: Boolean get() = p.getBoolean("$id.show", false); set(v) = p.edit().putBoolean("$id.show", v).apply()
    var theme: Int get() = p.getInt("$id.theme", 0); set(v) = p.edit().putInt("$id.theme", v).apply()   // 0 theo máy, 1 sáng, 2 tối
    var big: Boolean get() = p.getBoolean("$id.big", false); set(v) = p.edit().putBoolean("$id.big", v).apply()
    var act: String get() = p.getString("$id.act", "note")!!; set(v) = p.edit().putString("$id.act", v).apply()
    var group: String? get() = p.getString("$id.group", null); set(v) = p.edit().putString("$id.group", v).apply()
    fun clear() = p.edit().apply { listOf("show", "theme", "big", "act", "group").forEach { remove("$id.$it") } }.apply()
}

open class NhoWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = run(c, ids)
    override fun onAppWidgetOptionsChanged(c: Context, m: AppWidgetManager, id: Int, o: Bundle) = run(c, intArrayOf(id))
    override fun onDeleted(c: Context, ids: IntArray) = ids.forEach { WidgetConf(c, it).clear() }
    private fun run(c: Context, ids: IntArray) {
        val app = c.applicationContext as App
        if (app.broken != null) return
        val done = goAsync()
        app.scope.launch { try { ids.forEach { Widgets.draw(app, it) } } finally { done?.finish() } }
    }
}
class QuickWidget : NhoWidget()
class BarWidget : NhoWidget()
class RecentWidget : NhoWidget()
class PinWidget : NhoWidget()
class DueWidget : NhoWidget()

object Widgets {
    private val kinds = listOf(QuickWidget::class.java, BarWidget::class.java, RecentWidget::class.java, PinWidget::class.java, DueWidget::class.java)
    val actions = listOf(Triple("note", "Ghi chú", R.drawable.w_note), Triple("cam", "Chụp ảnh", R.drawable.w_cam), Triple("rec", "Ghi âm", R.drawable.w_rec))
    /** Tên và công dụng, cho danh sách thêm widget trong Cài đặt. */
    val menu = listOf(Triple(QuickWidget::class.java, "Ghi nhanh", "Một ô, chạm là ghi"), Triple(BarWidget::class.java, "Thanh ghi nhớ", "Chụp ảnh, ghi chú, ghi âm, tìm kiếm"), Triple(RecentWidget::class.java, "Gần đây", "Ghi nhớ mới lưu"), Triple(PinWidget::class.java, "Đã ghim", "Ghi nhớ đã ghim, chọn được nhóm"), Triple(DueWidget::class.java, "Cần xem lại", "Lời nhắc đến hạn và trong 7 ngày tới"))
    private var job: Job? = null

    fun ids(c: Context) = AppWidgetManager.getInstance(c).let { m -> kinds.flatMap { m.getAppWidgetIds(ComponentName(c, it)).toList() } }

    /** Gộp nhiều thay đổi liền nhau thành một lần vẽ. Chỉ chạy khi dữ liệu đổi, không hẹn giờ. */
    fun refresh(c: Context, wait: Long = 500) {
        val app = c.applicationContext as App
        job?.cancel()
        job = app.scope.launch { delay(wait); ids(app).forEach { runCatching { draw(app, it) } }; runCatching { tick(app) } }
    }

    private fun go(app: App, id: Int, to: String): PendingIntent = PendingIntent.getActivity(app, 0,
        Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse("nhonhanh://$to?w=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    suspend fun draw(app: App, id: Int) {
        val m = AppWidgetManager.getInstance(app)
        val kind = m.getAppWidgetInfo(id)?.provider?.className ?: return
        val o = m.getAppWidgetOptions(id)
        val views = if (kind == QuickWidget::class.java.name) build(app, id, kind, 0) else {
            // Vẽ cho đúng từng cỡ launcher báo: dọc và ngang có chiều cao khác nhau.
            @Suppress("DEPRECATION") val sizes = if (Build.VERSION.SDK_INT >= 31) o.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES).orEmpty() else emptyList()
            if (Build.VERSION.SDK_INT >= 31 && sizes.isNotEmpty()) RemoteViews(sizes.distinct().take(16).associateWith { build(app, id, kind, it.height.toInt(), width = it.width.toInt()) })
            else RemoteViews(build(app, id, kind, o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110), width = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 320)), build(app, id, kind, o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110), width = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320)))
        }
        m.updateAppWidget(id, views)
    }

    /** Lúc kế tiếp danh sách "7 ngày tới" có thêm mục. Không có mục nào sắp vào thì không hẹn gì. */
    fun nextTick(times: List<Long>, now: Long): Long? = times.map { it - WEEK }.filter { it > now }.minOrNull()

    /** Hẹn đúng một lần vẽ lại, không đánh thức máy. Tính lại mỗi khi dữ liệu, giờ hoặc múi giờ đổi. */
    private suspend fun tick(app: App) {
        val am = app.getSystemService(AlarmManager::class.java)
        val p = PendingIntent.getBroadcast(app, 0, Intent(app, RemindReceiver::class.java).setAction(Remind.TICK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val has = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, DueWidget::class.java)).isNotEmpty()
        val t = if (has) nextTick(app.repo.dao.remindTimes(), System.currentTimeMillis()) else null
        if (t == null) am.cancel(p) else am.set(AlarmManager.RTC, t + 1000, p)
    }

    /** Số dòng vừa với chiều cao thật, có tính cỡ chữ của máy. Thiếu chỗ thì bớt dòng, không ép chữ. */
    fun rows(height: Int, big: Boolean, fontScale: Float): Int = ((height - 54) / maxOf(34f, (if (big) 17f else 14f) * fontScale * 1.45f + 8)).toInt().coerceIn(1, 6)

    suspend fun build(app: App, id: Int, kind: String, height: Int, now: Long = System.currentTimeMillis(), width: Int = 320): RemoteViews {
        val f = WidgetConf(app, id)
        val pk = app.packageName
        return when (kind) {
            QuickWidget::class.java.name -> RemoteViews(pk, R.layout.w_quick).apply {
                val a = actions.first { it.first == f.act }
                setImageViewResource(R.id.w_icon, a.third); setContentDescription(R.id.w_root, a.second)
                setOnClickPendingIntent(R.id.w_root, go(app, id, "lam/${a.first}"))
            }
            BarWidget::class.java.name -> RemoteViews(pk, R.layout.w_bar).apply {
                paint(this, f)
                // Đủ cao và chữ máy không quá lớn thì có tên dưới hình, để không phải đoán.
                val words = height >= 78 && app.resources.configuration.fontScale <= 1.3f
                listOf(R.id.w_cam_t, R.id.w_note_t, R.id.w_rec_t, R.id.w_find_t).forEach { setViewVisibility(it, if (words) View.VISIBLE else View.GONE) }
                listOf(R.id.w_cam to "cam", R.id.w_note to "note", R.id.w_rec to "rec", R.id.w_find to "find").forEach { (v, a) -> setOnClickPendingIntent(v, go(app, id, "lam/$a")) }
            }
            else -> {
                val pin = kind == PinWidget::class.java.name
                val due = kind == DueWidget::class.java.name
                val rows = rows(height, f.big, app.resources.configuration.fontScale)
                val list = if (due) app.repo.dao.widgetDue(now + WEEK, rows) else if (pin) app.repo.dao.widgetPinned(f.group, rows) else app.repo.dao.widgetRecent(rows)
                RemoteViews(pk, R.layout.w_list).apply {
                    paint(this, f)
                    setTextViewText(R.id.w_title, if (due) "Cần xem lại" else if (pin) "Đã ghim" else "Gần đây")
                    setOnClickPendingIntent(R.id.w_title, go(app, id, if (due) "lam/due" else if (pin) "lam/pin" else "lam/home"))
                    setOnClickPendingIntent(R.id.w_add, go(app, id, "lam/note"))
                    removeAllViews(R.id.w_rows)
                    val open = f.show && !app.lock.on
                    list.forEach { addView(R.id.w_rows, row(app, id, f, it, open, due, width)) }
                    setViewVisibility(R.id.w_empty, if (list.isEmpty()) View.VISIBLE else View.GONE)
                    setTextViewText(R.id.w_empty, if (due) "Không có gì cần xem trong 7 ngày tới" else if (pin) "Chưa ghim ghi nhớ nào" else "Chưa có ghi nhớ")
                }
            }
        }
    }

    private fun row(app: App, id: Int, f: WidgetConf, x: Full, open: Boolean, due: Boolean, width: Int) = RemoteViews(app.packageName, R.layout.w_row).apply {
        val a = x.files.firstOrNull()
        val (icon, kind) = when { a == null -> R.drawable.w_row_note to "Ghi chú"; a.isImage -> R.drawable.w_row_image to "Ảnh"; a.isAudio -> R.drawable.w_row_rec to "Ghi âm"; else -> R.drawable.w_row_doc to "Tài liệu" }
        setImageViewResource(R.id.w_icon, icon)
        // Ghi nhớ riêng tư luôn ẩn, kể cả khi widget cho hiện nội dung.
        setTextViewText(R.id.w_text, if (open && !x.note.isPrivate) x.name else "$kind, nội dung đang ẩn")
        val t = if (due) x.reminder?.plan?.let { it.dueAt ?: it.next } ?: x.note.createdAt else x.note.createdAt
        setTextViewText(R.id.w_date, SimpleDateFormat(if (due && width >= 250) "dd/MM HH:mm" else "dd/MM", Locale.US).format(Date(t)))
        val sp = if (f.big) 17f else 14f
        setTextViewTextSize(R.id.w_text, TypedValue.COMPLEX_UNIT_SP, sp); setTextViewTextSize(R.id.w_date, TypedValue.COMPLEX_UNIT_SP, sp - 2)
        if (f.theme != 0) { val d = f.theme == 2; setTextColor(R.id.w_text, if (d) SNOW else INK); setTextColor(R.id.w_date, if (d) 0xFFA7B2C4.toInt() else 0xFF5C6880.toInt()) }
        // Khóa bằng id ghi nhớ, không bằng vị trí trong danh sách.
        setOnClickPendingIntent(R.id.w_row, go(app, id, "nhac/${x.note.id}"))
    }

    private fun paint(v: RemoteViews, f: WidgetConf) {
        if (f.theme == 0) return
        val d = f.theme == 2
        v.setInt(R.id.w_root, "setBackgroundResource", if (d) R.drawable.w_bg_dark else R.drawable.w_bg_light)
        if (v.layoutId == R.layout.w_list) { v.setTextColor(R.id.w_title, if (d) SNOW else INK); v.setTextColor(R.id.w_empty, if (d) 0xFFA7B2C4.toInt() else 0xFF5C6880.toInt()) }
    }
    private const val WEEK = 7 * 86_400_000L
    private const val SNOW = 0xFFF1F4F9.toInt()
    private const val INK = 0xFF15243A.toInt()
}
