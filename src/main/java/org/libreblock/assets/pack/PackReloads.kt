/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.assets.pack

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.pow

interface ReloadHooks {
    /** False once the owner of the reload is gone: it then neither applies nor publishes anything */
    fun active(): Boolean = true

    /** A reload of [packs] starts, [manual] for the debug key, [recovery] the failure a recovery reload follows */
    fun reloading(manual: Boolean, packs: List<Pack>, recovery: Throwable?) = Unit

    /** Waits until no loading overlay of an earlier reload shows, before a reload that is not a recovery rescans the packs */
    fun awaitOverlay() = Unit

    /** A reload starts and the loading overlay comes up, without fade-in for a [recovery]; the result is called once the work is over and returns when the overlay finishes */
    fun started(recovery: Boolean): () -> Unit = {}

    /** Opens [packs] and rebuilds every asset cache; throws on failure */
    fun apply(packs: List<Pack>)

    /** Any successful reload completion */
    fun succeeded() = Unit

    /** The server pack manager recovers before the selection is reset */
    fun recoverServerPacks() = Unit

    fun serverRecoveryFailed() = Unit

    fun clearOptions() = Unit

    /** A recovery selected packs that worked before */
    fun saveOptions() = Unit

    fun toast(title: String, message: String?) = Unit

    /** Removes the overlay, leaves any world and opens the title screen */
    fun abort() = Unit

    /** Number of reload listeners for the loading progress. */
    fun listeners(): Int = 0

    fun crash(error: Throwable): Unit = throw error

    /** Memory ran out, which can be the fault of whatever else fills it: gives that up, a world too. True if a world was left for it. */
    fun freeMemory(): Boolean = false

    /** Out of memory without packs to drop: hands [error] to the main loop, which leaves the session. False if there is none, it then counts as any failure */
    fun outOfMemory(error: OutOfMemoryError): Boolean = false
}

/** Actual progress of the running reload: its tasks, the listeners that prepared and their steps on the main thread */
class ReloadProgress {
    private var startedTasks = 0
    private var finishedTasks = 0
    private var startedSteps = 0
    private var finishedSteps = 0
    private var prepared = 0
    private var listeners = 0

    val actual: Double
        @Synchronized get() {
            if (startedTasks + startedSteps + listeners == 0) return 0.0
            return PackReloads.actualProgress(finishedTasks, finishedSteps, prepared, startedTasks, startedSteps, listeners)
        }

    @Synchronized
    fun start(listeners: Int) {
        this.listeners = listeners
        startedTasks = 0
        finishedTasks = 0
        startedSteps = 0
        finishedSteps = 0
        prepared = 0
    }

    fun task(action: () -> Unit) {
        synchronized(this) { startedTasks++ }
        action()
        synchronized(this) { finishedTasks++ }
    }

    @Synchronized
    fun prepared() {
        if (prepared < listeners) prepared++
    }

    fun step(action: () -> Unit) {
        synchronized(this) { startedSteps++ }
        action()
        synchronized(this) { finishedSteps++ }
    }
}

/** Pack reloads with recovery: a failed reload drops the user's packs and retries */
class PackReloads(private val repository: PackRepository, private val hooks: ReloadHooks) {
    val steps = ReloadProgress()
    val progress get() = steps.actual

    /** The [packs] in use, and the ones before them; null if they are not known or did not work */
    private class Loaded(val packs: List<String>? = null, val previous: List<String>? = null)

    private val loaded = AtomicReference(Loaded())
    @Volatile private var opening: List<String>? = null

    /** Whether other packs are selected than those in use, or being opened now; also while that is not known. Those of a server come and go with their own reloads. */
    val outdated: Boolean get() = (opening ?: loaded.get().packs)?.filterNot { it.startsWith(PackSources.SERVER_PREFIX) } != repository.optionIds

    /** [packs] are in use now. The render thread says so for a join: it must not wait for a reload, which may wait for it. */
    fun loaded(packs: List<String>) {
        loaded.updateAndGet { if (packs == it.packs) it else Loaded(packs, it.packs) }
    }

    private fun refresh() {
        steps.start(hooks.listeners())
        steps.task(repository::refresh)
    }

    @Synchronized
    fun reload(startup: Boolean = false, manual: Boolean = false) {
        if (!hooks.active()) return
        hooks.awaitOverlay()
        if (startup) steps.start(hooks.listeners()) else refresh()
        run(null, manual)
    }

    /** [freed] is set for the second try with the same packs after [ReloadHooks.freeMemory], to its result */
    private fun run(recovery: Throwable?, manual: Boolean = false, message: String? = null, freed: Boolean? = null) {
        val recovered = recovery != null || message != null
        hooks.reloading(manual, repository.selected, recovery)
        val finished = hooks.started(recovered || freed != null)
        // The overlay can take a while to cover the screen.
        val packs = repository.selected
        val applied = packs.map { it.id }
        opening = applied
        val failure = try {
            if (hooks.active()) hooks.apply(packs)
            null
        } catch (error: Throwable) {
            error
        } finally {
            finished()
        }
        if (failure == null && hooks.active()) loaded(applied)
        opening = null
        if (failure is InterruptedException) {
            Thread.currentThread().interrupt()
            throw failure
        }
        if (failure != null) logFailure(failure, recovered)
        if (!hooks.active()) return
        if (failure == null) {
            hooks.succeeded()
            if (recovered) hooks.toast(LOAD_FAIL, message) else if (freed == true) hooks.toast(OUT_OF_MEMORY, WORLD_LEFT)
            return
        }
        if (!recovered && freed == null && innocent(failure)) return retry()
        if ((recovered || !droppable) && failure is OutOfMemoryError && hooks.outOfMemory(failure)) return
        if (recovered) giveUp() else recoverOrCrash(failure)
    }

    /** A reload that did not go through [reload], like a video settings one, failed: recovery as for a failed [reload]. Nothing happens if it is about [packs] that are not selected anymore, like those a join was prepared with. */
    @Synchronized
    fun failed(error: Throwable, packs: List<String>? = null) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Resource reload failed: $error" }
        if (!hooks.active()) return
        if (packs != null && packs != repository.selectedIds) return
        if (innocent(error)) return retry()
        if (!droppable && error is OutOfMemoryError && hooks.outOfMemory(error)) return
        recoverOrCrash(error)
    }

    /** The terrain of the loaded [packs] does not fit into the memory. The ones that worked before come back, or else none; where that changes nothing, as with those of a server, the world is left. */
    @Synchronized
    fun terrainFailure(error: PackMemoryError, packs: List<String>) {
        if (!hooks.active()) return
        val working = listOfNotNull(loaded.getAndSet(Loaded()).previous, emptyList()).firstOrNull { ids -> repository.rebuild(ids).map { it.id } != packs }
        when {
            working != null -> recover(error, packs = working)
            packs.size <= 1 -> if (!hooks.outOfMemory(error)) hooks.crash(error)
            else -> giveUp()
        }
    }

    private fun giveUp() {
        hooks.serverRecoveryFailed()
        hooks.abort()
        hooks.toast(LOAD_FAIL, null)
    }

    /** The shader system reported a failure while rendering */
    @Synchronized
    fun runtimeFailure(error: Throwable) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Shader runtime failure: $error" }
        if (!hooks.active()) return
        when {
            repository.rebuild(emptyList()) != repository.selected -> recover(error, RUNTIME_FAILURE)
            repository.selected.size <= 1 -> hooks.crash(error)
            else -> giveUp()
        }
    }

    /** Whether memory ran out without the packs being known as the cause */
    private fun innocent(error: Throwable) = droppable && error is OutOfMemoryError && error !is PackMemoryError

    /** Tries the same packs again with all the memory there is: only packs that fail then as well are dropped. */
    private fun retry() {
        val left = hooks.freeMemory()
        if (hooks.active()) run(null, freed = left)
    }

    /** Whether there are packs a recovery may drop */
    private val droppable get() = repository.selected.size > 1

    private fun recoverOrCrash(failure: Throwable) {
        if (droppable) recover(failure) else hooks.crash(failure)
    }

    private fun recover(failure: Throwable? = null, message: String? = null, packs: List<String> = emptyList()) {
        hooks.recoverServerPacks()
        if (!hooks.active()) return
        repository.select(packs)
        if (packs.isEmpty()) hooks.clearOptions() else hooks.saveOptions()
        // Recovery is a non-startup reload: the server source may have dropped a failed activation (data/resource-packs 35, 40, 68).
        refresh()
        run(failure, message = message)
    }

    companion object {
        const val LOAD_FAIL = "resourcePack.load_fail"
        const val RUNTIME_FAILURE = "resourcePack.runtime_failure"
        const val OUT_OF_MEMORY = "libreblock:packs.memory.title"
        private const val WORLD_LEFT = "libreblock:packs.memory.message"
        const val RETENTION = 0.85

        internal fun logFailure(failure: Throwable, recovery: Boolean) = Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Pack reload failed (recovery=$recovery): $failure" }

        /** Shown loading progress after [ticks] ticks moving towards [actual] */
        fun progress(shown: Double, actual: Double, ticks: Double) = (shown + (1.0 - RETENTION.pow(ticks)) * (actual - shown)).coerceIn(0.0, 1.0)

        fun actualProgress(finishedTasks: Int, finishedSteps: Int, prepared: Int, startedTasks: Int, startedSteps: Int, listeners: Int) = (2.0 * finishedTasks + 2.0 * finishedSteps + prepared) / (2.0 * startedTasks + 2.0 * startedSteps + listeners)
    }
}
