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

package org.libreblock.gui.rendering.gui.mesh

import org.libreblock.data.text.formatting.color.RGBAColor

data class GUIVertexOptions(
    val tint: RGBAColor? = null,
    val alpha: Float = 1.0f,
    val glint: Int = 0,
) {

    companion object {

        fun GUIVertexOptions?.glint(mode: Int): GUIVertexOptions? {
            if (mode == 0) return this
            return this?.copy(glint = mode) ?: GUIVertexOptions(glint = mode)
        }

        fun GUIVertexOptions?.copy(tint: RGBAColor? = null, alpha: Float = 1.0f): GUIVertexOptions? {
            if (this == null) return GUIVertexOptions(tint, alpha)
            var outColor = this.tint
            if (tint != null) {
                outColor = outColor?.mix(tint) ?: tint
            }
            val outAlpha = this.alpha * alpha
            if (outColor == null && outAlpha == 1.0f && glint == 0) return null


            return GUIVertexOptions(outColor, alpha = outAlpha, glint = glint)
        }
    }
}
