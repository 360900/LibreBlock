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

package org.libreblock.test

import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.RenderTestUtil
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.util.MonotonicClock
import org.testng.IInvokedMethod
import org.testng.IInvokedMethodListener
import org.testng.ITestResult

/** Puts back what tests of one class leave behind in objects of the whole process, so no class depends on those that ran before it. */
class SharedStateGuard : IInvokedMethodListener {
    private var type: Class<*>? = null

    override fun beforeInvocation(method: IInvokedMethod, result: ITestResult) {
        val next = result.testClass.realClass
        if (type == next) return
        type = next
        reset()
    }

    companion object {
        /** The models of the registries that every test shares, as they were before a client loaded its own into them. */
        private class Models(registries: Registries) {
            private val items = registries.item.map { it to it.model }
            private val blocks = registries.block.map { it to it.model }
            private val states = registries.block.flatMap { block -> block.states.map { it to it.model } }

            fun restore() {
                for ((item, model) in items) if (item.model !== model) item.model = model
                for ((block, model) in blocks) if (block.model !== model) block.model = model
                for ((state, model) in states) if (state.model !== model) state.model = model
            }
        }

        private var vanilla: Models? = null

        /** Called with the shared registries before any test can change them. */
        fun keep(registries: Registries) {
            vanilla = Models(registries)
        }

        fun reset() {
            RenderTestUtil.end()
            MonotonicClock.unfreeze() // a stopped client leaves it frozen
            TickTimer.GAME.paused = false
            TickTimer.GAME.frozen = false
            vanilla?.restore()
        }
    }
}
