/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.opengl.shader.cache

import org.libreblock.gui.rendering.system.window.SharedContext
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.TimeUnit

/**
 * Links programs on one thread per shared context, for drivers that block the calling thread for the whole link.
 * [attach] prepares a thread that bound its context, [build] links there and returns the finished program or null when it failed, [delete] drops a program nobody wants any more.
 * A thread that can not use its context ends; without any thread left every job is done at once and has no program.
 */
class ProgramCompiler(contexts: List<SharedContext>, private val attach: () -> Unit, private val build: (ProgramSource) -> Int?, private val delete: (Int) -> Unit) {
    private val queue = LinkedBlockingDeque<Job>()
    private var working = contexts.size // guarded by queue, like adding to it
    @Volatile
    private var closed = false
    private val workers = contexts.mapIndexed { index, context -> context to Thread({ work(context) }, "Shader compiler#$index").apply { isDaemon = true; start() } }

    class Job internal constructor(internal val action: () -> Int?) {
        internal val latch = CountDownLatch(1)
        internal var abandoned = false

        /** A thread took it; false once [done] if the last thread ended before */
        @Volatile
        var started = false
            internal set

        /** The program, or other object, once [done]; null when it failed */
        var program: Int? = null
            internal set
        val done: Boolean get() = latch.count == 0L
    }

    fun submit(source: ProgramSource): Job {
        val job = Job { build(source) }
        synchronized(queue) { if (working > 0) queue += job else job.latch.countDown() }
        return job
    }

    /** Runs [create] on one of the threads before the queued programs, and waits for the object it made; null when it failed or there is no thread */
    fun run(create: () -> Int?): Int? {
        val job = start(create) ?: return null
        job.latch.await()
        return job.program
    }

    /** Runs [create] on one of the threads, before the queued programs; null without a thread */
    fun start(create: () -> Int?): Job? {
        val job = Job(create)
        return synchronized(queue) { if (working > 0) job.also(queue::addFirst) else null }
    }

    /** Waits for the program of [job]; null when it failed or no thread took it yet, which it then never does */
    fun take(job: Job): Int? {
        if (queue.remove(job)) return null
        job.latch.await()
        return job.program
    }

    /** Nobody takes [job]: it does not start any more, or its program is deleted */
    fun discard(job: Job) {
        if (queue.remove(job)) return
        val program = synchronized(job) {
            job.abandoned = true
            if (job.done) job.program else null
        }
        program?.let(delete)
    }

    private fun work(context: SharedContext) {
        try {
            context.bind()
            try {
                attach()
                while (!closed) run(queue.take())
            } finally {
                context.unbind()
            }
        } catch (_: InterruptedException) {
        } catch (error: Throwable) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "${Thread.currentThread().name} can not link shaders: $error" }
        } finally {
            ended()
        }
    }

    /** Nobody works on the queued jobs once the last thread ended */
    private fun ended() = synchronized(queue) {
        if (--working > 0) return@synchronized
        while (true) (queue.poll() ?: break).latch.countDown()
    }

    private fun run(job: Job) {
        var program: Int? = null
        job.started = true
        try {
            program = job.action()
        } catch (error: Throwable) { // linked again, and reported, by whoever takes it
            Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { error }
        } finally {
            val abandoned = synchronized(job) {
                job.program = program
                job.latch.countDown()
                job.abandoned
            }
            if (abandoned) program?.let(delete)
        }
    }

    /** Render thread: ends the threads and destroys their contexts, but not the one of a thread the driver keeps longer than [CLOSE_SECONDS] */
    fun close() {
        closed = true
        for ((_, thread) in workers) thread.interrupt()
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(CLOSE_SECONDS)
        for ((context, thread) in workers) {
            thread.join(maxOf(1L, TimeUnit.NANOSECONDS.toMillis(end - System.nanoTime())))
            if (!thread.isAlive) context.destroy()
        }
    }

    private companion object {
        const val CLOSE_SECONDS = 3L
    }
}
