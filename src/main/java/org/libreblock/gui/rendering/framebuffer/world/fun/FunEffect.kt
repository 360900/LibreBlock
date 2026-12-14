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

import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.FramebufferShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader

interface FunEffect : Identified {
    val context: RenderContext
    val shader: FramebufferShader

    fun update() {}
    fun preDraw() {}


    fun <T : FramebufferShader> createShader(vertex: ResourceLocation = libreblock("framebuffer/world.vsh"), fragment: ResourceLocation = libreblock("framebuffer/world.fsh"), creator: (NativeShader) -> T): T {
        val native = context.system.shader.create(vertex = vertex, fragment = fragment)
        native.defines["DISABLE_ALPHA_DISCARD"] = ""
        val shader = creator(native)
        shader.load()
        shader.use()

        return shader
    }
}
