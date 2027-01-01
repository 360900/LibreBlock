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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.shadow.ShadowRegister
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.loader.SpriteTextureLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray.Companion.MAX_RESOLUTION
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["textures"])
class TextureArrayReloadTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()
    private val tall = MAX_RESOLUTION + 16
    private val icon = minecraft("textures/block/icon.png")
    private val iconId = minecraft("block/icon")
    private val sheet = minecraft("textures/block/sheet.png")
    private val sheetId = minecraft("block/sheet")

    private fun context(upper: MutableMap<ResourceLocation, ByteArray>) = EntityRendererTestUtil.createContext().apply { prepare(mapOf(), upper) }

    private val RenderContext.static get() = textures.static as DummyStaticTextureArray

    private fun RenderContext.resolution(texture: Texture) = static.slot(texture)?.array?.resolution

    private fun animated(cell: Int) = png(16, cell * 2, red, blue)

    private fun MutableMap<ResourceLocation, ByteArray>.sheet(cell: Int) {
        this[sheet] = animated(cell)
        this[minecraft("textures/block/sheet.png.mcmeta")] = """{"animation":{"width":16,"height":$cell}}""".toByteArray()
    }

    private fun Texture.dropped() {
        assertFalse(uploaded)
        assertNotEquals(state, TextureStates.LOADED)
        assertNull(animation)
    }

    /** rendering/textures rule 2: a texture that outgrows its array on a reload moves to an array it fits. */
    fun `an uploaded texture outgrowing its array moves on reload`() {
        val upper = mutableMapOf(icon to png(16, 16, red))
        val context = context(upper)
        val texture = context.textures.static.create(icon)
        context.upload()
        assertEquals(context.resolution(texture), 16)

        upper[icon] = png(32, 32, blue)
        context.reloadTextures()
        assertTrue(texture.uploaded)
        assertEquals(context.resolution(texture), 32)
        assertEquals(texture.argb(0, 0), blue)
    }

    /** rendering/textures rule 2: a texture too large for any array is dropped on a reload and placed again once it fits. */
    fun `an uploaded texture becoming oversized is dropped until it fits`() {
        val upper = mutableMapOf(icon to png(16, 16, red))
        val context = context(upper)
        val texture = context.textures.static.create(icon)
        context.upload()

        upper[icon] = png(16, tall, red)
        context.reloadTextures()
        texture.dropped()
        assertNull(context.resolution(texture))

        upper[icon] = png(8, 8, blue)
        context.reloadTextures()
        assertTrue(texture.uploaded)
        assertEquals(context.resolution(texture), 16)
        assertEquals(texture.argb(0, 0), blue)
    }

    /** rendering/textures rules 18 and 34: a loaded animated texture waiting for upload that a reload makes oversized leaves the animator. */
    fun `a waiting animated texture becoming oversized leaves the animator`() {
        val upper = mutableMapOf<ResourceLocation, ByteArray>().apply { sheet(16) }
        val context = context(upper)
        val static = context.textures.static
        context.upload()
        val texture = static.model(sheetId)
        static.load(null)
        assertNotNull(texture.animation)
        assertEquals(static.animator.size, 1)

        upper.sheet(tall)
        context.reloadTextures()
        texture.dropped()
        assertEquals(static.animator.size, 0)

        upper.sheet(16)
        context.reloadTextures()
        assertTrue(texture.uploaded)
        assertNotNull(texture.animation)
        assertEquals(static.animator.size, 1)
    }

    /** rendering/textures rules 18 and 34: an animated texture rejected as oversized keeps no animation, also across reloads, until it fits. */
    fun `a rejected animated texture keeps no animation until it fits`() {
        val upper = mutableMapOf<ResourceLocation, ByteArray>().apply { sheet(tall) }
        val context = context(upper)
        val static = context.textures.static
        context.upload()
        val texture = static.model(sheetId)
        context.upload()
        texture.dropped()
        assertEquals(static.animator.size, 0)

        context.reloadTextures()
        texture.dropped()
        assertEquals(static.animator.size, 0)

        upper.sheet(16)
        context.reloadTextures()
        assertTrue(texture.uploaded)
        assertEquals(texture.size, Vec2i(16, 16))
        assertEquals(static.animator.size, 1)
    }

    /** Only the device and the memory of a square layer limit the size of a texture. */
    fun `a texture larger than 4096 is placed and refitted when the device takes it`() {
        val file = minecraft("textures/misc/large.png")
        val assets = mutableMapOf(file to png(16, 4096, red), icon to png(16, 4096, blue))
        val context = context(assets)
        context.static.limit = null
        val texture = context.textures.static.create(file)
        val sprite = context.textures.static.model(iconId)
        context.upload()
        for (large in listOf(texture, sprite)) {
            assertTrue(large.uploaded)
            assertEquals(context.resolution(large), 4096)
        }
        assets[file] = png(16, 4112, red)
        context.reloadTextures()
        assertTrue(texture.uploaded)
        assertEquals(context.resolution(texture), 8192)
        val array = context.static.slot(texture)!!.array
        assertEquals(array.size, Vec2i(16, 4112))
        assertEquals(context.static.images(texture, array).first().size, array.size)
        assertEquals(texture.transformUV(1.0f, 1.0f).v, 1.0f)
        assets[file] = png(16, 8192, blue)
        context.reloadTextures()
        assertEquals(context.static.slot(texture)!!.array.size, Vec2i(16, 8192))
        assertEquals(texture.argb(15, 8191), blue)
    }

    /** The padding repeats the edge texels of a sprite that does not fill its layer, on every level. */
    fun `a sprite smaller than its layer is padded with its edge texels`() {
        val context = context(mutableMapOf(icon to png(24, 24, red, blue)))
        val sprite = context.textures.static.model(iconId)
        context.reloadTextures()
        context.upload()
        val array = context.static.slot(sprite)!!.array
        assertEquals(array.resolution, 32)
        val images = context.static.images(sprite, array)
        assertEquals(images.map { it.size }, listOf(Vec2i(32), Vec2i(16), Vec2i(8), Vec2i(4)))
        for ((level, image) in images.withIndex()) {
            val edge = 24 shr level
            assertEquals(image.getRGBA(edge, 0), image.getRGBA(edge - 1, 0))
            assertEquals(image.getRGBA(edge, edge), image.getRGBA(edge - 1, edge - 1))
            assertEquals(image.getA(edge, edge), 0xFF)
        }
    }

    /** The world border keeps its own mipmap levels, other textures those of the option. */
    fun `the world border keeps its levels with mipmaps off`() {
        val context = context(mutableMapOf(Texture.WORLD_BORDER to png(32, 32, red), icon to png(32, 32, blue)))
        context.profile.textures.mipmaps = 0
        try {
            val border = context.textures.static.create(Texture.WORLD_BORDER)
            val sprite = context.textures.static.model(iconId)
            context.upload()
            repeat(2) {
                val (borderSlot, spriteSlot) = listOf(border, sprite).map { context.static.slot(it)!! }
                assertEquals(context.static.images(border, borderSlot.array).size, 5)
                assertEquals(context.static.images(sprite, spriteSlot.array).size, 1)
                assertNotEquals(borderSlot.array.unit, spriteSlot.array.unit)
                context.reloadTextures()
            }
        } finally {
            context.profile.textures.mipmaps = 4
        }
    }

    /** rendering/textures rules 21 and 52: standalone and non-mipmapped textures have one level, atlas sprites the requested ones. */
    fun `standalone textures have one mip level`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val plain = minecraft("textures/entity/plain.png")
        val other = minecraft("textures/entity/other.png")
        context.prepare(mapOf(ShadowRegister.TEXTURE to png(8, 16, red, blue), plain to png(8, 8, red), other to png(8, 8, blue), icon to png(16, 16, red)), mutableMapOf())
        val static = context.textures.static
        val base = static.uploaded().toSet()
        entities.features.shadow.init()
        val unmipped = static.create(plain, mipmaps = false)
        val file = static.create(other)
        val sprite = static.model(iconId)
        val guiSprite = static.sprite(TextureAtlasType.GUI, minecraft("widget/button"))
        context.upload()
        val shadow = (static.uploaded() - base).single { it !== unmipped && it !== file && it !== sprite && it !== guiSprite }

        context.reloadTextures()
        assertTrue(static.mipmaps > 0)
        for (texture in listOf(shadow, unmipped, file, guiSprite)) assertEquals(texture.data.collect().size, 1, texture.toString())
        assertEquals(sprite.data.collect().size, static.mipmaps + 1)
    }

    /** Layers are square: a pack of long thin sprites does not fill the video memory with sprites that nothing has drawn. */
    fun `a pack with many large GUI sprites loads only a part of them early`() {
        val names = List(40) { "bar$it" }
        val upper = names.associateTo(mutableMapOf()) { minecraft("textures/gui/sprites/$it.png") to png(16, 4, red) }
        val context = context(upper)
        fun sprites() = context.static.uploaded().filter { (it.loader as? SpriteTextureLoader)?.id?.path in names }
        context.static.registerEarly(context.textures.atlases!!)
        context.static.uploadLate()
        assertEquals(sprites().size, names.size)
        val drawn = names.takeLast(30).map { context.static.sprite(TextureAtlasType.GUI, minecraft(it)) }

        for (name in names) upper[minecraft("textures/gui/sprites/$name.png")] = png(1024, 4, blue)
        context.reloadTextures()
        assertTrue(drawn.all { it.uploaded })
        assertTrue(sprites().size < names.size)
        context.static.registerEarly(context.textures.atlases!!)
        context.static.uploadLate()
        assertTrue(sprites().size < names.size)
        assertTrue(context.static.sprite(TextureAtlasType.GUI, minecraft(names.first())).let { context.static.uploadLate(); it.uploaded })
    }

    fun `a late sprite is uploaded without waiting for a worker`() {
        val context = context(mutableMapOf(icon to png(16, 16, red)))
        val sprite = context.static.sprite(TextureAtlasType.BLOCKS, iconId)
        context.static.uploadLate()
        assertTrue(sprite.uploaded)
        assertEquals(sprite.argb(0, 0), red)
    }
}
