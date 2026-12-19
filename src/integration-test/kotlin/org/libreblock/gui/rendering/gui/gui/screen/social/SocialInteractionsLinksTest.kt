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
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.social.SocialList.Tabs
import org.libreblock.data.social.SocialManager
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen.TabButton
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.net.URL
import java.util.UUID

@Test(groups = ["gui"])
class SocialInteractionsLinksTest {

    private class Recorder : SystemAPI {
        val urls = mutableListOf<URL>()
        override fun openURL(url: URL) { urls += url }
        override fun openFile(file: File) = Unit
        override fun getClipboard(): String? = null
        override fun setClipboard(data: String) = Unit
    }

    private class Fixture(val screen: SocialInteractionsScreen, val renderer: GUIRenderer, val session: PlaySession, val recorder: Recorder)

    private fun hasClick(component: ChatComponent): Boolean = when (component) {
        is TextComponent -> component.clickEvent != null
        is BaseComponent -> component.parts.any(::hasClick)
        else -> false
    }

    private fun setup(blocked: UUID? = null): Fixture {
        IntegratedLanguage.load("en_us")
        val session = createSession()
        session.onlineMode = blocked != null
        if (blocked != null) {
            session.tabList.uuid[blocked] = PlayerAdditional("Alice")
            session.social.manager.accountBlocked = { it == blocked }
        }
        val renderer = GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f))
        renderer::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
        GUIRenderer::class.java.getDeclaredField("gui").apply { isAccessible = true }.set(renderer, GUIManager(renderer))
        val textures = renderer.context.textures
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic, MemoryAssetsManager()).apply { initialize() })
        textures::skins.forceSet(skins)
        val screen = SocialInteractionsScreen(renderer)
        screen.widgets.filterIsInstance<TabButton>().single { it.tab == Tabs.BLOCKED }.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)
        return Fixture(screen, renderer, session, Recorder())
    }

    private fun <T> withScreen(blocked: UUID? = null, action: (Fixture) -> T): T {
        val previousApi = SystemUtil.api
        val manager = SocialManager.CLIENT
        val previousBlocked = manager.accountBlocked
        val fixture = setup(blocked)
        val chat = fixture.session.profiles.gui.chat
        val prompt = chat.promptLinks
        val webLinks = chat.webLinks
        try {
            SystemUtil.api = fixture.recorder
            return action(fixture)
        } finally {
            chat.webLinks = webLinks
            chat.promptLinks = prompt
            manager.accountBlocked = previousBlocked
            SystemUtil.api = previousApi
        }
    }

    private fun Fixture.component(name: String): ChatComponent? {
        val field = SocialInteractionsScreen::class.java.getDeclaredField(name).apply { isAccessible = true }
        return field.get(screen) as ChatComponent?
    }

    private fun Fixture.allTexts() = screen.widgets.filterIsInstance<TextElement>()

    fun `blocked empty notice shows no blocking help link`() = withScreen {
        val expected = ScreenText.tr(it.renderer.context, "gui.socialInteractions.empty_blocked").plain
        val notice = it.component("notice")
        assertEquals(notice?.plain, expected)
        assertFalse(hasClick(notice!!))
        assertNull(it.component("footer"))
        val link = ScreenText.tr(it.renderer.context, "gui.player_interactions.empty_blocked.link").plain
        assertTrue(it.allTexts().none { text -> text.chatComponent.plain == link })
        assertTrue(it.allTexts().none { text -> hasClick(text.chatComponent) })
        assertTrue(it.recorder.urls.isEmpty())
    }

    fun `blocked footer shows no blocking help link`() = withScreen(blocked = UUID.randomUUID()) {
        val expected = ScreenText.tr(it.renderer.context, "gui.socialInteractions.blocking_hint").plain
        val footer = it.component("footer")
        assertEquals(footer?.plain, expected)
        assertFalse(hasClick(footer!!))
        assertNull(it.component("notice"))
        val link = ScreenText.tr(it.renderer.context, "gui.player_interactions.empty_blocked.link").plain
        assertTrue(it.allTexts().none { text -> text.chatComponent.plain == link })
        assertTrue(it.allTexts().none { text -> hasClick(text.chatComponent) })
        assertTrue(it.recorder.urls.isEmpty())
    }
}
