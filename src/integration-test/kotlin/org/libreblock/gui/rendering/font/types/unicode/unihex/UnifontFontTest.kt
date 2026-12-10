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

package org.libreblock.gui.rendering.font.types.unicode.unihex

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
import org.libreblock.gui.rendering.font.types.bitmap.BitmapCodeRenderer
import org.libreblock.gui.rendering.font.types.unicode.UnicodeCodeRenderer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["font"])
class UnifontFontTest {

    private fun load(): FontManager {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load(null)

        val session = SessionTestUtil.createSession()
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(session.version.packFormat)))
        assets += IntegratedAssets.DEFAULTS
        assets += MemoryAssetsManager().apply { push("font/glyph_sizes.bin".toResourceLocation(), ByteArray(0)) }
        session::assets.forceSet(assets)

        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))

        return FontManager.create(context, SimpleLatch(0))
    }

    private fun assertUnifont(font: FontManager, char: String) {
        val renderer = font.default[char.codePointAt(0)]
        assertNotNull(renderer, "missing glyph $char")
        assertTrue(renderer is UnicodeCodeRenderer, "$char should resolve to unifont")
        assertTrue((renderer as UnicodeCodeRenderer).width > 0.0f, "width of $char")
    }

    fun `scripts missing from galmuri fall back to unifont`() {
        val font = load()
        for (char in listOf("Ж", "ع", "ह", "ก", "龘")) assertUnifont(font, char)
    }

    fun `upper planes are included`() {
        assertUnifont(load(), "𠀀")
    }

    fun `latin stays in galmuri`() {
        assertTrue(load().default['A'.code] is BitmapCodeRenderer)
    }
}
