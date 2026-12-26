package app.mpvnova.player

import java.net.HttpURLConnection
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

private const val CALL_TIMEOUT_MS = 60_000L
private val DEADLINES = ScheduledThreadPoolExecutor(1) { task ->
    Thread(task, "https-deadline").apply { isDaemon = true }
}.apply { removeOnCancelPolicy = true }

/** One job on the network. Another thread can cancel it, and it gives up after [timeoutMillis]. */
internal class HttpsCall(private val timeoutMillis: Long = CALL_TIMEOUT_MS) {
    private val problem = AtomicReference<HttpsProblem?>()
    private val connection = AtomicReference<HttpURLConnection?>()
    private val started = System.nanoTime()

    /** Ends the job on time even while it is stuck waiting for the server. */
    fun startDeadline(): ScheduledFuture<*> =
        DEADLINES.schedule({ stop(HttpsProblem.TIMEOUT) }, timeoutMillis, TimeUnit.MILLISECONDS)

    fun cancel() = stop(HttpsProblem.CANCELLED)

    private fun stop(reason: HttpsProblem) {
        if (!problem.compareAndSet(null, reason)) return
        val open = connection.getAndSet(null) ?: return
        // This may be the main thread, which must not wait for the network.
        thread(name = "https-cancel", isDaemon = true) { open.disconnect() }
    }

    fun checkActive() {
        if (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) >= timeoutMillis) stop(HttpsProblem.TIMEOUT)
        stopped()?.let { throw HttpsException(it) }
    }

    /** Why this job was stopped, if it was. */
    fun stopped(): HttpsProblem? = problem.get()

    fun track(opened: HttpURLConnection) {
        connection.set(opened)
        checkActive()
    }

    fun release(opened: HttpURLConnection) {
        connection.compareAndSet(opened, null)
        opened.disconnect()
    }
}
