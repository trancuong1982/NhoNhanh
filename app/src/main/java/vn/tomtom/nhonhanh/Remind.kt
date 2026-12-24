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

    fun channel() = notes.createNotificationChannel(NotificationChannel(CH, "Nhắc xem lại ghi nhớ", NotificationManager.IMPORTANCE_DEFAULT))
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
        if (p != r.plan) app.repo.saveFired(id, p)
        if (fired != null) show(f, fired.dueAt!!)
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
    suspend fun redact() = shown().forEach { sync(it) }

    private fun show(f: Full, turn: Long) {
        if (!allowed()) return
        val id = f.note.id
        fun act(a: String) = PendingIntent.getBroadcast(app, 0, Intent(app, RemindReceiver::class.java).setAction(a).setData(link(id).buildUpon().appendQueryParameter("lan", "$turn").build()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(link(id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun base() = Notification.Builder(app, CH).setSmallIcon(R.drawable.ic_stat).setContentTitle("Đến lúc xem lại ghi nhớ").setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
        val n = base().setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(base().build())
            .addAction(Notification.Action.Builder(null, "Đã xem", act(SEEN)).build())
            .addAction(Notification.Action.Builder(null, "Nhắc sau 1 giờ", act(LATER)).build())
        if (!f.note.isPrivate && !app.lock.on) n.setContentText(f.name)
        runCatching { notes.notify(id, 1, n.build()) }
    }

    /** turn: lần nhắc mà nút thuộc về. Nút của lần cũ không được đụng tới kỳ mới. */
    private suspend fun current(id: String, turn: Long?) = app.repo.dao.get(id)?.reminder?.takeIf { turn == null || (it.due && it.dueAt == turn) }
    suspend fun seen(id: String, turn: Long? = null) = current(id, turn)?.let { app.repo.remind(id, it.plan.seen()) }
    suspend fun later(id: String, until: Long = System.currentTimeMillis() + 3_600_000, turn: Long? = null) = current(id, turn)?.let { app.repo.remind(id, it.plan.later(until)) }

    companion object {
        const val CH = "nhac"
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
                    Remind.LATER -> id?.let { app.remind.later(it, turn = turn) }
                    Remind.TICK -> Widgets.refresh(app, 0)
                    else -> { app.remind.syncAll(); Widgets.refresh(app, 0) }   // khởi động lại, cập nhật app, đổi giờ
                }
            } finally { done.finish() }
        }
    }
}
