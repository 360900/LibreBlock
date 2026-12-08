package de.bixilon.kutil.concurrent.lock.locks.reentrant

import de.bixilon.kutil.concurrent.lock.Lock
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import java.util.concurrent.locks.ReentrantLock as JavaReentrantLock


class ReentrantLock private constructor(
    private val lock: JavaReentrantLock = JavaReentrantLock(),
) : Lock {
    override val isLocked get() = lock.isLocked

    constructor() : this(JavaReentrantLock())

    override fun lock() = lock.lock()
    override fun lock(timeout: Duration) = lock.tryLock(timeout.inWholeNanoseconds, TimeUnit.NANOSECONDS)
    override fun unlock() = lock.unlock()

    override fun toString() = lock.toString()
}
