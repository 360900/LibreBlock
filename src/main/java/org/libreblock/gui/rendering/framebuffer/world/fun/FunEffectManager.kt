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

package org.libreblock.gui.rendering.framebuffer.world.`fun`

import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.FramebufferShader

class FunEffectManager(
    private val context: RenderContext,
) {
    private val effects: MutableMap<ResourceLocation, FunEffect> = mutableMapOf()
    var effect: FunEffect? = null
        private set
    val shader: FramebufferShader?
        get() = effect?.shader
    private var effectUsed = 0


    init {
        context.input.bindings.register(
            libreblock("switch_fun_settings"),
            KeyBinding(
                KeyActions.MODIFIER to setOf(KeyCodes.KEY_F4),
                KeyActions.PRESS to setOf(KeyCodes.KEY_J),
            )
        ) {
            effectUsed++
            if (effectUsed > DefaultFunEffects.size) {
                effectUsed = 0
            }
            if (effectUsed == 0) {
                effect = null
            } else {
                setEffect(DefaultFunEffects[effectUsed - 1])
            }
        }
    }

    fun setEffect(effect: FunEffectFactory<*>?) {
        if (effect == null) {
            this.effect = null
            return
        }
        this.effect = this.effects.getOrPut(effect.identifier) { effect.build(context) }
    }

    fun preDraw() {
        effect?.update()
        effect?.preDraw()
    }

    fun reset() {
        effect = null
    }
}
