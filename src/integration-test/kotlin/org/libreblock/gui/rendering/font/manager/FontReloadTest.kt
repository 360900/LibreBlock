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

package org.libreblock.gui.rendering.font.manager

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.font.loader.FontLoader
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** Fonts are rebuilt from the pack stack after it changes (rendering/text statements 1, 2 and 11; data/translations-fonts statements 20, 21 and 28). */
@Test(groups = ["font"])
class FontReloadTest {

    /** A bitmap sheet of 8 by 8 cells, cell i opaque in its first widths[i] columns */
    private fun png(vararg widths: Int): ByteArray {
        val image = BufferedImage(8 * widths.size, 8, BufferedImage.TYPE_INT_ARGB)
        for ((cell, width) in widths.withIndex()) for (x in 0 until width) for (y in 0 until 8) image.setRGB(cell * 8 + x, y, -1)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun bitmap(file: String, chars: String) = """{"providers":[{"type":"bitmap","file":"minecraft:font/$file.png","ascent":7,"chars":["$chars"]}]}"""

    private fun context(stack: PackStackAssetsManager): RenderContext {
        val session = SessionTestUtil.createSession()
        session::assets.forceSet(SessionAssetsManager(AssetsManagerProperties(PackProperties(session.version.packFormat))).apply { this += stack })
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        return context
    }

    private fun create(): Triple<RenderContext, PackStackAssetsManager, Pack> {
        val vanilla = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), bitmap("sheet", "ab"))
            push("textures/font/sheet.png".toResourceLocation(), png(4, 2))
        }
        val user = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), bitmap("override", "a"))
            push("textures/font/override.png".toResourceLocation(), png(7))
        }
        val vanillaPack = PackSources.vanilla { AssetsManagerPackResources(vanilla) }
        val userPack = Pack("user", "user", PackSource.FOLDER, false, PackPosition.TOP, false, null, PackSources.VANILLA_METADATA) { AssetsManagerPackResources(user, "user") }
        val stack = PackStackAssetsManager(vanilla, listOf(vanillaPack)).apply { load(null) }
        val context = context(stack)
        context.font = FontManager.create(context, SimpleLatch(0))
        return Triple(context, stack, userPack)
    }

    private fun reload(context: RenderContext) = context.font.use(context, context.font.build(context, context.environment.assets))

    fun `a pack overriding one glyph is drawn after the reload`() {
        val (context, stack, user) = create()
        val before = context.font.default['a'.code] as TextureGlyph
        assertEquals(before.advance, 5.0f)

        stack.reload(listOf(stack.packs.first(), user))
        reload(context)

        val after = context.font.default['a'.code] as TextureGlyph
        assertEquals(after.advance, 8.0f)
        assertNotSame(after.texture, before.texture)
        assertNotNull(after.texture.renderData, "the rebuilt glyph page was not uploaded")
        assertEquals(context.font.default['b'.code]!!.advance, 3.0f)

        stack.reload(listOf(stack.packs.first()))
        reload(context)
        assertEquals(context.font.default['a'.code]!!.advance, 5.0f)
    }

    fun `a missing or failed default font fails the build`() {
        val failed = MemoryAssetsManager().apply {
            push("font/default.json".toResourceLocation(), bitmap("missing", "a"))
        }
        val failedStack = PackStackAssetsManager(failed, listOf(PackSources.vanilla { throw IllegalStateException("base") })).apply { load(null) }
        val missingStack = PackStackAssetsManager(MemoryAssetsManager(), listOf(PackSources.vanilla { throw IllegalStateException("base") })).apply { load(null) }
        for (stack in listOf(failedStack, missingStack)) {
            val context = context(stack)
            assertThrows(IllegalStateException::class.java) { FontManager().build(context, context.environment.assets) }
        }

        val malformed = MemoryAssetsManager().apply { push("font/default.json".toResourceLocation(), "{") }
        val malformedStack = PackStackAssetsManager(malformed, listOf(PackSources.vanilla { throw IllegalStateException("base") })).apply { load(null) }
        val context = context(malformedStack)
        val build = FontManager().build(context, context.environment.assets)
        assertTrue(FontLoader.DEFAULT in build.fonts)
    }

    fun `every reload starts a new font revision`() {
        val (context, _, _) = create()
        val revision = context.fontRevision
        reload(context)
        assertEquals(context.fontRevision, revision + 1)
        reload(context)
        assertEquals(context.fontRevision, revision + 2)
    }

    fun `fonts built off the render thread upload without reading the assets again`() {
        val (context, stack, user) = create()
        stack.reload(listOf(stack.packs.first(), user))
        var build: FontBuild? = null
        Thread { build = context.font.build(context, context.environment.assets) }.apply { start(); join() }
        assertTrue(build!!.pages.all { it.state == TextureStates.LOADED }, "the glyph pages were not decoded by the build")
        val revision = context.fontRevision

        stack.reload(listOf(stack.packs.first()))
        context.font.use(context, build!!)

        val glyph = context.font.default['a'.code] as TextureGlyph
        assertEquals(glyph.advance, 8.0f)
        assertNotNull(glyph.texture.renderData, "the built glyph page was not uploaded")
        assertEquals(context.fontRevision, revision + 1)
    }
}
