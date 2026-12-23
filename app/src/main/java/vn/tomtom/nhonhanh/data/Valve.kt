package vn.tomtom.nhonhanh.data

import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Van duy nhất mà mọi truy vấn và giao dịch của cơ sở dữ liệu phải đi qua, gọi từ đâu cũng vậy.
 * Đóng van: việc đang chạy được làm cho xong, việc đến sau xếp hàng chờ. Mở lại: chạy tiếp đúng thứ tự.
 */
class Valve : Executor {
    private val n = AtomicInteger()
    private val pool = ThreadPoolExecutor(4, 4, 10, TimeUnit.SECONDS, LinkedBlockingQueue()) { Thread(it, "nn-db-${n.incrementAndGet()}") }.apply { allowCoreThreadTimeOut(true) }
    private val lock = Object()
    private val waiting = ArrayDeque<Runnable>()
    private var active = 0
    private var shut = false

    override fun execute(r: Runnable) { synchronized(lock) { if (shut) waiting.addLast(r) else start(r) } }
    private fun start(r: Runnable) { active++; pool.execute { try { r.run() } finally { synchronized(lock) { active--; lock.notifyAll() } } } }

    /** Đóng van và đợi việc dở dang xong. Quá giờ thì mở lại và trả về false: không ngắt ngang giao dịch nào. */
    fun close(ms: Long): Boolean = synchronized(lock) {
        shut = true
        val end = System.nanoTime() + ms * 1_000_000
        while (active > 0) { val left = (end - System.nanoTime()) / 1_000_000; if (left <= 0) { open(); return false }; lock.wait(left) }
        true
    }
    fun open() = synchronized(lock) { shut = false; while (waiting.isNotEmpty()) start(waiting.removeFirst()) }
}
