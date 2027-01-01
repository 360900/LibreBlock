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

package org.libreblock.gui.rendering.light

import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.input.key.DebugKeyBindings

class RenderLight(val context: RenderContext) {
    private val session get() = context.requireSession()
    val map = Lightmap(this)

    fun init() {
        map.init()

        context.input.bindings.register(
            FULLBRIGHT,
            KeyBinding(
                KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
                KeyActions.STICKY to setOf(KeyCodes.KEY_C),
            ),
            pressed = context.environment.profiles.rendering.light.fullbright,
        ) {
            context.environment.profiles.rendering.light.fullbright = it
            session.util.sendDebugMessage(DebugKeyBindings.state("debug.key.fullbright", it))
        }
    }

    fun updateAsync() {
        map.updateAsync()
    }

    fun update() {
        map.update()
    }

    fun unload() {
        map.unload()
    }

    private companion object {
        val FULLBRIGHT = libreblock("fullbright")
    }
}
