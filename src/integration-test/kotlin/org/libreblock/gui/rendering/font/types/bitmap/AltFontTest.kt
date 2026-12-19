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
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File

@Test(groups = ["font"])
class AltFontTest {

    private fun load(): Pair<RenderContext, FontManager> {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load(null)

        val session = SessionTestUtil.createSession()
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(session.version.packFormat)))
        assets += IntegratedAssets.DEFAULTS
        assets += MemoryAssetsManager().apply {
            for (path in PACK_FILES) push(path.toResourceLocation(), File("pack/assets/minecraft/$path").readBytes())
            push("font/glyph_sizes.bin".toResourceLocation(), ByteArray(0))
        }
        session::assets.forceSet(assets)

        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))

        return context to FontManager.create(context, SimpleLatch(0))
    }

    private fun assertGlyph(type: FontType?, char: String) {
        assertNotNull(type, "missing font")
        val renderer = type!![char.codePointAt(0)]
        assertNotNull(renderer, "missing $char")
        assertTrue(renderer is TextureGlyph, "$char")
        assertTrue((renderer as TextureGlyph).width > 0.0f, "width of $char")
    }

    fun `alt maps ascii letters to sga`() {
        val font = load().second["minecraft:alt".toResourceLocation()]
        for (char in listOf("A", "M", "Z", "a", "m", "z")) assertGlyph(font, char)
    }

    fun `illageralt maps ascii letters to runes`() {
        val font = load().second["minecraft:illageralt".toResourceLocation()]
        for (char in listOf("A", "M", "Z", "a", "m", "z")) assertGlyph(font, char)
    }

    fun `alt has the shared space advance`() {
        val renderer = load().second["minecraft:alt".toResourceLocation()]!![' '.code]
        assertTrue(renderer is EmptyCodeRenderer)
        assertEquals((renderer as EmptyCodeRenderer).advance, 3.0f)
    }

    /** The space provider gives the zero-width non-joiner no advance, so it never falls through to unifont */
    fun `zero-width non-joiner is an empty glyph without advance`() {
        val fonts = load().second
        for (font in listOf("minecraft:default", "minecraft:alt", "minecraft:illageralt")) {
            val renderer = fonts[font.toResourceLocation()]!![0x200C]
            assertTrue(renderer is EmptyCodeRenderer, font)
            assertEquals((renderer as EmptyCodeRenderer).advance, 0.0f, font)
        }
    }

    fun `include default maps the new latin and european sheets`() {
        val font = load().second["minecraft:include/default".toResourceLocation()]
        for (char in listOf("A", "\u019B", "\u0416")) assertGlyph(font, char)
    }

    fun `uniform only exposes unifont`() {
        val renderer = load().second["minecraft:uniform".toResourceLocation()]!!['\u0416'.code]
        assertTrue(renderer is TextureGlyph && renderer.oversample == 2.0f, "uniform should resolve to unifont")
    }

    fun `uniform takes the space from the space font`() {
        val renderer = load().second["minecraft:uniform".toResourceLocation()]!![' '.code]
        assertTrue(renderer is EmptyCodeRenderer)
        assertEquals((renderer as EmptyCodeRenderer).advance, 3.0f)
    }

    companion object {
        private val PACK_FILES = listOf(
            "font/alt.json",
            "font/illageralt.json",
            "font/include/default.json",
            "font/uniform.json",
            "textures/font/accented.png",
            "textures/font/ascii_sga.png",
            "textures/font/asciillager.png",
            "textures/font/nonlatin_european.png",
        )
    }
}
