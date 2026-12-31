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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.gui.rendering.gui.hud.elements.other.TutorialHost
import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.schedule.QueuedTask
import de.bixilon.kutil.concurrent.schedule.TaskScheduler
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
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
import org.libreblock.protocol.via.ViaTranslation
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
    /** The next wake up; null while the render loop ticks the session. */
    private var driver: QueuedTask? = null
    private var registered = false
    /** The timer of everything drawn: of the session once it is attached, of the menus before. */
    val timer get() = TickTimer.GAME
    /** The session's time while it is not drawn and the menus use [timer]; each goes on where the other stopped. */
    private val own = TickTimer()
    @Volatile
    private var separate = false
    private val drawn get() = Rendering.current?.session === session
    val driving get() = registered


    fun init() {
        session.world.environment.sampler.reset()
        addDefault()
        session::state.observe(this) {
            if (!it.ticking) {
                unregister()
            } else {
                register()
            }
        }
    }

    private val entities = named("level") {
        if (!session.world.loaded) return@named // no level while reconfiguring, so no local player to move
        val profiler = profiler()
        profiler("entities") { session.world.entities.tick() }
        profiler("chunks") { session.world.chunks.tick() }
        profiler("movement") { session.player.physics().sendMovement() }
    }

    private val audio: Runnable = named("audio") {
        session.world.music.clientTick(timer.paused) { session.world.audio?.tick(it) }
    }

    val teleports = TeleportAnswers { session.connection.send(it) }

    /** A task under its own name in the frame profile. */
    private class Named(val name: String, private val task: Runnable) : Runnable by task

    private fun named(name: String, task: Runnable): Runnable = Named(name, task)

    private fun addDefault() {
        tasks += named("teleports") { teleports.tick() }
        tasks += named("load") { session.load.tick() }
        tasks += Runnable { if (!session.world.loaded) session.camera.effect.clear() }
        tasks += named("interactions") { session.camera.interactions.tick(timer.paused) }
        tasks += named("tutorial") { TutorialHost.look(session) }
        tasks += named("chat") { session.secureChat.tick() }
        tasks += skipPaused(level(entities))
        tasks += level(audio)
        tasks += skipPaused(named("tutorial") { TutorialHost.tick(session) })
        tasks += skipPaused(level(named("world") {
            val world = session.world
            if (world.loaded) {
                world.environment.updateDarkening()
                if (world.runsNormally) world.tickTime()
            }
            world.tick()
        }))
        tasks += skipPaused(Runnable { session.debugSamples.connectionTick() })
        tasks += skipPaused(named("singleplayer") {
            val manager = SingleplayerSessions.manager(session) ?: return@named
            manager.followViewDistance(session.profiles.block.viewDistance)
            manager.followSimulationDistance(session.profiles.block.simulationDistance)
            manager.followEntityDistance()
        })
        tasks += named("singleplayer") { SingleplayerSessions.manager(session)?.followPause(timer.paused, session.world.ticks.frozen) }
        tasks += named("debug") {
            session.debugSubscriber.tick()
            if (!timer.paused && (session.connection as? NetworkConnection)?.state != ProtocolStates.CONFIGURATION) session.deferred.tick() // the reconfiguration screen ticks it then
        }
        tasks += named("creative") { session.player.items.creative.tick() }
        tasks += named("telemetry") {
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
        tasks += skipPaused(level(named("environment") {
            if (!session.world.loaded) return@named // the attributes keep their defaults
            session.world.environment.tick()
            profiler()("ambient") { AmbientDisplay.tick(session) }
        }))
    }

    /** Runs [block] outside the ticks of a frame, so received packets land before the next frame's ticks. */
    fun <T> exclusive(block: () -> T): T = frame.withLock(block)

    private fun level(runnable: Runnable) = runnable.also { level += it }

    private fun skipPaused(runnable: Runnable) = runnable.also { skipPaused += it }

    /** The driver for a session no render loop draws; a drawn session is ticked by the main loop through [frame]. */
    private fun run() {
        try {
            background(TickTimer.millis())
        } finally {
            lock.locked { if (registered && !drawn) drive() else driver = null }
        }
    }

    /** The render loop stopped drawing the session, after which nothing else calls [frame]. */
    internal fun undrawn() = lock.locked { if (registered && driver == null) drive() }

    /** Wakes up for the next tick. */
    private fun drive() {
        driver?.let { TaskScheduler -= it } // of a run that ended after the session registered again
        val wait = (if (separate) own else timer).untilTick(TickTimer.millis()).milliseconds.coerceAtMost(LONGEST)
        val task = QueuedTask(wait, priority = ThreadPool.Priorities.HIGH) { run() }
        driver = task
        TaskScheduler += task
    }

    /** Advances the session, not drawn, to [now] and runs the due ticks; null once it is drawn. */
    fun background(now: Long): Int? {
        if (drawn) return null
        return locked(wait = true) {
            if (drawn) return@locked null // attached while waiting: the main loop counts this time
            if (!separate && Rendering.current != null) separate = true // detached: the menus have the timer now
            val timer = if (separate) own else timer
            val ticks = timer.advance(if (separate) maxOf(now, own.last) else now, target())
            run(ticks, counted = Rendering.current == null)
            timer.frozen = session.world.loaded && !session.world.runsNormally
            ticks
        }
    }

    /** The player may hold keys for ticks that a packet held up. */
    @Volatile private var holding = false

    /**
     * Advances the timer to [now], calls [due] with the ticks to do, then runs at most 10 of them, all under the tick lock; null while another frame runs or a packet holds the lock:
     * the render thread must not block on it, as a packet may wait for the render thread, and the time carries over to the next frame, with the keys the due ticks had to read.
     * The first frame of a session that was not drawn before ends the menus' time with their due ticks and goes on with the session's.
     */
    fun frame(now: Long, due: (Int) -> Unit = {}): Int? {
        val readsKeys = !timer.paused && session.world.loaded && session.load.tracker == null
        if (!readsKeys) session.player.dropKeys()
        val ticks = advance(now, due)
        if (ticks == null && readsKeys) {
            session.player.holdKeys((if (separate) own else timer).due(now, target()))
            holding = true
        }
        return ticks
    }

    private fun advance(now: Long, due: (Int) -> Unit): Int? = locked(wait = false) {
        val ticks: Int
        if (separate) {
            val menu = timer.advance(now, TickTimer.BASE)
            ticks = own.advance(maxOf(now, own.last), target())
            timer.follow(own)
            separate = false
            due(menu)
            ClientCrashes.ticks += menu
            run(ticks, counted = false)
        } else {
            ticks = timer.advance(now, target())
            due(ticks)
            run(ticks, counted = true)
        }
        own.follow(timer)
        ticks
    }

    private fun target() = TickTimer.target(session.world.loaded, session.world.runsNormally, session.world.ticks.millisPerTick)

    private fun <T> locked(wait: Boolean, block: () -> T?): T? {
        if (!running.compareAndSet(false, true)) return null
        try {
            if (wait) frame.lock() else if (!frame.tryLock()) return null
            try {
                return block()
            } finally {
                frame.unlock()
            }
        } finally {
            running.set(false)
        }
    }

    /** Runs the [due] ticks, at most 10; [counted] as the client's unless the menus' ticks of the same time are. */
    private fun run(due: Int, counted: Boolean) {
        for (i in 0 until minOf(TickTimer.MAX_TICKS, due)) {
            if (counted) ClientCrashes.ticks++
            tick()
        }
    }

    /** The profile of the frame the ticks run in, null while no frame is profiled or this is not the render thread. */
    private fun profiler() = Rendering.current?.takeIf { Thread.currentThread() === it.thread }?.profiler

    private fun tick() {
        val profiler = profiler()
        val paused = timer.paused
        val holding = holding
        if (holding) session.player.startKeys()
        if (!paused && session.world.loaded) session.world.ticks.tick()
        for (task in tasks) {
            if (paused && task in skipPaused) continue
            if (task in renderer && !session.world.loaded) continue
            try {
                profiler((task as? Named)?.name ?: OTHER) { task.run() }
            } catch (error: Throwable) {
                if (task in level && ClientCrashes.enabled) return worldTickCrash(error)
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { error }
            }
        }
        if (paused || !session.world.loaded) return
        if (holding) this.holding = session.player.endKeys()
        if (!standsStill()) session.connection.send(ClientTickEndC2SP())
    }

    /** The translation tells a 1.8 server with each tick end without a movement that the player stands where it is, also in the air: not for a player that does not tick yet, the server kicks it for flying, and not before the answer to a teleport. */
    private fun standsStill() = (session.load.tracker != null || teleports.holding) && ViaTranslation.older(session.connection, ProtocolVersion.v1_9)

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

        own.restart(TickTimer.millis())
        separate = !drawn
        registered = true
        drive()
        lock.unlock()
    }

    private fun unregister() {
        if (!registered) {
            return
        }
        lock.lock()

        driver?.let { TaskScheduler -= it }
        driver = null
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
        const val OTHER = "other"
        /** Of a server with slow ticks, too: it can go back to the usual rate in between. */
        val LONGEST = 50.milliseconds
    }
}
