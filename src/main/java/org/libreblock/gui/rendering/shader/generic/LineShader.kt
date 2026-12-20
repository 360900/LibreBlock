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

package org.libreblock.gui.rendering.shader.generic

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.fog.FogManager
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineLogic
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.FogShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader

/** Lines expanded to screen-space quads (rendering/shaders-core). */
class LineShader(
    native: NativeShader,
) : Shader(native), FogShader {
    override var cameraPosition: Vec3f by cameraPosition()
    override var fog: FogManager by fog()

    var viewMatrix by uniform("uViewMatrix", Mat4f())
    private var projection by uniform("uProjectionMatrix", Mat4f())
    var projectionMatrix: Mat4f
        get() = projection
        set(value) {
            projection = value
            orthographic = value[3, 2] == 0.0f
        }
    private var orthographic by uniform("uOrthographic", false)
    var screenSize by uniform("uScreenSize", Vec2f(1.0f, 1.0f))
    var lineWidth by uniform("uLineWidth", 2.5f)
    var viewScale by uniform("uViewScale", BlockOutlineLogic.SHRINK)
    var color by uniform("uColor", RGBAColor(0, 0, 0, 255))

    /** Whether endpoints behind the view-space plane z = -0.05 are clipped, which only gizmo lines are: every draw sets it, as renderers share this program. */
    var clip by uniform("uClip", false)

    /** The pixel-width gizmo line pipeline. */
    fun useGizmo(context: RenderContext, width: Float) {
        use()
        viewMatrix = context.camera.matrix.viewMatrix
        projectionMatrix = context.camera.matrix.projectionMatrix
        screenSize = Vec2f(context.window.size)
        lineWidth = width
        color = ChatColors.WHITE
        clip = true
    }

    init {
        native.defines["LAYERING"] = "${BlockOutlineLogic.LAYERING}f"
    }
}
