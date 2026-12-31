/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.Overlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager.Companion.OVERLAY_Z
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder

abstract class SimpleOverlay(
    protected val context: RenderContext,
) : Overlay {
    protected abstract val texture: Texture
    protected open val shader = context.shaders.genericTexture2dShader
    private var mesh: Mesh? = null
    private var revision = -1
    protected open val color: RGBAColor get() = ChatColors.WHITE
    protected open val uvStart get() = Vec2f.EMPTY
    protected open val uvEnd get() = Vec2f.ONE
    protected open val extent get() = 1.0f
    protected var invalid = true


    /** Device coordinates of the quad point ([x], [y]) */
    protected open fun corner(x: Float, y: Float) = Vec2f(x, y)

    protected open fun createMesh(): Mesh {
        val mesh = SimpleTextureMeshBuilder(context)

        val color = color

        val e = extent
        val start = corner(-e, -e)
        val end = corner(+e, +e)
        mesh.addVertex(start.x, start.y, OVERLAY_Z, texture, texture.transformUV(Vec2f(uvStart.x, uvEnd.y)), color)
        mesh.addVertex(start.x, end.y, OVERLAY_Z, texture, texture.transformUV(Vec2f(uvStart.x, uvStart.y)), color)
        mesh.addVertex(end.x, end.y, OVERLAY_Z, texture, texture.transformUV(Vec2f(uvEnd.x, uvStart.y)), color)
        mesh.addVertex(end.x, start.y, OVERLAY_Z, texture, texture.transformUV(Vec2f(uvEnd.x, uvEnd.y)), color)
        mesh.addIndexQuad()

        return mesh.bake()
    }

    /** Draws with the shaders of a resource pack; false if there are none for it */
    protected open fun drawPack(mesh: Mesh) = false

    private fun updateMesh() {
        this.mesh?.unload()
        this.mesh = createMesh()
        this.mesh?.load()
        this.revision = context.textures.static.revision
        this.invalid = false
    }

    override fun draw() {
        if (!texture.uploaded) {
            invalid = true
            return
        }
        if (invalid || revision != context.textures.static.revision) {
            updateMesh()
        }
        val mesh = this.mesh ?: return

        if (drawPack(mesh)) return
        shader.use()
        shader.textureUnit = ShaderTextureIds.array(texture.shaderId)
        mesh.draw()
    }

    override fun unload() {
        mesh?.unload()
        mesh = null
    }
}
