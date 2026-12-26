package vn.tomtom.nhonhanh

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import vn.tomtom.nhonhanh.core.Plan
import vn.tomtom.nhonhanh.data.Full
import java.time.ZoneId

/**
 * Nhắc xem lại. Cơ sở dữ liệu là nguồn đúng duy nhất; báo thức hệ thống chỉ là bản chiếu của nó.
 * Mỗi ghi nhớ có một báo thức và một thông báo, khóa bằng id, nên đặt lại bao nhiêu lần cũng không trùng.
 */
class Remind(private val app: App) {
    private val lock = Mutex()
    private val alarms get() = app.getSystemService(AlarmManager::class.java)
    private val notes get() = app.getSystemService(NotificationManager::class.java)

    fun channel() = notes.createNotificationChannel(NotificationChannel(CH, "Nhắc xem lại ghi nhớ", NotificationManager.IMPORTANCE_DEFAULT)).also {
        // Báo kết quả của nút trên thông báo, để còn hoàn tác được. Không kêu, không rung.
        notes.createNotificationChannel(NotificationChannel(CH2, "Kết quả thao tác", NotificationManager.IMPORTANCE_LOW))
    }
    fun allowed() = NotificationManagerCompat.from(app).areNotificationsEnabled() && notes.getNotificationChannel(CH)?.importance != NotificationManager.IMPORTANCE_NONE

    private fun link(id: String) = Uri.parse("nhonhanh://nhac/$id")
    private fun alarm(id: String, flags: Int = 0): PendingIntent? =
        PendingIntent.getBroadcast(app, 0, Intent(app, RemindReceiver::class.java).setAction(FIRE).setData(link(id)), flags or PendingIntent.FLAG_IMMUTABLE)
    fun scheduled(id: String) = alarm(id, PendingIntent.FLAG_NO_CREATE) != null

    /** Đưa báo thức và thông báo về đúng trạng thái trong cơ sở dữ liệu. Gọi lại bao nhiêu lần cũng được. */
    suspend fun sync(id: String, now: Long = System.currentTimeMillis()) = lock.withLock {
        val f = app.repo.dao.get(id)
        val r = f?.reminder
        // Đã xóa, trong thùng rác hoặc lưu trữ thì không nhắc; lịch vẫn được giữ để khôi phục lại.
        if (f == null || r == null || f.note.state != "saved" || f.note.deletedAt != null || f.note.archived) { cancel(id); notes.cancel(id, 1); return@withLock }
        val zone = ZoneId.systemDefault()
        val plan = r.plan.rezone(zone)
        val fired = plan.fire(now, zone)
        val p = fired ?: plan
        if (p != r.plan && !app.repo.saveFired(id, p, r)) return@withLock   // người dùng vừa đổi hay hoàn thành: lần sync của thao tác đó sẽ làm đúng
        if (fired != null) { if (f.note.temp) notes.cancel(id, 1); show(f, fired.dueAt!!) }   // việc chưa xong thì kỳ sau phải báo lại thành tiếng, dù thông báo cũ còn treo
        else if (!p.due) notes.cancel(id, 1)
        // Thông báo đang treo phải theo đúng tên và mức riêng tư hiện tại.
        else if (notes.activeNotifications.any { it.tag == id && it.id == 1 }) show(f, p.dueAt!!)
        val n = p.next
        if (n == null) cancel(id) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, n, alarm(id, PendingIntent.FLAG_UPDATE_CURRENT)!!)
        Unit
    }

    private fun cancel(id: String) { alarm(id, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() } }

    suspend fun syncAll() = (app.repo.dao.reminded() + shown()).distinct().forEach { sync(it) }

    /** Các ghi nhớ đang có thông báo treo, kể cả khi ghi nhớ đó không còn trong sổ. */
    private fun shown() = notes.activeNotifications.filter { it.id == 1 }.mapNotNull { it.tag }

    /** Gọi ngay khi bật khóa: gỡ tên khỏi mọi thông báo đang treo. */
    suspend fun redact() { shown().forEach { sync(it) }; if (app.lock.on) notes.activeNotifications.filter { it.id == 2 }.forEach { notes.cancel(it.tag, 2) } }

    private fun show(f: Full, turn: Long) {
        if (!allowed()) return
        val id = f.note.id
        fun act(a: String) = PendingIntent.getBroadcast(app, 0, Intent(app, RemindReceiver::class.java).setAction(a).setData(link(id).buildUpon().appendQueryParameter("lan", "$turn").build()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(link(id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun base() = Notification.Builder(app, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle(if (f.note.temp) "Đến lúc hoàn thành việc này" else "Đến lúc xem lại ghi nhớ").setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
        val n = base().setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(base().build())
        // Ghi nhớ tạm hoàn thành được ngay tại đây. Đang bật Khóa app thì phải vào app; máy đang khóa thì Android hỏi mở khóa trước.
        if (f.note.temp && !app.lock.on) n.addAction(Notification.Action.Builder(null, "Hoàn thành", act(FINISH)).apply { if (android.os.Build.VERSION.SDK_INT >= 31) setAuthenticationRequired(true) }.build())
        n.addAction(Notification.Action.Builder(null, "Đã xem", act(SEEN)).build()).addAction(Notification.Action.Builder(null, "Nhắc sau 1 giờ", act(LATER)).build())
        if (!f.note.isPrivate && !app.lock.on) n.setContentText(f.name)
        runCatching { notes.notify(id, 1, n.build()) }
    }

    /** turn: lần nhắc mà nút thuộc về. Nút của lần cũ không được đụng tới kỳ mới. */
    private suspend fun current(id: String, turn: Long?) = app.repo.dao.get(id)?.reminder?.takeIf { turn == null || (it.due && it.dueAt == turn) }
    suspend fun seen(id: String, turn: Long? = null) = current(id, turn)?.let { app.repo.remind(id, it.plan.seen()) }
    suspend fun later(id: String, until: Long = System.currentTimeMillis() + 3_600_000, turn: Long? = null) = current(id, turn)?.let { app.repo.remind(id, it.plan.later(until)) }

    /** Nút Hoàn thành trên thông báo. Thông báo cũ, bấm hai lần, hay vừa bật Khóa app đều không làm gì. */
    suspend fun finish(id: String, turn: Long?) {
        if (app.lock.on || turn == null) return sync(id)
        val x = app.repo.finish(id, turn) ?: return sync(id)
        if (!allowed()) return
        val undo = Intent(app, RemindReceiver::class.java).setAction(UNDO).setData(link(id).buildUpon().appendQueryParameter("xong", "${x.at}").build())
        x.plan?.let { p -> undo.putExtra("base", p.base).putExtra("repeat", p.repeat.name).putExtra("zone", p.zone).putExtra("due", p.due); p.at?.let { undo.putExtra("at", it) }; p.snooze?.let { undo.putExtra("snooze", it) }; p.dueAt?.let { undo.putExtra("dueAt", it) } }
        val n = Notification.Builder(app, CH2).setSmallIcon(R.drawable.ic_stat).setContentTitle("Đã hoàn thành và chuyển vào Thùng rác").setAutoCancel(true).setTimeoutAfter(600_000)
            .addAction(Notification.Action.Builder(null, "Hoàn tác", PendingIntent.getBroadcast(app, 0, undo, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)).build())
        runCatching { notes.notify(id, 2, n.build()) }
    }
    suspend fun undo(id: String, i: Intent) {
        notes.cancel(id, 2)
        val at = i.data?.getQueryParameter("xong")?.toLongOrNull() ?: return
        fun num(k: String) = if (i.hasExtra(k)) i.getLongExtra(k, 0) else null
        val p = i.getStringExtra("repeat")?.let { r -> Plan(num("base")!!, vn.tomtom.nhonhanh.core.Repeat.valueOf(r), num("at"), num("snooze"), i.getBooleanExtra("due", false), num("dueAt"), i.getStringExtra("zone")!!) }
        if (app.repo.unfinish(vn.tomtom.nhonhanh.data.Finished(id, at, p)) != true || !allowed()) return
        // Giờ cũ đã qua: chạm để mở ghi nhớ với sẵn hộp chọn giờ.
        val open = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(link(id).buildUpon().appendQueryParameter("dat", "1").build()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { notes.notify(id, 2, Notification.Builder(app, CH2).setSmallIcon(R.drawable.ic_stat).setContentTitle("Đã khôi phục ghi nhớ").setContentText("Giờ nhắc cũ đã qua. Chạm để chọn giờ khác.").setContentIntent(open).setAutoCancel(true).build()) }
    }

    companion object {
        const val CH = "nhac"
        const val CH2 = "ket-qua"
        const val FINISH = "vn.tomtom.nhonhanh.FINISH"
        const val UNDO = "vn.tomtom.nhonhanh.UNDO"
        const val FIRE = "vn.tomtom.nhonhanh.FIRE"
        const val TICK = "vn.tomtom.nhonhanh.TICK"
        const val SEEN = "vn.tomtom.nhonhanh.SEEN"
        const val LATER = "vn.tomtom.nhonhanh.LATER"
    }
}

class RemindReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = c.applicationContext as App
        // Đang đổi sổ: không xếp hàng chờ van. Lần nhắc này không mất, app tự rà lại hết lịch nhắc ngay sau khi đổi xong hoặc khi không đổi nữa.
        if (app.broken != null || app.changing.value) return
        val id = i.data?.lastPathSegment
        val turn = i.data?.getQueryParameter("lan")?.toLongOrNull()
        val done = goAsync()
        app.scope.launch {
            try {
                when (i.action) {
                    Remind.FIRE -> id?.let { app.remind.sync(it) }
                    Remind.SEEN -> id?.let { app.remind.seen(it, turn) }
                    Remind.FINISH -> id?.let { app.remind.finish(it, turn) }
                    Remind.UNDO -> id?.let { app.remind.undo(it, i) }
                    Remind.LATER -> id?.let { app.remind.later(it, turn = turn) }
                    Remind.TICK -> Widgets.refresh(app, 0)
                    else -> { app.remind.syncAll(); Widgets.refresh(app, 0) }   // khởi động lại, cập nhật app, đổi giờ
                }
            } finally { done.finish() }
        }
    }
}
