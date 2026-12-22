/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.session.play.tick

import org.libreblock.gui.rendering.gui.hud.elements.other.TutorialHost
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.schedule.RepeatedTask
import de.bixilon.kutil.concurrent.schedule.TaskScheduler
import de.bixilon.kutil.concurrent.schedule.TaskScheduler.runLater
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.config.DebugOptions
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.world.ambient.AmbientDisplay
import org.libreblock.gui.rendering.Rendering
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.ticking
import org.libreblock.protocol.packets.c2s.play.ClientTickEndC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.MonotonicClock
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.Duration.Companion.milliseconds

/** Runs the client ticks at the timer's target interval, at most 10 per frame (world/time-weather-sync). */
class SessionTicker(private val session: PlaySession) {
    private val tasks: MutableList<Runnable> = CopyOnWriteArrayList()
    private val skipPaused: MutableSet<Runnable> = CopyOnWriteArraySet()
    private val level: MutableSet<Runnable> = HashSet()
    private val renderer: MutableSet<Runnable> = CopyOnWriteArraySet()
    private val lock = Lock.lock()
    private val running = AtomicBoolean(false)
    private val frame = ReentrantLock()
    private val driver = RepeatedTask(POLL, priority = ThreadPool.Priorities.HIGH) { run() }
    private var registered = false
    val timer get() = TickTimer.GAME
    val driving get() = registered


    fun init() {
        addDefault()
        session::state.observe(this) {
            if (!it.ticking) {
                unregister()
            } else {
                // Ticks are postponed 10 ticks
                // When joining/respawning the lock on chunks, etc is the performance bottleneck and makes the game laggy.
                runLater(TickUtil.TIME_PER_TICK * 10) { register() }
            }
        }
    }

    private val entities = Runnable {
        session.world.entities.tick()
        session.world.chunks.tick()
        session.player.physics().sendMovement()
    }

    private val audio = Runnable {
        session.world.music.clientTick(timer.paused) { session.world.audio?.tick(it) }
    }

    private fun addDefault() {
        tasks += Runnable { if (!session.world.loaded) session.camera.effect.clear() }
        tasks += Runnable { session.camera.interactions.tick(timer.paused) }
        tasks += Runnable { TutorialHost.look(session) }
        tasks += Runnable { session.secureChat.tick() }
        tasks += skipPaused(level(entities))
        tasks += level(audio)
        tasks += skipPaused(Runnable { TutorialHost.tick(session) })
        tasks += skipPaused(level(Runnable { session.world.tick() }))
        tasks += skipPaused(Runnable { session.debugSamples.connectionTick() })
        tasks += skipPaused(Runnable {
            val manager = SingleplayerSessions.manager(session) ?: return@Runnable
            manager.followViewDistance(session.profiles.block.viewDistance)
            manager.followSimulationDistance(session.profiles.block.simulationDistance)
            manager.followEntityDistance()
        })
        tasks += Runnable { SingleplayerSessions.manager(session)?.followPause(timer.paused, session.world.ticks.frozen) }
        tasks += Runnable {
            session.debugSubscriber.tick()
            if (!timer.paused && (session.connection as? NetworkConnection)?.state != ProtocolStates.CONFIGURATION) session.deferred.tick() // the reconfiguration screen ticks it then
        }
        tasks += Runnable { session.player.items.creative.sync.tick() }
        tasks += Runnable {
            val runtime = Runtime.getRuntime()
            val rendering = Rendering.current
            session.telemetry.tickPerformanceMetrics(
                nowMs = MonotonicClock.millis,
                fps = rendering?.fpsCounter?.fps ?: 0,
                frameDurationNanos = rendering?.fpsCounter?.lastFrameDurationNanos ?: 0L,
                totalMemoryBytes = runtime.totalMemory(),
                freeMemoryBytes = runtime.freeMemory(),
                maxMemoryBytes = runtime.maxMemory(),
                renderDistance = session.world.view.viewDistance,
            )
        }

        if (DebugOptions.LIGHT_DEBUG_MODE || DebugOptions.INFINITE_TORCHES) {
            tasks += skipPaused(Runnable { session.player.items.inventory.items[44] = ItemStack(session.registries.item["minecraft:torch"]!!, Int.MAX_VALUE) })
        }
        tasks += skipPaused(level(Runnable {
            session.world.environment.tick()
            AmbientDisplay.tick(session)
        }))
    }

    /** Runs [block] outside the ticks of a frame, so received packets land before the next frame's ticks. */
    fun <T> exclusive(block: () -> T): T = frame.withLock(block)

    private fun level(runnable: Runnable) = runnable.also { level += it }

    private fun skipPaused(runnable: Runnable) = runnable.also { skipPaused += it }

    /** The driver for a session no render loop draws; a drawn session is ticked by the main loop through [frame]. */
    private fun run() {
        if (Rendering.current?.session === session) return
        frame(TickTimer.millis(), wait = true) ?: return
        timer.frozen = session.world.loaded && !session.world.runsNormally
    }

    /**
     * Advances the timer to [now], calls [due] with the ticks to do, then runs at most 10 of them, all under the tick lock; null while another frame runs.
     * Without [wait], also null while a packet holds the lock: the render thread must not block on it, as a packet may wait for the render thread, and the time carries over to the next frame.
     */
    fun frame(now: Long, wait: Boolean = false, due: (Int) -> Unit = {}): Int? {
        if (!running.compareAndSet(false, true)) return null
        try {
            if (wait) frame.lock() else if (!frame.tryLock()) return null
            try {
                val world = session.world
                val ticks = timer.advance(now, TickTimer.target(world.loaded, world.runsNormally, world.ticks.millisPerTick))
                due(ticks)
                for (i in 0 until minOf(TickTimer.MAX_TICKS, ticks)) tick()
                return ticks
            } finally {
                frame.unlock()
            }
        } finally {
            running.set(false)
        }
    }

    private fun tick() {
        ClientCrashes.ticks++
        val paused = timer.paused
        if (!paused && session.world.loaded) session.world.ticks.tick()
        for (task in tasks) {
            if (paused && task in skipPaused) continue
            if (task in renderer && !session.world.loaded) continue
            try {
                task.run()
            } catch (error: Throwable) {
                if (task in level && ClientCrashes.enabled) return worldTickCrash(error)
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { error }
            }
        }
        if (!paused && session.world.loaded) session.connection.send(ClientTickEndC2SP())
    }

    /** The level tick wrapper of spec other/gaps-9, thrown on the main thread at its next frame. */
    private fun worldTickCrash(error: Throwable) {
        ClientCrashes.store(ClientCrashes.worldTick(error, session.takeIf { it.world.loaded }))
        unregister()
    }


    private fun register() {
        if (registered) {
            return
        }
        lock.lock()
        if (registered || !session.state.ticking) {
            lock.unlock()
            return
        }

        TaskScheduler += driver

        registered = true
        lock.unlock()
    }

    private fun unregister() {
        if (!registered) {
            return
        }
        lock.lock()

        TaskScheduler -= driver
        registered = false
        lock.unlock()
    }

    fun register(runnable: Runnable) {
        tasks += skipPaused(runnable)
    }

    /** The renderer tick, which runs before the entity ticks of the same client tick (other/gaps-12), only while a level is loaded and unpaused (rendering/camera). */
    fun registerRenderer(runnable: Runnable) {
        skipPaused += runnable
        renderer += runnable
        val index = tasks.indexOf(entities)
        if (index < 0) tasks += runnable else tasks.add(index, runnable)
    }

    operator fun plusAssign(runnable: Runnable) = register(runnable)

    operator fun minusAssign(runnable: Runnable) {
        tasks -= runnable
        skipPaused -= runnable
        renderer -= runnable
    }

    private companion object {
        val POLL = 5.milliseconds
    }
}
