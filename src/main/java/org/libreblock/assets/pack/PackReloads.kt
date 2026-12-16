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

    fun crash(error: Throwable): Unit = throw error
}

/** Pack reloads with recovery: a failed reload drops the user's packs and retries */
class PackReloads(private val repository: PackRepository, private val hooks: ReloadHooks) {

    @Synchronized
    fun reload(startup: Boolean = false) {
        if (!hooks.active()) return
        if (!startup) repository.refresh()
        run(false)
    }

    private fun run(recovery: Boolean) {
        val finished = hooks.started(recovery)
        // The overlay can take a while to cover the screen.
        val failure = try {
            if (hooks.active()) hooks.apply(repository.selected)
            null
        } catch (error: Throwable) {
            error
        } finally {
            finished()
        }
        if (failure is InterruptedException) {
            Thread.currentThread().interrupt()
            throw failure
        }
        if (failure != null) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Pack reload failed (recovery=$recovery): $failure" }
        if (!hooks.active()) return
        if (failure == null) {
            hooks.succeeded()
            if (recovery) hooks.toast(LOAD_FAIL, null)
            return
        }
        if (recovery) {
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

    private fun recoverOrCrash(failure: Throwable) {
        if (repository.selected.size > 1) recover() else hooks.crash(failure)
    }

    private fun recover() {
        hooks.recoverServerPacks()
        if (!hooks.active()) return
        repository.select(emptyList())
        hooks.clearOptions()
        // Recovery is a non-startup reload: the server source may have dropped a failed activation (data/resource-packs 35, 40, 68).
        repository.refresh()
        run(true)
    }

    companion object {
        const val LOAD_FAIL = "resourcePack.load_fail"
        const val RETENTION = 0.85

        /** Shown loading progress after [ticks] ticks moving towards [actual] */
        fun progress(shown: Double, actual: Double, ticks: Double) = (shown + (1.0 - RETENTION.pow(ticks)) * (actual - shown)).coerceIn(0.0, 1.0)

        fun actualProgress(finishedTasks: Int, finishedSteps: Int, prepared: Int, startedTasks: Int, startedSteps: Int, listeners: Int) = (2.0 * finishedTasks + 2.0 * finishedSteps + prepared) / (2.0 * startedTasks + 2.0 * startedSteps + listeners)
    }
}
