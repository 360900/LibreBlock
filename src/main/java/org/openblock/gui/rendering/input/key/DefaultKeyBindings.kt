/*
 * OpenBlock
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

package org.openblock.gui.rendering.input.key

import org.openblock.config.key.KeyActions
import org.openblock.config.key.KeyBinding
import org.openblock.config.key.KeyCodes
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.gui.rendering.RenderContext
import org.openblock.util.KUtil.format

object DefaultKeyBindings {
    val SCREENSHOT = openblock("take_screenshot")
    val FULLSCREEN = openblock("toggle_fullscreen")

    fun register(context: RenderContext) {
        val bindings = context.input.bindings
        val window = context.window
        val session = context.session

        bindings.register(SCREENSHOT, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_F2),
            ignoreConsumer = true,
        )) { context.queue += { context.screenshotTaker.takeScreenshot() } }


        bindings.register(FULLSCREEN, KeyBinding(
            KeyActions.PRESS to setOf(KeyCodes.KEY_F11),
            ignoreConsumer = true,
        )) {
            val next = !window.fullscreen
            window.fullscreen = next
            session.util.sendDebugMessage("Fullscreen: ${next.format()}")
        }
    }
}
