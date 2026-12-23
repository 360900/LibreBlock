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
package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.AssetsManager
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import javax.imageio.ImageIO

internal object TextureTestUtil {
    class Pack(val files: Map<ResourceLocation, ByteArray>) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path]?.let(::ByteArrayInputStream)
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path in files) this else null
        override fun listAssets(prefix: String, suffix: String) = files.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) }
    }

    fun png(width: Int, height: Int, argb: Int, bottom: Int = argb) = ByteArrayOutputStream().also { out ->
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) {
            val color = if (y < height / 2) argb else bottom
            for (x in 0 until width) image.setRGB(x, y, color)
        }
        ImageIO.write(image, "png", out)
    }.toByteArray()

    fun Texture.argb(x: Int, y: Int) = data.collect()[0].let { (it.getA(x, y) shl 24) or (it.getR(x, y) shl 16) or (it.getG(x, y) shl 8) or it.getB(x, y) }

    fun RenderContext.upload() {
        textures.static.load(null)
        textures.static.upload(null)
    }

    /** Play textures are registered after the initial upload, so their named entries survive a reload. */
    fun RenderContext.prepare(lower: Map<ResourceLocation, ByteArray>, upper: Map<ResourceLocation, ByteArray>, atlases: Boolean = true) {
        this::queue.forceSet(Queue(runner = Runnable::run))
        profile = environment.profiles.rendering
        environment.assets += Pack(upper)
        environment.assets += Pack(lower)
        textures.loadDefaultTextures()
        upload()
        if (atlases) textures.atlases = TextureAtlasRegistry.build(environment.assets, 4, TextureFiltering.NONE, 2, 16384)
    }

    fun CodePointRenderer.draw(): Texture {
        val drawn = mutableListOf<Texture>()
        val consumer = object : CharVertexConsumer {
            override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = error("Unexpected quad")

            override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
                drawn += texture as Texture
            }
        }
        render(Vec2f(10f, 20f), TextRenderProperties.DEFAULT, ChatColors.WHITE, null, false, false, 1f, consumer, null)
        return drawn.single()
    }
}
