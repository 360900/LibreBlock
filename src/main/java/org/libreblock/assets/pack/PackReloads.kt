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
import kotlin.math.pow

interface ReloadHooks {
    /** False once the owner of the reload is gone: it then neither applies nor publishes anything */
    fun active(): Boolean = true

    /** A reload of [packs] starts, [manual] for the debug key, [recovery] the failure a recovery reload follows */
    fun reloading(manual: Boolean, packs: List<Pack>, recovery: Throwable?) = Unit

    /** Waits until no loading overlay of an earlier reload shows, before a reload that is not a recovery rescans the packs */
    fun awaitOverlay() = Unit

    /** A reload starts and the loading overlay comes up, without fade-in for a [recovery]; the result is called once the reload is over */
    fun started(recovery: Boolean): () -> Unit = {}

    /** Opens [packs] and rebuilds every asset cache; throws on failure */
    fun apply(packs: List<Pack>)

    /** Any successful reload completion */
    fun succeeded() = Unit

    /** The server pack manager recovers before the selection is reset */
    fun recoverServerPacks() = Unit

    fun serverRecoveryFailed() = Unit

    fun clearOptions() = Unit

    fun toast(title: String, message: String?) = Unit

    /** Removes the overlay, leaves any world and opens the title screen */
    fun abort() = Unit

    /** Number of reload listeners for the loading progress. */
    fun listeners(): Int = 0

    fun crash(error: Throwable): Unit = throw error
}

/**
 * Actual progress of the running reload.
 * The pack lookups are rebuilt first, which prepares every reload listener at once; then each listener applies in its own main-thread step.
 */
class ReloadProgress {
    @Volatile
    private var listeners = 0

    @Volatile
    private var prepared = 0

    @Volatile
    private var startedSteps = 0

    @Volatile
    private var finishedSteps = 0

    val actual: Double
        get() {
            val listeners = listeners
            val startedSteps = startedSteps
            if (listeners == 0 && startedSteps == 0) return 0.0
            return PackReloads.actualProgress(0, finishedSteps, prepared, 0, startedSteps, listeners)
        }

    fun reset() {
        listeners = 0
        prepared = 0
        startedSteps = 0
        finishedSteps = 0
    }

    /** Runs [preparation] (the pack lookup rebuilds), then every one of [listeners] as one main-thread step */
    fun run(preparation: List<() -> Unit>, listeners: List<() -> Unit>) {
        reset()
        this.listeners = listeners.size
        for (step in preparation) step()
        prepared = listeners.size
        for (listener in listeners) {
            startedSteps++
            listener()
            finishedSteps++
        }
    }
}

/** Pack reloads with recovery: a failed reload drops the user's packs and retries */
class PackReloads(private val repository: PackRepository, private val hooks: ReloadHooks) {
    private val progressLock = Any()

    @Volatile
    var progress = 0.0
        private set
    private var startedTasks = 0
    private var finishedTasks = 0
    private var startedSteps = 0
    private var finishedSteps = 0
    private var prepared = 0
    private var listeners = 0

    private fun reportLocked() {
        val denominator = 2 * startedTasks + 2 * startedSteps + listeners
        progress = if (denominator == 0) 0.0 else actualProgress(finishedTasks, finishedSteps, prepared, startedTasks, startedSteps, listeners)
    }

    private fun startTask() {
        val listeners = hooks.listeners()
        synchronized(progressLock) {
            startedTasks = 1
            finishedTasks = 0
            startedSteps = 0
            finishedSteps = 0
            prepared = 0
            this.listeners = listeners
            reportLocked()
        }
    }

    fun listenerFinished() {
        synchronized(progressLock) {
            if (prepared < listeners) prepared++
            reportLocked()
        }
    }

    @Synchronized
    fun reload(startup: Boolean = false, manual: Boolean = false) {
        if (!hooks.active()) return
        hooks.awaitOverlay()
        startTask()
        if (!startup) repository.refresh()
        synchronized(progressLock) {
            finishedTasks = 1
            reportLocked()
        }
        run(null, manual)
    }

    private fun run(recovery: Throwable?, manual: Boolean = false, message: String? = null) {
        val recovered = recovery != null || message != null
        val listeners = hooks.listeners()
        synchronized(progressLock) {
            if (startedTasks == 0) {
                startedTasks = 1
                finishedTasks = 1
            }
            startedSteps = 1
            finishedSteps = 0
            prepared = 0
            this.listeners = listeners
            reportLocked()
        }
        hooks.reloading(manual, repository.selected, recovery)
        val finished = hooks.started(recovered)
        // The overlay can take a while to cover the screen.
        val failure = try {
            if (hooks.active()) hooks.apply(repository.selected)
            null
        } catch (error: Throwable) {
            error
        } finally {
            synchronized(progressLock) {
                finishedSteps = 1
                reportLocked()
            }
            finished()
        }
        if (failure is InterruptedException) {
            Thread.currentThread().interrupt()
            throw failure
        }
        if (failure != null) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Pack reload failed (recovery=$recovered): $failure" }
        if (!hooks.active()) return
        if (failure == null) {
            hooks.succeeded()
            if (recovered) hooks.toast(LOAD_FAIL, message)
            return
        }
        if (recovered) {
            hooks.serverRecoveryFailed()
            hooks.abort()
            hooks.toast(LOAD_FAIL, null)
        } else {
            recoverOrCrash(failure)
        }
    }

    /** A reload that did not go through [reload], like a video settings one, failed: recovery as for a failed [reload]. */
    @Synchronized
    fun failed(error: Throwable) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Resource reload failed: $error" }
        if (hooks.active()) recoverOrCrash(error)
    }

    /** The shader system reported a failure while rendering */
    @Synchronized
    fun runtimeFailure(error: Throwable) {
        Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Shader runtime failure: $error" }
        if (!hooks.active()) return
        when {
            repository.rebuild(emptyList()) != repository.selected -> recover(error, RUNTIME_FAILURE)
            repository.selected.size <= 1 -> hooks.crash(error)
            else -> {
                hooks.serverRecoveryFailed()
                hooks.abort()
                hooks.toast(LOAD_FAIL, null)
            }
        }
    }

    private fun recoverOrCrash(failure: Throwable) {
        if (repository.selected.size > 1) recover(failure) else hooks.crash(failure)
    }

    private fun recover(failure: Throwable? = null, message: String? = null) {
        hooks.recoverServerPacks()
        if (!hooks.active()) return
        repository.select(emptyList())
        hooks.clearOptions()
        // Recovery is a non-startup reload: the server source may have dropped a failed activation (data/resource-packs 35, 40, 68).
        repository.refresh()
        run(failure, message = message)
    }

    companion object {
        const val LOAD_FAIL = "resourcePack.load_fail"
        const val RUNTIME_FAILURE = "resourcePack.runtime_failure"
        const val RETENTION = 0.85

        /** Shown loading progress after [ticks] ticks moving towards [actual] */
        fun progress(shown: Double, actual: Double, ticks: Double) = (shown + (1.0 - RETENTION.pow(ticks)) * (actual - shown)).coerceIn(0.0, 1.0)

        fun actualProgress(finishedTasks: Int, finishedSteps: Int, prepared: Int, startedTasks: Int, startedSteps: Int, listeners: Int) = (2.0 * finishedTasks + 2.0 * finishedSteps + prepared) / (2.0 * startedTasks + 2.0 * startedSteps + listeners)
    }
}
