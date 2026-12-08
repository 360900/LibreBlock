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

package org.openblock.gui.rendering.framebuffer.world.`fun`

import org.openblock.data.registries.identified.Identified
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.registries.identified.ResourceLocation
import org.openblock.gui.rendering.RenderContext
import org.openblock.gui.rendering.framebuffer.FramebufferShader
import org.openblock.gui.rendering.system.base.shader.NativeShader

interface FunEffect : Identified {
    val context: RenderContext
    val shader: FramebufferShader

    fun update() {}
    fun preDraw() {}


    fun <T : FramebufferShader> createShader(vertex: ResourceLocation = openblock("framebuffer/world.vsh"), fragment: ResourceLocation = openblock("framebuffer/world.fsh"), creator: (NativeShader) -> T): T {
        val native = context.system.shader.create(vertex = vertex, fragment = fragment)
        val shader = creator(native)
        shader.load()
        shader.use()

        return shader
    }
}
