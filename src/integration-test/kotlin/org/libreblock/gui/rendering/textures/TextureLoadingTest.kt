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

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.loader.file.PNGTextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import javax.imageio.ImageIO

@Test(groups = ["textures"])
class TextureLoadingTest {

    private class Pack(val files: Map<ResourceLocation, ByteArray>) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path]?.let(::ByteArrayInputStream)
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path in files) this else null
        override fun listAssets(prefix: String, suffix: String) = files.keys.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) }
    }

    private fun png(width: Int, height: Int, argb: Int) = ByteArrayOutputStream().also { out ->
        ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).apply { for (y in 0 until height) for (x in 0 until width) setRGB(x, y, argb) }, "png", out)
    }.toByteArray()

    private fun context(atlases: Boolean): RenderContext {
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
        assets += Pack(mapOf(
            minecraft("textures/entity/plain.png") to png(4, 4, 0x80FF0000.toInt()),
            minecraft("textures/entity/broken.png") to png(4, 4, 0xFFFFFFFF.toInt()),
            minecraft("textures/entity/broken.png.mcmeta") to """{"texture":{"clamp":1}}""".toByteArray(),
            minecraft("textures/block/stone.png") to png(16, 16, 0xFF7F7F7F.toInt()),
            minecraft("textures/block/lamp.png") to png(16, 32, 0xFFFFFF00.toInt()),
            minecraft("textures/block/lamp.png.mcmeta") to """{"animation":{}}""".toByteArray(),
            minecraft("textures/misc/blurred.png") to png(4, 4, 0xFFFFFFFF.toInt()),
            minecraft("textures/misc/blurred.png.mcmeta") to """{"texture":{"blur":true}}""".toByteArray(),
            minecraft("textures/misc/clamped.png") to png(4, 4, 0xFFFFFFFF.toInt()),
            minecraft("textures/misc/clamped.png.mcmeta") to """{"texture":{"blur":false,"clamp":true}}""".toByteArray(),
            minecraft("textures/gui/sprites/widget/plain.png") to png(20, 4, 0xFFFFFFFF.toInt()),
            minecraft("textures/gui/sprites/widget/plain.png.mcmeta") to """{"texture":{"blur":true}}""".toByteArray(),
        ))
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context.environment = RenderEnvironment(SelectedProfiles::class.java.allocate(), assets, null)
        if (atlases) context.textures.atlases = TextureAtlasRegistry.build(assets, 4, TextureFiltering.NONE, 2, 16384)
        return context
    }

    private fun load(context: RenderContext, path: String) = Texture(PNGTextureLoader(minecraft(path))).apply { load(context) }

    private fun Texture.argb(x: Int, y: Int) = data.collect()[0].let { (it.getA(x, y) shl 24) or (it.getR(x, y) shl 16) or (it.getG(x, y) shl 8) or it.getB(x, y) }

    fun `absent standalone texture is the missing image`() {
        val texture = load(context(false), "textures/entity/none.png")
        assertEquals(texture.size.x, 16)
        assertEquals(texture.argb(8, 0), 0xFFF800F8.toInt())
        assertEquals(texture.argb(0, 0), 0xFF000000.toInt())
        assertNull(texture.sprite)
    }

    fun `invalid texture section is the missing image`() {
        assertEquals(load(context(false), "textures/entity/broken.png").argb(8, 0), 0xFFF800F8.toInt())
    }

    fun `standalone texture keeps its pixels`() {
        val texture = load(context(true), "textures/entity/plain.png")
        assertEquals(texture.size.x, 4)
        assertEquals(texture.argb(1, 1), 0x80FF0000.toInt())
        assertEquals(texture.transparency, TextureTransparencies.TRANSLUCENT)
        assertNull(texture.sprite)
    }

    fun `standalone texture sampler follows its texture section`() {
        val context = context(true)
        assertEquals(load(context, "textures/misc/blurred.png").sampler, TextureSampler(linear = true, addressing = TextureSampler.Addressing.REPEAT))
        assertEquals(load(context, "textures/misc/clamped.png").sampler, TextureSampler(linear = false, addressing = TextureSampler.Addressing.CLAMP))
        assertEquals(load(context, "textures/entity/plain.png").sampler, TextureSampler.STANDALONE)
    }

    fun `missing or invalid standalone texture is nearest and repeat`() {
        assertEquals(load(context(false), "textures/entity/none.png").sampler, TextureSampler.STANDALONE)
        assertEquals(load(context(false), "textures/entity/broken.png").sampler, TextureSampler.STANDALONE)
    }

    fun `atlas sprites ignore blur and clamp, gui sprites clamp`() {
        val context = context(true)
        assertEquals(load(context, "textures/block/stone.png").sampler, TextureSampler.SPRITE)
        val gui = load(context, "textures/gui/sprites/widget/plain.png")
        assertEquals(gui.sprite?.id, minecraft("widget/plain"))
        assertEquals(gui.sampler, TextureSampler.GUI)
    }

    fun `atlas texture comes from its sprite`() {
        val context = context(true)
        val stone = load(context, "textures/block/stone.png")
        assertEquals(stone.sprite?.id, minecraft("block/stone"))
        assertEquals(stone.argb(3, 3), 0xFF7F7F7F.toInt())
        val lamp = load(context, "textures/block/lamp.png")
        assertNotNull(lamp.animation)
        assertEquals(lamp.size.y, 16)
        assertEquals(context.textures.static.animator.size, 1)
    }

    fun `rebuild reloads every uploaded texture from the current atlases with the new mipmap levels`() {
        val context = context(true)
        context::profile.forceSet(createProfiles().rendering)
        val static = context.textures.static
        val stone = static.create(minecraft("textures/block/stone.png"))
        val lamp = static.create(minecraft("textures/block/lamp.png"))
        static.load(null)
        static.upload(null)
        val animation = lamp.animation!!
        val sprite = stone.sprite!!
        assertEquals(stone.data.collect().size, 1)

        context.textures.atlases = TextureAtlasRegistry.build(context.environment.assets, 4, TextureFiltering.NONE, 2, 16384)
        static.rebuild(2)

        assertEquals(static.mipmaps, 2)
        assertNotSame(stone.sprite, sprite)
        assertEquals(stone.data.collect().map { it.size.x }, listOf(16, 8, 4))
        assertEquals(lamp.data.collect().size, 3)
        assertNotSame(lamp.animation, animation)
        assertEquals(static.animator.size, 1)
    }
}
