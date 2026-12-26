package app.mpvnova.player

/** Coordinates access to libmpv, which exposes one process-wide native handle. */
internal object MpvRuntimeOwnership {
    private var taken = false

    @Synchronized
    fun tryAcquire(): Boolean {
        if (taken) return false
        taken = true
        return true
    }

    @Synchronized
    fun destroyAndRelease(destroyNative: () -> Unit) {
        try {
            destroyNative()
        } finally {
            taken = false
        }
    }
}
