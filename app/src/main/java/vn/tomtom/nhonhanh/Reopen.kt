package vn.tomtom.nhonhanh

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.system.Os
import android.system.OsConstants
import kotlin.concurrent.thread

/**
 * Mở lại app bằng tiến trình mới. Chạy ở tiến trình riêng: đợi tiến trình cũ tắt HẲN rồi mới mở màn chính.
 * Nếu tiến trình cũ tự mở mình rồi tắt, Android có lúc gắn màn hình mới vào tiến trình đang chết và bỏ luôn màn hình đó.
 */
class Reopen : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val old = intent.getIntExtra("pid", 0)
        thread {
            if (old > 0) {
                Process.killProcess(old)
                val end = System.currentTimeMillis() + 5000
                while (alive(old) && System.currentTimeMillis() < end) Thread.sleep(20)
                Thread.sleep(200)   // để hệ thống kịp ghi nhận tiến trình cũ đã tắt
            }
            startActivity(Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)))
            finish()
            Thread.sleep(500)
            Runtime.getRuntime().exit(0)
        }
    }
    private fun alive(pid: Int) = try { Os.kill(pid, 0); true } catch (e: android.system.ErrnoException) { e.errno != OsConstants.ESRCH }

    companion object {
        /** Tiến trình phụ không được đụng tới dữ liệu, nhật ký đổi sổ hay lịch nhắc. */
        fun here() = runCatching { java.io.File("/proc/self/cmdline").readText().trim('\u0000').endsWith(":molai") }.getOrDefault(false)

        /** App đang bị ẩn thì Android không cho mở màn hình; khi đó tiến trình vẫn tắt và lần mở sau sẽ làm nốt. */
        fun go(c: Context) {
            runCatching { c.startActivity(Intent(c, Reopen::class.java).putExtra("pid", Process.myPid()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
            thread { Thread.sleep(6000); Runtime.getRuntime().exit(0) }
        }
    }
}
