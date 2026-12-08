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

package de.bixilon.kutil.concurrent.worker.tree

import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantLock
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.concurrent.worker.WorkerStates
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.ParentLatch
import de.bixilon.kutil.latch.SimpleLatch

class TreeWorker(
    private val tree: TaskTree,
    private val pool: ThreadPool = DefaultThreadPool,
    private val forcePool: Boolean = false,
) {
    private val lock = ReentrantLock()
    var state: WorkerStates = WorkerStates.PREPARING
        private set


    private fun TaskNode.getNext(): TaskNode? {
        if (started) return null

        if (this.children.isEmpty()) {
            return this
        }
        for (child in children) {
            child.getNext()?.let { return it }
        }
        return null
    }

    private fun TaskTree.getNext(): TaskNode? = lock.locked {
        for (index in 0 until children.size) {
            val task = children[index]

            if (task.children.isEmpty()) {
                this.children.removeAt(index)
                return task
            }
            return task.getNext() ?: continue
        }

        return null
    }

    private fun TaskNode.getNextUp(): TaskNode? = lock.locked {
        for (child in children) {
            child.getNext()?.let { return it }
        }

        for (parent in parents) {
            try {
                parent.getNext()?.let { return it }
            } catch (error: NullPointerException) {
                error.printStackTrace()
            }
        }

        return null
    }

    private fun next(previous: TaskNode?): TaskNode? {
        var next = previous?.getNextUp()
        if (next != null) {
            tree.children -= next
        } else {
            next = tree.getNext()
        }

        return next
    }

    fun work(progress: AbstractLatch? = null) {
        assert(state == WorkerStates.PREPARING)
        this.state = WorkerStates.WORKING

        val latch = ParentLatch(this.tree.size, progress)
        val running = SimpleLatch(0)

        var next: TaskNode? = null

        var error: Throwable? = null

        while (true) {
            if (latch.count == 0) break
            error?.let { throw it }
            lock.lock()

            next = next(next)
            if (next == null) {
                lock.unlock()
                running.awaitOrChange()
                continue
            }
            assert(!next.started)
            next.started = true
            lock.unlock()
            running.inc()

            val task = next
            pool += ThreadPoolRunnable(forcePool = forcePool) {
                try {
                    task.executor.invoke(progress)

                    lock.locked {
                        for (parent in task.parents) {
                            parent.children -= task
                        }
                    }
                } catch (exception: Throwable) {
                    error = exception
                } finally {
                    latch.dec()
                    running.dec()
                }
            }
        }

        latch.await()
        error?.let { throw it }

        this.state = WorkerStates.FINISHED
    }
}
