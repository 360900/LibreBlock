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
package org.libreblock.gui.rendering.chunk.entities.shader

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.shader.AbstractShader

/** A shader that draws the end portal and end gateway layers of end_portal.glsl. */
interface EndLayerShader : AbstractShader {
    var sky: Int
    var skyUVEnd: Vec2f
    var portal: Int
    var portalUVEnd: Vec2f
    var time: Float
}
