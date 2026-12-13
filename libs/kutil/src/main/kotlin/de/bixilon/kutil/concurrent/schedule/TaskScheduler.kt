/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.concurrent.schedule

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.shutdown.AbstractShutdownReason
import de.bixilon.kutil.shutdown.ShutdownManager
import de.bixilon.kutil.time.Delay
import de.bixilon.kutil.time.DurationUtil
import de.bixilon.kutil.time.TimeUtil.now
import de.bixilon.kutil.time.TimeUtil.sleep
import kotlin.time.Duration
import kotlin.time.Duration.Companion.INFINITE
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

object TaskScheduler {
    private val repeated: MutableSet<RepeatedTask> = LinkedHashSet()
    private val queued: MutableSet<QueuedTask> = LinkedHashSet()
    private val lock = Lock.lock()
    /** Receives a fatal error of one scheduling round instead of ending the scheduler; it must not throw. */
    @Volatile var errorHandler: ((Throwable) -> Unit)? = null
    private val thread = Thread({ Thread.currentThread().setOptions(); loop() }, "TaskSchedulerThread").apply { start() }

    init {
        DefaultThreadPool.init()
    }

    private fun Thread.setOptions() {
        priority = Thread.MAX_PRIORITY
        uncaughtExceptionHandler = Thread.UncaughtExceptionHandler { _: Thread, error: Throwable ->
            error.printStackTrace()
            ShutdownManager.shutdown("TaskScheduler quit unexpectedly!", AbstractShutdownReason.CRASH)
        }
    }

    @JvmName("workQueued")
    private fun MutableIterator<QueuedTask>.work(time: TimeSource.Monotonic.ValueTimeMark): Duration {
        var sleep = INFINITE
        while (hasNext()) {
            val task = next()
            val next = task.next
            val remaining = next - time
            if (remaining > ZERO) {
                sleep = DurationUtil.minOf(sleep, remaining)
                continue
            }
            remove()
            task.enqueue(time)

            sleep = DurationUtil.minOf(sleep, task.next - time)
        }

        return sleep
    }

    @JvmName("workRepeated")
    private fun MutableIterator<RepeatedTask>.work(time: TimeSource.Monotonic.ValueTimeMark): Duration {
        var sleep = INFINITE
        while (hasNext()) {
            val task = next()
            val remaining = task.next - time
            if (remaining > ZERO) {
                sleep = DurationUtil.minOf(sleep, remaining)
                continue
            }
            if (task.isExecuting) {
                // well...that should not happen
                sleep = DurationUtil.minOf(sleep, 1.milliseconds)
                continue
            }
            task.enqueue(time)

            sleep = DurationUtil.minOf(sleep, task.next - time)
        }

        return sleep
    }

    private fun work(): Duration {
        val time = now()
        val sleep = minOf(
            this.queued.iterator().work(time),
            this.repeated.iterator().work(time),
        )
        if (sleep < 1.milliseconds) return 1.milliseconds // minimum sleep, be sure not to draw 100% cpu

        return sleep
    }

    private fun loop() {
        while (true) {
            try {
                val sleep = lock.locked {
                    Thread.interrupted() // clear interrupted flag
                    work()
                }
                sleep(sleep)
            } catch (_: InterruptedException) {
                continue
            } catch (error: VirtualMachineError) {
                val handler = errorHandler ?: throw error
                handler(error)
            }
        }
    }


    fun runLater(delay: Delay, runnable: Runnable): QueuedTask {
        val task = QueuedTask(
            delay = delay,
            runnable = runnable,
        )
        addTask(task)
        return task
    }

    fun addTask(task: RepeatedTask) = lock.locked {
        task.reset()
        repeated += task
        thread.interrupt()
    }

    fun addTask(task: QueuedTask) = lock.locked {
        task.reset()
        queued += task
        thread.interrupt()
    }

    operator fun plusAssign(task: RepeatedTask) = addTask(task)
    operator fun plusAssign(task: QueuedTask) = addTask(task)

    fun removeTask(task: RepeatedTask) = lock.locked { repeated -= task }
    fun removeTask(task: QueuedTask) = lock.locked { queued -= task }

    operator fun minusAssign(task: RepeatedTask) = removeTask(task)
    operator fun minusAssign(task: QueuedTask) = removeTask(task)
}
