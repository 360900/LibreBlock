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

package org.libreblock.gui.rendering.font.types.bitmap

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

@Test(groups = ["font"])
class Galmuri7FontTest {

    private fun load(pack: MemoryAssetsManager? = null): FontManager {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load(null)

        val session = SessionTestUtil.createSession()
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(session.version.packFormat)))
        pack?.let { assets += it }
        assets += IntegratedAssets.DEFAULTS
        assets += MemoryAssetsManager().apply { push("font/glyph_sizes.bin".toResourceLocation(), ByteArray(0)) }
        session::assets.forceSet(assets)

        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))

        return FontManager.create(context, SimpleLatch(0))
    }

    private fun assertGlyph(font: FontManager, char: String, width: Int, height: Int = 8, ascent: Int = 7) {
        val renderer = font.default[char.codePointAt(0)]
        assertNotNull(renderer)
        assertTrue(renderer is TextureGlyph)
        renderer as TextureGlyph
        assertEquals(renderer.width, width.toFloat(), "width of $char")
        assertEquals(renderer.height, height.toFloat(), "height of $char")
        assertEquals(renderer.ascent, ascent.toFloat(), "ascent of $char")
    }

    fun `load generated default font`() {
        val font = load()
        assertNotNull(font.default)
        assertTrue(font.default['A'.code] is TextureGlyph)
    }

    fun `ascii glyph widths`() {
        val font = load()
        assertGlyph(font, "A", 4)
        assertGlyph(font, "i", 1)
        assertGlyph(font, "W", 5)
        assertGlyph(font, "g", 4)
    }

    fun `unicode glyph widths`() {
        val font = load()
        assertGlyph(font, "é", 4, height = 15, ascent = 12)
        assertGlyph(font, "ç", 4, height = 15, ascent = 12)
        assertGlyph(font, "ğ", 4, height = 15, ascent = 12)
        assertGlyph(font, "ñ", 4, height = 15, ascent = 12)
        assertGlyph(font, "가", 7)
    }

    fun `latin-1 and latin extended-a are mapped`() {
        val font = load()
        for (code in 0xA0..0x17F) {
            assertNotNull(font.default[code], "missing glyph U+%04X".format(code))
        }
    }

    fun `space width`() {
        val renderer = load().default[' '.code]
        assertTrue(renderer is EmptyCodeRenderer)
        assertEquals((renderer as EmptyCodeRenderer).advance, 3.0f)
    }

    private fun sheet(): ByteArray {
        val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until 5) image.setRGB(x, 0, -1)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private class UserPack : MemoryAssetsManager() {
        override val builtin get() = false
    }

    private fun letters(font: String, file: String) = load(UserPack().apply {
        push("font/$font.json".toResourceLocation(), """{"providers":[{"type":"bitmap","file":"minecraft:font/$file.png","ascent":7,"chars":["A"]}]}""")
        push("textures/font/$file.png".toResourceLocation(), sheet())
    })

    fun `the letters of a pack's ascii sheet get the game's space`() {
        for (id in listOf("default", "include/default")) {
            val font = letters(id, "ascii").default
            assertEquals(font['A'.code]!!.advance, 6.0f, id)
            assertEquals(font[' '.code]!!.advance, 4.0f, id)
            assertEquals(font[0xA0]!!.advance, 4.0f, id)
            assertEquals(font[0x200C]!!.advance, 0.0f, id)
        }
    }

    fun `a pack's other sheets and fonts keep our space`() {
        assertEquals(letters("include/default", "extra").default[' '.code]!!.advance, 3.0f)
        assertEquals(letters("other", "ascii").default[' '.code]!!.advance, 3.0f)
    }

    fun `shadow width`() {
        val renderer = load().default['A'.code] as TextureGlyph
        assertEquals(renderer.advance, 5.0f)
    }

    fun `pack overrides of the included fonts reach default text`() {
        val font = load(MemoryAssetsManager().apply {
            push("font/include/space.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{" ":7}}]}""")
            push("font/include/default.json".toResourceLocation(), """{"providers":[{"type":"space","advances":{"A":9}}]}""")
        })
        assertEquals((font.default[' '.code] as EmptyCodeRenderer).advance, 7.0f)
        assertEquals((font.default['A'.code] as EmptyCodeRenderer).advance, 9.0f)
    }
}
