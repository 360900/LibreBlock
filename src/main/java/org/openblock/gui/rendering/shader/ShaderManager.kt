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

package org.openblock.gui.rendering.shader

import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.gui.rendering.RenderContext
import org.openblock.gui.rendering.shader.generic.ColorShader
import org.openblock.gui.rendering.shader.generic.Generic2dTextureShader
import org.openblock.gui.rendering.shader.generic.GenericTextureShader

class ShaderManager(
    val context: RenderContext,
) {
    val genericColorShader = context.system.shader.create(openblock("generic/color")) { ColorShader(it) }
    val genericTextureShader = context.system.shader.create(openblock("generic/texture")) { GenericTextureShader(it) }
    val genericTexture2dShader = context.system.shader.create(openblock("generic/texture_2d")) { Generic2dTextureShader(it) }


    fun postInit() {
        genericColorShader.load()
        genericTextureShader.load()
        genericTexture2dShader.load()
    }
}
