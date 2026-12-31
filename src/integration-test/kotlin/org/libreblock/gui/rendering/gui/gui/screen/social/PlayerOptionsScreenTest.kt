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

package org.libreblock.gui.rendering.gui.gui.screen.social

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialList
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.*
import javax.imageio.ImageIO

/** The player options screen chrome. */
@Test(groups = ["gui"])
class PlayerOptionsScreenTest {

    private fun png(color: Int) = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(32, 2, BufferedImage.TYPE_INT_ARGB).apply { setRGB(0, 0, color) }, "png", it) }.toByteArray()

    fun `the player options portrait reads the list entry under its lock`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session, Vec2f(427, 240))
        val textures = gui.context.textures
        textures::skins.forceSet(SkinManager(textures).apply { this::default.forceSet(DefaultSkinProvider(textures.dynamic)) })
        val list = session.tabList
        val calls = ArrayList<Boolean>()
        val uuid = UUID(1, 2)
        list::uuid.forceSet(object : HashMap<UUID, PlayerAdditional>() {
            override fun get(key: UUID): PlayerAdditional? =
                super.get(key).also { calls += Thread.holdsLock(list) }
        })
        list.uuid[uuid] = PlayerAdditional("Player1")
        val screen = PlayerOptionsScreen(gui, SocialList.Entry(uuid, "Player1")) {}
        calls.clear()
        val entity = screen.portrait.javaClass.getDeclaredMethod("entity").apply { isAccessible = true }
        entity.invoke(screen.portrait)
        assertTrue(calls.isNotEmpty())
        assertTrue(calls.all { it }, calls.toString())
    }

    fun `header and footer separators are drawn 2 high above the content and at the footer top, tiled 32 by 2`() {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session, Vec2f(427, 240))
        val assets = MemoryAssetsManager()
        assets.push(minecraft("${LanguageSettingsMenu.HEADER_IN_WORLD}.png"), png(0xFF102030.toInt()))
        assets.push(minecraft("${LanguageSettingsMenu.FOOTER_IN_WORLD}.png"), png(0xFF405060.toInt()))
        session.assets += assets
        ScreenSprites.register(gui.atlas)
        gui.atlas.load()
        val textures = gui.context.textures
        textures::skins.forceSet(SkinManager(textures).apply { this::default.forceSet(DefaultSkinProvider(textures.dynamic)) })
        val screen = PlayerOptionsScreen(gui, SocialList.Entry(UUID(1, 2), "Player1")) {}
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        val drawn = ScreenSpriteTestUtil.drawn(gui, recording, LanguageSettingsMenu.HEADER_IN_WORLD, LanguageSettingsMenu.FOOTER_IN_WORLD)
        for ((name, top) in listOf(LanguageSettingsMenu.HEADER_IN_WORLD to 19.0f, LanguageSettingsMenu.FOOTER_IN_WORLD to 207.0f)) {
            val quads = drawn.filter { it.first == name }.map { it.second }
            assertEquals(Pair(quads.minOfOrNull { it.start.y }, quads.maxOfOrNull { it.end.y }), Pair(top, top + 2), name)
            assertEquals(Pair(quads.minOf { it.start.x }, quads.maxOf { it.end.x }), Pair(0.0f, 427.0f), name)
            val sprite = ScreenSprites[gui, name]!!
            val rows = sprite.uvEnd.y - sprite.uvStart.y
            for (quad in quads) {
                assertEquals((quad.uvStart.y - sprite.uvStart.y) / rows, 0.0f, 1.0e-4f, "$name samples its top row")
                assertEquals((quad.uvEnd.y - sprite.uvStart.y) / rows, 1.0f, 1.0e-4f, "$name samples its bottom row")
            }
            val full = quads.filter { it.end.x - it.start.x == 32.0f }
            assertEquals(full.size, 427 / 32, name)
            for (quad in full) assertEquals((quad.uvEnd.x - quad.uvStart.x) / (sprite.uvEnd.x - sprite.uvStart.x), 1.0f, 1.0e-4f, "$name whole tile width")
        }
    }
}
