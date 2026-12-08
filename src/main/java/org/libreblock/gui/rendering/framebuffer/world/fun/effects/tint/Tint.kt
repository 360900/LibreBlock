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

package org.libreblock.gui.rendering.framebuffer.world.`fun`.effects.tint

import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.`fun`.FunEffect
import org.libreblock.gui.rendering.framebuffer.world.`fun`.FunEffectFactory
import org.libreblock.util.Backports.nextIntPort
import java.util.*

class Tint(override val context: RenderContext) : FunEffect {
    override val identifier: ResourceLocation get() = Tint.identifier
    override val shader = createShader(fragment = libreblock("framebuffer/world/fun/tint.fsh")) { TintShader(it) }
    private var updateUniform = true
    var color = Random().let { RGBColor(it.nextIntPort(20, 255), it.nextIntPort(20, 255), it.nextIntPort(20, 255)) }
        set(value) {
            field = value
            updateUniform = true
        }

    override fun update() {
        if (updateUniform) {
            shader.tintColor = color.rgba()
            updateUniform = false
        }
    }


    companion object : FunEffectFactory<Tint> {
        override val identifier = libreblock("tint")

        override fun build(context: RenderContext): Tint {
            return Tint(context)
        }
    }
}
