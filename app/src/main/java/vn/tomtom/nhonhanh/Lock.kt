package vn.tomtom.nhonhanh

import android.app.Activity
import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Khóa giao diện bằng vân tay, khuôn mặt hoặc mã khóa của máy. Đây không phải mã hóa dữ liệu. */
class Lock(private val app: Application) : Application.ActivityLifecycleCallbacks {
    private val p = app.getSharedPreferences("khoa", Context.MODE_PRIVATE)
    private val guard = app.getSystemService(KeyguardManager::class.java)
    val on get() = p.getBoolean("on", false)
    var grace: Long
        get() = p.getLong("grace", 60_000)
        set(v) { p.edit().putLong("grace", v).apply() }
    val locked = MutableStateFlow(on)
    private var shown = 0
    private var hiddenAt = 0L
    private val open = HashSet<Activity>()

    fun available() = guard.isDeviceSecure
    fun set(v: Boolean) { p.edit().putBoolean("on", v).apply(); locked.value = false; open.forEach { secure(it) }; hide() }
    private fun hide() { val a = app as App; if (a.broken == null) { Widgets.refresh(a, 0); a.scope.launch { a.remind.redact() } } }
    fun unlocked() { locked.value = false }

    @Suppress("DEPRECATION")
    /** null khi máy không còn khóa màn hình. Lúc đó KHÔNG được mở: người dùng phải đặt lại khóa máy. */
    fun prompt() = guard.createConfirmDeviceCredentialIntent("Mở khóa Nhớ Nhanh", "Xác nhận bằng khóa của máy")

    // Ẩn nội dung khỏi màn Ứng dụng gần đây khi đã bật khóa.
    private fun secure(a: Activity) { if (on) a.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }

    override fun onActivityCreated(a: Activity, b: Bundle?) { open += a; secure(a) }
    override fun onActivityStarted(a: Activity) { if (shown++ == 0 && on && hiddenAt > 0 && SystemClock.elapsedRealtime() - hiddenAt > grace) locked.value = true }
    override fun onActivityStopped(a: Activity) { if (--shown == 0) hiddenAt = SystemClock.elapsedRealtime() }
    override fun onActivityDestroyed(a: Activity) { open -= a }
    override fun onActivityResumed(a: Activity) {}
    override fun onActivityPaused(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}
}
