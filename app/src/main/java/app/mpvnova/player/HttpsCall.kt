package app.mpvnova.player

import java.net.HttpURLConnection
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

private const val CALL_TIMEOUT_MS = 60_000L
private val DEADLINES = ScheduledThreadPoolExecutor(1) { task ->
    Thread(task, "https-deadline").apply { isDaemon = true }
}.apply { removeOnCancelPolicy = true }
private val DISCONNECTS = ThreadPoolExecutor(
    0, 4, 30L, TimeUnit.SECONDS, SynchronousQueue(),
    { task -> Thread(task, "https-cancel").apply { isDaemon = true } },
)

/** One job on the network. Another thread can cancel it, and it gives up after [timeoutMillis]. */
internal class HttpsCall(private val timeoutMillis: Long = CALL_TIMEOUT_MS) {
    private val state = AtomicInteger(RUNNING)
    private val connection = AtomicReference<HttpURLConnection?>()
    private val started = System.nanoTime()

    /** Ends the job on time even while it is stuck waiting for the server. */
    fun startDeadline(): ScheduledFuture<*> =
        DEADLINES.schedule({ stop(TIMED_OUT) }, timeoutMillis, TimeUnit.MILLISECONDS)

    fun cancel() = stop(CANCELLED)

    private fun stop(newState: Int) {
        if (state.compareAndSet(RUNNING, newState)) {
            val open = connection.getAndSet(null) ?: return
            try {
                DISCONNECTS.execute(open::disconnect)
            } catch (_: RejectedExecutionException) {
                // The connect and read timeouts still end it.
            }
        }
    }

    fun checkActive() {
        if (Thread.currentThread().isInterrupted) stop(CANCELLED)
        if (TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) >= timeoutMillis) stop(TIMED_OUT)
        stopped()?.let { throw HttpsException(it) }
    }

    /** Why this job was stopped, if it was. */
    fun stopped(): HttpsProblem? = when (state.get()) {
        CANCELLED -> HttpsProblem.CANCELLED
        TIMED_OUT -> HttpsProblem.TIMEOUT
        else -> null
    }

    fun track(opened: HttpURLConnection) {
        connection.set(opened)
        try {
            checkActive()
        } catch (error: HttpsException) {
            release(opened)
            throw error
        }
    }

    fun release(opened: HttpURLConnection) {
        connection.compareAndSet(opened, null)
        opened.disconnect()
    }

    /** From here on the job can't be cancelled any more. */
    fun complete() {
        checkActive()
        if (!state.compareAndSet(RUNNING, COMPLETED)) checkActive()
    }

    private companion object {
        const val RUNNING = 0
        const val COMPLETED = 1
        const val CANCELLED = 2
        const val TIMED_OUT = 3
    }
}
