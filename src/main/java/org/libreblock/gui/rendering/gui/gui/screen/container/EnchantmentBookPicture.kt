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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV

internal class EnchantmentBookPicture(private val gui: GUIRenderer) {
    private val context get() = gui.context
    private val system get() = context.system
    private var shader: BookShader? = null
    private var target: Framebuffer? = null
    private var model: Mesh? = null
    private var pose: Pair<Float, Float>? = null
    private var modelTextureId = -1
    private var textureRevision = -1

    @Volatile
    var texture: ShaderTexture? = null
        private set

    /** Allocate before the GUI mesh reads the picture's texture. */
    fun prepare() {
        val (width, height) = EnchantmentScreen.bookTarget(gui.guiScale)
        val size = Vec2i(width, height)
        val current = target
        if (current?.size == size) return
        current?.delete()
        target = null
        texture = null
        val next = system.createFramebuffer(size, 1.0f, texture = TextureModes.GUI_PICTURE, depth = DepthModes.DEPTH32F)
        val previous = system.framebuffer
        next.init()
        system.framebuffer = next
        system.framebuffer = previous
        if (next.textureUnit < 0) {
            next.delete()
            return
        }
        target = next
        val id = ShaderTextureIds.of(next.textureUnit, 0, ShaderTextureIds.CLAMP or ShaderTextureIds.SINGLE_LEVEL)
        texture = GuiBlend.PREMULTIPLIED.texture(PictureTexture(id))
    }

    fun draw(open: Float, flip: Float, book: ShaderTexture) {
        val picture = target ?: return
        val previous = system.framebuffer
        val state = system.settings
        val polygon = system.polygonMode
        try {
            system.framebuffer = picture
            system.reset(faceCulling = false)
            system.polygonMode = PolygonModes.FILL
            system.clear(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER)
            val shader = shader ?: system.shader.create(libreblock("gui/book"), ::BookShader).also {
                it.load()
                this.shader = it
            }
            shader.use()
            shader.unit = ShaderTextureIds.array(book.shaderId)
            val pose = Pair(open, flip)
            val revision = context.textures.static.revision
            if (pose != this.pose || book.shaderId != modelTextureId || textureRevision != revision) {
                model?.dispose()
                model = null
                model = buildModel(open, flip, book).also { it.load() }
                this.pose = pose
                modelTextureId = book.shaderId
                textureRevision = revision
            }
            model?.draw()
        } finally {
            system.framebuffer = previous
            system.set(state)
            system.polygonMode = polygon
        }
        picture.bindTexture()
        gui.shader.use()
        if (!gui.shader.singleArray) gui.shader.native.setTexture("uTextures[${picture.textureUnit}]", picture.textureUnit)
    }

    private fun buildModel(open: Float, flip: Float, book: ShaderTexture): Mesh {
        val matrix = EnchantmentScreen.bookMatrix(open, 0, 0)
        val mesh = SimpleTextureMeshBuilder(context)
        val zeroToOne = system.zeroToOneDepth
        for (quad in EnchantmentScreen.bookQuads(open, flip, book)) {
            val normal = GuiPortrait.normal(matrix, quad, cull = true) ?: continue
            val light = GuiPortrait.diffuse(normal)
            val tint = RGBAColor(light, light, light, 1.0f)
            for (vertex in 0 until 4) {
                val i = vertex * 3
                val p = CodeModelEmitter.transform(matrix, quad.positions[i], quad.positions[i + 1], quad.positions[i + 2])
                val z = if (zeroToOne) 0.5f + p.z / 256.0f else p.z / 128.0f
                val uv = quad.uv[vertex]
                mesh.addVertex(2 * p.x / EnchantmentScreen.BOOK_WIDTH - 1, 1 - 2 * p.y / EnchantmentScreen.BOOK_HEIGHT, z, book, Vec2f(uv.u, uv.v), tint)
            }
            mesh.addIndexQuad(front = true, reverse = false)
        }
        return mesh.bake()
    }

    fun close() {
        texture = null
        target?.delete()
        target = null
        model?.dispose()
        model = null
        pose = null
        shader?.unload()
        shader = null
    }

    private class BookShader(native: NativeShader) : Shader(native) {
        var unit by uniform("uBook", 0) { shader, name, unit -> shader.setTexture(name, unit) }
    }

    private class PictureTexture(override val shaderId: Int) : ShaderTexture {
        override val transparency = TextureTransparencies.TRANSLUCENT
        override fun transformU(u: Float) = u
        override fun transformV(v: Float) = v
        override fun transformUV(uv: Vec2f) = uv
        override fun transformUV(uv: PackedUV) = uv
        override fun transformUV(u: Float, v: Float) = PackedUV(u, v)
    }
}
