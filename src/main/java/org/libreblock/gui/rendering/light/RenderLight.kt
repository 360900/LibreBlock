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

import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import org.libreblock.config.DebugOptions
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.eros.util.JavaFXUtil
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.light.debug.LightmapDebugWindow
import org.libreblock.util.KUtil.format
import org.libreblock.util.delegate.JavaFXDelegate.observeFX

class RenderLight(val context: RenderContext) {
    private val session get() = context.requireSession()
    val map = Lightmap(this)
    private val debugWindow = if (DebugOptions.LIGHTMAP_DEBUG_WINDOW) LightmapDebugWindow(map) else null

    fun init() {
        map.init()

        context.input.bindings.register(RECALCULATE, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
            KeyActions.PRESS to setOf(KeyCodes.KEY_A),
        )
        ) {
            DefaultThreadPool += {
                session.world.recalculateLight()
                session.util.sendDebugMessage("Light recalculated and chunk cache cleared!")
            }
        }
        context.input.bindings.register(
            FULLBRIGHT,
            KeyBinding(
                KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
                KeyActions.STICKY to setOf(KeyCodes.KEY_C),
            ),
            pressed = context.environment.profiles.rendering.light.fullbright,
        ) {
            context.environment.profiles.rendering.light.fullbright = it
            session.util.sendDebugMessage("Fullbright: ${it.format()}")
        }
        if (DebugOptions.LIGHTMAP_DEBUG_WINDOW) {
            context::state.observeFX(this) {
                if (it == RenderingStates.RUNNING) {
                    JavaFXUtil.runLater { debugWindow?.show() }
                } else if (it == RenderingStates.QUITTING) {
                    debugWindow?.close()
                }
            }
        }
    }

    fun updateAsync() {
        map.updateAsync()
    }

    fun update() {
        map.update()
        debugWindow?.update()
    }

    fun unload() {
        map.buffer.unload()
    }

    private companion object {
        val RECALCULATE = libreblock("recalculate_light")
        val FULLBRIGHT = libreblock("fullbright")
    }
}
