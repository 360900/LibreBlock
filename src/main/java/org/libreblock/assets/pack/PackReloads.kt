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
    /** Starts and ends one outer reload (including its recovery), for hooks that fence callbacks against a client generation. */
    fun begin() = Unit
    fun end() = Unit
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
        hooks.begin()
        try {
            if (!hooks.active()) return
            if (!startup) repository.refresh()
            run(false, null)
        } finally {
            hooks.end()
        }
    }

    private fun run(recovery: Boolean, message: String?) {
        if (!hooks.active()) return
        val finished = hooks.started(recovery)
        var finishCalled = false
        fun finish() {
            if (finishCalled) return
            finishCalled = true
            finished()
        }
        try {
            if (!hooks.active()) {
                finish()
                return
            }
            hooks.apply(repository.selected)
        } catch (error: Throwable) {
            finish()
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Pack reload failed (recovery=$recovery): $error" }
            if (!hooks.active()) return
            if (recovery) {
                hooks.serverRecoveryFailed()
                hooks.abort()
                hooks.toast(LOAD_FAIL, null)
                return
            }
            if (repository.selected.size > 1) return recover(null)
            hooks.crash(error)
            return
        }
        finish()
        if (!hooks.active()) return
        hooks.succeeded()
        if (recovery) hooks.toast(LOAD_FAIL, message)
    }

    private fun recover(message: String?) {
        if (!hooks.active()) return
        hooks.recoverServerPacks()
        if (!hooks.active()) return
        repository.select(emptyList())
        if (!hooks.active()) return
        hooks.clearOptions()
        if (!hooks.active()) return
        // Recovery is a non-startup reload: the server source may have dropped a failed activation (data/resource-packs 35, 40, 68).
        repository.refresh()
        if (!hooks.active()) return
        run(true, message)
    }

    /** A runtime failure reported by the shader system */
    @Synchronized
    fun runtimeFailure(error: Throwable) {
        hooks.begin()
        try {
            if (!hooks.active()) return
            if (repository.rebuild(emptyList()) != repository.selected) return recover(RUNTIME_FAILURE)
            if (!hooks.active()) return
            if (repository.selected.size == 1) {
                hooks.crash(error)
                return
            }
            hooks.abort()
            hooks.toast(LOAD_FAIL, null)
        } finally {
            hooks.end()
        }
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
