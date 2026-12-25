/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.session.play.tick

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.schedule.QueuedTask
import de.bixilon.kutil.concurrent.schedule.TaskScheduler
import de.bixilon.kutil.profiler.stack.StackedProfiler
import de.bixilon.kutil.profiler.stack.StackedSegment
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.client.ClientAudioTest
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.gui.RenderLoop
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderTestUtil.setRenderingCurrent
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The menu loop and a session that is not attached yet share the client's time but not its timer: each runs 20 ticks per second. */
@Test(groups = ["network"], singleThreaded = true)
class JoinTicksTest {

    /** A client in its menus at 60 frames per second and a session polled every 5 ms, both on simulated time. */
    private class Join(val session: PlaySession, val context: RenderContext, val start: Long) {
        private val loop = RenderLoop(context, exitOnSessionEnd = false)
        private val crashes = ClientCrashes.ticks
        private var now = 0L
        var ticks = 0
        val client get() = (ClientCrashes.ticks - crashes).toInt()

        fun poll(now: Long = this.now) = session.ticker.background(start + now)

        fun frame(time: Long) = time * 60L / 1000L != (time - 1L) * 60L / 1000L

        /** Runs until [end]; every millisecond is one the session is polled in, a frame starts in, both or none. */
        fun until(end: Long) {
            while (now < end) {
                now++
                if (now % 5L == 0L) poll()
                if (frame(now)) TICK_GAME.invoke(loop, start + now)
            }
        }
    }

    private fun join(menuAhead: Long = 0L, test: Join.() -> Unit) {
        val session = createSession()
        val context = Rendering(RenderEnvironment.from(session)).context
        val previous = Rendering.current
        val paused = TickTimer.GAME.paused
        val frozen = TickTimer.GAME.frozen
        MonotonicClock.freeze()
        try {
            context.session = null
            setRenderingCurrent(context)
            session.world.loaded = false
            session.state = PlaySessionStates.JOINING
            val ticker = SessionTicker(session).apply { init() }
            session::ticker.forceSet(ticker)
            session.state = PlaySessionStates.SPAWNING
            TaskScheduler -= DRIVER.get(ticker) as QueuedTask // the test polls
            val start = TickTimer.millis()
            TickTimer.GAME.paused = false
            TickTimer.GAME.restart(start - menuAhead)
            val join = Join(session, context, start)
            ticker += { join.ticks++ }
            join.test()
        } finally {
            session.state = PlaySessionStates.DISCONNECTED
            setRenderingCurrent(previous)
            MonotonicClock.unfreeze()
            TickTimer.GAME.restart(TickTimer.millis())
            TickTimer.GAME.paused = paused
            TickTimer.GAME.frozen = frozen
        }
    }

    fun `menus and joining session both run 20 ticks per second`() = join {
        until(SECOND)
        assertEquals(ticks, 20)
        assertEquals(client, 20)
    }

    fun `the tick rate of the joining session does not slow the menus`() = join {
        session.world.loaded = true
        session.world.ticks.state(10.0f, false)
        session.world.ticks.tick()
        until(SECOND)
        assertEquals(ticks, 10)
        assertEquals(client, 20)
    }

    /** The frame that attaches ends the menus' ticks, all whole ones run; from there on the client ticks when the session does. */
    fun `attaching neither repeats nor loses ticks`() {
        for (attach in listOf(251L, 270L, 517L, 780L)) join(menuAhead = 30L) {
            until(attach)
            context.session = session
            assertNull(poll(attach + 3L))
            var frame = attach + 1L
            while (!frame(frame)) frame++
            until(frame)
            assertEquals(ticks, (frame / 50L).toInt(), "session ticks when attached after $attach ms")
            assertEquals(client, ((frame + 30L) / 50L).toInt(), "menu ticks when attached after $attach ms")
            val menu = client - ticks
            until(SECOND)
            assertEquals(ticks, 20, "attached after $attach ms")
            assertEquals(client - ticks, menu, "attached after $attach ms")
        }
    }

    fun `a frame that starts before the last poll does not count that time again`() = join {
        until(248L)
        poll(252L)
        assertEquals(ticks, 5)
        context.session = session
        until(SECOND)
        assertEquals(ticks, 20)
    }

    fun `a detached session goes on from its last frame`() = join {
        context.session = session
        until(517L)
        context.session = null
        until(SECOND)
        assertEquals(ticks, 20)
        assertEquals(client, 20)
    }

    fun `a session attached while it did not tick starts without a burst`() = join {
        until(100L)
        session.state = PlaySessionStates.JOINING
        context.session = session
        until(517L)
        val before = ticks
        session.state = PlaySessionStates.SPAWNING
        TaskScheduler -= DRIVER.get(session.ticker) as QueuedTask
        until(SECOND)
        assertEquals(ticks - before, 10)
        assertEquals(client, 20)
    }

    /** Waking up for a drawn session would only cost: the render loop ticks it. */
    fun `nothing wakes up for a drawn session`() = join {
        RUN.invoke(session.ticker)
        assertTrue(waiting())
        context.session = session
        RUN.invoke(session.ticker)
        assertNull(DRIVER.get(session.ticker))
        context.session = null
        assertTrue(waiting())
        context.session = session
        RUN.invoke(session.ticker)
        session.state = PlaySessionStates.DISCONNECTED
        context.session = null
        assertNull(DRIVER.get(session.ticker))
    }

    /** Whether the ticker's next wake up is scheduled, also while one just ends */
    private fun Join.waiting(): Boolean {
        repeat(1000) {
            if (LOCK.locked { DRIVER.get(session.ticker) in QUEUED }) return true
            Thread.sleep(10L)
        }
        return false
    }

    fun `the audio player is ticked once while its session is prepared`() = join {
        val audio = AudioPlayer(context.rendering)
        audio.engine.backend = ClientAudioTest.Backend()
        for ((name, value) in listOf("initialized" to true, "loaded" to ASSETS.invoke(audio))) AudioPlayer::class.java.getDeclaredField(name).apply { isAccessible = true }.set(audio, value)
        context.rendering.audioPlayer = audio
        audio.music.delay = 500
        until(250L)
        assertEquals(audio.music.delay, 495)

        context.preparing = session
        audio.attach(session)
        audio.music.delay = 500
        until(SECOND)
        assertEquals(ticks, 20)
        assertEquals(client, 20)
        assertEquals(audio.music.delay, 485)
    }

    fun `the frame profile names what a tick ran`() = join {
        context.session = session
        session.world.loaded = true
        context::thread.forceSet(Thread.currentThread())
        val profiler = StackedProfiler()
        context.profiler = profiler
        until(250L)
        context.profiler = null
        val names = HashSet<String>()
        fun visit(segment: StackedSegment) {
            names += segment.name
            segment.children.forEach(::visit)
        }
        visit(profiler.finish())
        assertTrue(names.containsAll(setOf("level", "entities", "chunks", "movement", "world", "environment", "audio")), "$names")
    }

    private companion object {
        /** A little more than a second, so that rounding does not decide about the last tick. */
        const val SECOND = 1010L
        val TICK_GAME = RenderLoop::class.java.getDeclaredMethod("tickGame", Long::class.java).apply { isAccessible = true }
        val DRIVER = SessionTicker::class.java.getDeclaredField("driver").apply { isAccessible = true }
        val RUN = SessionTicker::class.java.getDeclaredMethod("run").apply { isAccessible = true }
        val QUEUED = TaskScheduler::class.java.getDeclaredField("queued").apply { isAccessible = true }.get(TaskScheduler) as Set<*>
        val LOCK = TaskScheduler::class.java.getDeclaredField("lock").apply { isAccessible = true }.get(TaskScheduler) as Lock

        val ASSETS = AudioPlayer::class.java.getDeclaredMethod("getAssets").apply { isAccessible = true }
    }
}
