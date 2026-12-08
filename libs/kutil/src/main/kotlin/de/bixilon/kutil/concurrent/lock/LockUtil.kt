package de.bixilon.kutil.concurrent.lock

import kotlin.time.Duration

object LockUtil {

    inline fun <T> Lock.locked(runnable: () -> T): T {
        try {
            lock()
            return runnable.invoke()
        } finally {
            unlock()
        }
    }

    inline fun <T> RWLock.acquired(runnable: () -> T): T {
        try {
            acquire()
            return runnable.invoke()
        } finally {
            release()
        }
    }

    inline fun Object.wait(duration: Duration) = wait(duration.inWholeMilliseconds, (duration.inWholeNanoseconds % 1000000L).toInt())
}
