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

package org.libreblock.client.resourcepack

import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class ReloadPipeline(private val executor: ExecutorService = EXECUTOR) {
    interface Step {
        fun prepare()
        fun apply()
        fun discard() = Unit
    }

    fun <T> step(prepareValue: () -> T, applyValue: (T) -> Unit): Step = object : Step {
        private var value: T? = null
        private var prepared = false
        private var applied = false

        override fun prepare() {
            value = prepareValue()
            prepared = true
        }

        @Suppress("UNCHECKED_CAST")
        override fun apply() {
            val prepared = value as T
            applyValue(prepared)
            applied = true
            value = null
            this.prepared = false
        }

        override fun discard() {
            if (!applied && prepared) {
                (value as? AutoCloseable)?.let { closeable -> runCatching { closeable.close() } }
            }
            value = null
            prepared = false
        }
    }

    /** Prepares every step in parallel, each one runs [prepared] when it is done. */
    fun prepare(steps: List<Step>, prepared: () -> Unit = {}) {
        val futures = steps.map { step -> executor.submit { step.prepare(); prepared() } }
        var failure: Throwable? = null
        for (future in futures) {
            try {
                future.get()
            } catch (error: ExecutionException) {
                if (failure == null) failure = error.cause ?: error
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                discard(steps)
                throw error
            }
        }
        if (failure != null) {
            discard(steps)
            throw failure
        }
    }

    /** Applies the steps in order, each one through [run]. */
    fun apply(steps: List<Step>, run: (() -> Unit) -> Unit = { it() }) {
        for ((index, step) in steps.withIndex()) {
            try {
                run(step::apply)
            } catch (error: Throwable) {
                for (remaining in index until steps.size) steps[remaining].discard()
                throw error
            }
        }
    }

    fun discard(steps: List<Step>) {
        for (step in steps) runCatching { step.discard() }
    }

    companion object {
        private val EXECUTOR: ExecutorService = Executors.newCachedThreadPool { Thread(it, "Pack reload prepare").apply { isDaemon = true } }
    }
}
