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

package org.libreblock.gui.rendering.gui.atlas.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.atlas.RawAtlasElement
import org.libreblock.gui.rendering.gui.widgets.GuiSpriteScaling
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.test.ITUtil.allocate
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException

@Test(groups = ["atlas", "gui"])
class AtlasTextureManagerTest {

    private fun create(): AtlasTextureManager {
        val context = RenderContext::class.java.allocate()

        return AtlasTextureManager(context)
    }

    fun construct() {
        create()
    }

    private fun createTexture(size: Vec2i): TextureBuffer {
        val buffer = RGBA8Buffer(size)
        for (index in 0 until buffer.data.limit()) {
            buffer.data.put(0xFF.toByte())
        }

        for (y in 0 until size.y) {
            for (x in 0 until size.x) {
                val offset = ((size.x * y) + x) * 4
                buffer.data.put(offset, (x + 1).toByte())
            }
        }

        return buffer
    }

    private fun AtlasTexture.getR(x: Int, y: Int): Int {
        return buffer.getR(x, y)
    }

    fun `copy simple texture to atlas texture`() {
        val texture = AtlasTexture(Vec2i(16, 16))
        assertEquals(texture.texture.sampler, TextureSampler.GUI)
        val source = createTexture(Vec2i(4, 4))
        texture.put(Vec2i(1, 1), source, Vec2i(1, 1), Vec2i(3, 3))

        assertEquals(texture.getR(0, 0), 0x00)
        assertEquals(texture.getR(1, 0), 0x00)
        assertEquals(texture.getR(2, 0), 0x00)
        assertEquals(texture.getR(3, 0), 0x00)
        assertEquals(texture.getR(4, 0), 0x00)

        assertEquals(texture.getR(0, 1), 0x00)
        assertEquals(texture.getR(1, 1), 0x02)
        assertEquals(texture.getR(2, 1), 0x03)
        assertEquals(texture.getR(3, 1), 0x04)
        assertEquals(texture.getR(4, 1), 0x00)

        assertEquals(texture.getR(0, 2), 0x00)
        assertEquals(texture.getR(1, 2), 0x02)
        assertEquals(texture.getR(2, 2), 0x03)
        assertEquals(texture.getR(3, 2), 0x04)
        assertEquals(texture.getR(4, 2), 0x00)

        assertEquals(texture.getR(0, 3), 0x00)
        assertEquals(texture.getR(1, 3), 0x02)
        assertEquals(texture.getR(2, 3), 0x03)
        assertEquals(texture.getR(3, 3), 0x04)
        assertEquals(texture.getR(4, 3), 0x00)

        assertEquals(texture.getR(0, 4), 0x00)
        assertEquals(texture.getR(1, 4), 0x00)
        assertEquals(texture.getR(2, 4), 0x00)
        assertEquals(texture.getR(3, 4), 0x00)
        assertEquals(texture.getR(4, 4), 0x00)
    }

    fun `image smaller than declared maps in proportion`() {
        assertEquals(AtlasTextureManager.region(Vec2i(32, 32), Vec2i(0, 0), Vec2i(120, 32), Vec2i(120, 32)), Pair(Vec2i(0, 0), Vec2i(32, 32)))
        assertEquals(AtlasTextureManager.region(Vec2i(64, 64), Vec2i(0, 0), Vec2i(18, 18), Vec2i(32, 32)), Pair(Vec2i(0, 0), Vec2i(36, 36)))
        assertEquals(AtlasTextureManager.region(Vec2i(512, 256), Vec2i(256, 0), Vec2i(512, 256), Vec2i(512, 256)), Pair(Vec2i(256, 0), Vec2i(256, 256)))
    }

    fun `missing texture is generated when no pack has it`() {
        val manager = create()
        val part = manager.add(manager.sprite(MissingTexture.TEXTURE, MemoryAssetsManager()), MissingTexture.TEXTURE, Vec2i(0, 0), Vec2i(16, 16), Vec2i(16, 16))
        assertEquals(part.size, Vec2i(16, 16))
        assertMissing(part.texture)
    }

    fun `only absent files are logged, not the generated missing texture`() {
        val manager = create()
        val assets = MemoryAssetsManager()
        val absent = minecraft("textures/gui/container/absent.png")
        val warnings = LogCapture.warnings("Missing GUI texture") {
            manager.sprite(MissingTexture.TEXTURE, assets)
            manager.sprite(absent, assets)
        }
        assertEquals(warnings, listOf("Missing GUI texture $absent, using the missing sprite"))
    }

    fun `missing standalone atlas element is nearest and repeating`() {
        val manager = create()
        val file = minecraft("textures/gui/container/missing.png")
        val element = RawAtlasElement.deserialize(file, MemoryAssetsManager(), mapOf("resolution" to listOf(16, 16))).load(manager)
        assertEquals(element.texture.sampler, TextureSampler.STANDALONE)
    }

    fun `standalone atlas element uses its metadata sampler`() {
        val bytes = javaClass.getResourceAsStream("/texture_reading/sand_interlaced.png")!!.use { it.readBytes() }
        val file = minecraft("textures/gui/icons.png")
        val assets = MemoryAssetsManager().apply {
            push(file, bytes)
            push(file.suffix(".mcmeta"), """{"texture":{"blur":true,"clamp":true}}""".toByteArray())
        }
        val element = RawAtlasElement.deserialize(file, assets, mapOf("resolution" to listOf(16, 16))).load(create())
        assertEquals(element.texture.sampler, TextureSampler(linear = true, addressing = TextureSampler.Addressing.CLAMP))
    }

    fun `generated missing sprite ignores nine slice sidecar scaling`() {
        val assets = MemoryAssetsManager().apply {
            push(MissingTexture.TEXTURE.suffix(".mcmeta"), """{"gui":{"scaling":{"type":"nine_slice","width":200,"height":20,"border":3}}}""".toByteArray())
        }
        val manager = create()
        val missing = RawAtlasElement.deserialize(MissingTexture.TEXTURE, assets, mapOf("resolution" to listOf(16, 16))).load(manager)
        assertEquals(missing.scaling, GuiSpriteScaling.Stretch)
        assertMissing(missing.texture)
    }

    fun `replacement missing sprite ignores nine slice sidecar scaling`() {
        val bytes = javaClass.getResourceAsStream("/texture_reading/sand_interlaced.png")!!.use { it.readBytes() }
        val assets = MemoryAssetsManager().apply {
            push(MissingTexture.TEXTURE, bytes)
            push(MissingTexture.TEXTURE.suffix(".mcmeta"), """{"gui":{"scaling":{"type":"nine_slice","width":200,"height":20,"border":3}}}""".toByteArray())
        }
        val manager = create()
        val missing = RawAtlasElement.deserialize(MissingTexture.TEXTURE, assets, mapOf("resolution" to listOf(16, 16))).load(manager)
        assertEquals(missing.scaling, GuiSpriteScaling.Stretch)
    }

    private fun assertMissing(texture: Texture) {
        val buffer = texture.loader.unsafeCast<MemoryLoader>().loader()
        assertEquals(buffer.size, Vec2i(16, 16))
        assertEquals(buffer.getRGBA(0, 0), RGBAColor(0x00, 0x00, 0x00, 0xFF))
        assertEquals(buffer.getRGBA(8, 0), RGBAColor(0xF8, 0x00, 0xF8, 0xFF))
        assertEquals(buffer.getRGBA(0, 8), RGBAColor(0xF8, 0x00, 0xF8, 0xFF))
        assertEquals(buffer.getRGBA(8, 8), RGBAColor(0x00, 0x00, 0x00, 0xFF))
        assertEquals(buffer.getRGBA(15, 0), RGBAColor(0xF8, 0x00, 0xF8, 0xFF))
        assertEquals(buffer.getRGBA(7, 7), RGBAColor(0x00, 0x00, 0x00, 0xFF))
        assertEquals(buffer.getRGBA(15, 15), RGBAColor(0x00, 0x00, 0x00, 0xFF))
    }

    fun `undecodable sprite uses the whole missing image without its scaling or crop`() {
        val file = minecraft("textures/gui/sprites/widget/button.png")
        val assets = MemoryAssetsManager().apply {
            push(file, "not a png".toByteArray())
            push(file.suffix(".mcmeta"), """{"gui":{"scaling":{"type":"nine_slice","width":200,"height":20,"border":3}}}""".toByteArray())
        }
        val manager = create()
        val button = RawAtlasElement.deserialize(file, assets, mapOf("resolution" to listOf(200, 20))).load(manager)
        assertEquals(button.size, Vec2i(200, 20))
        assertEquals(button.scaling, GuiSpriteScaling.Stretch)
        assertMissing(button.texture)
        val region = manager.add(manager.sprite(file, assets), file, Vec2i(5, 0), Vec2i(15, 10), Vec2i(20, 10))
        assertSame(region.texture, button.texture)
        assertEquals(region.uvStart, button.uvStart)
        assertEquals(region.uvEnd, button.uvEnd)
    }

    fun `a truncated image does not prevent the secondary decoder loading other sprites`() {
        val bytes = javaClass.getResourceAsStream("/texture_reading/sand_interlaced.png")!!.use { it.readBytes() }
        val file = minecraft("textures/gui/sprites/widget/button.png")
        val highlighted = minecraft("textures/gui/sprites/widget/button_highlighted.png")
        val assets = MemoryAssetsManager().apply {
            push(file, bytes.copyOf(32))
            push(highlighted, bytes)
            push(MissingTexture.TEXTURE, bytes)
        }
        val manager = create()
        fun add(path: ResourceLocation) = manager.add(manager.sprite(path, assets), path, Vec2i.EMPTY, Vec2i(16, 16), Vec2i(16, 16))
        assertMissing(add(file).texture)
        for (path in listOf(highlighted, MissingTexture.TEXTURE)) {
            val buffer = add(path).texture.loader.unsafeCast<MemoryLoader>().loader()
            assertEquals(buffer.getRGBA(0, 0), RGBAColor(0xE7, 0xE4, 0xBB))
        }
    }

    fun `a missing file is the missing sprite and read failures propagate`() {
        val file = minecraft("textures/gui/sprites/widget/button.png")
        fun add(assets: AssetsManager) = create().let { it.add(it.sprite(file, assets), file, Vec2i.EMPTY, Vec2i(200, 20), Vec2i(200, 20)) }
        assertMissing(add(MemoryAssetsManager()).texture)
        for (failure in listOf(IOException(), InterruptedIOException(), InterruptedException(), AssertionError())) {
            val assets = object : AssetsManager by MemoryAssetsManager() {
                override fun getOrNull(path: ResourceLocation) = object : InputStream() {
                    override fun read(): Int = throw failure
                }

                override fun <T> useLayers(action: (List<AssetsManager>) -> T) = action(listOf(this))
            }
            assertSame(expectThrows(failure.javaClass) { add(assets) }, failure)
        }
    }
}
