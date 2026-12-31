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
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.additional.AdditionalDataUpdate
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.social.SocialList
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
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.modding.event.events.TabListEntryChangeEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.util.system.SystemAPI
import org.libreblock.util.system.SystemUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.util.UUID

@Test(groups = ["gui"])
class SocialInteractionsLinksTest {

    private class Recorder : SystemAPI {
        val urls = mutableListOf<String>()
        override fun openURL(url: String) { urls += url }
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
        if (blocked != null) {
            session.tabList.uuid[blocked] = PlayerAdditional("Alice")
            session.social.manager.accountBlocked = setOf(blocked)
        }
        val renderer = GuiRenderTestUtil.create(session, Vec2f(427.0f, 240.0f))
        renderer::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
        GUIRenderer::class.java.getDeclaredField("gui").apply { isAccessible = true }.set(renderer, GUIManager(renderer))
        val textures = renderer.context.textures
        renderer.context::queue.forceSet(Queue())
        val skins = SkinManager(textures)
        skins::default.forceSet(DefaultSkinProvider(textures.dynamic).apply { initialize() })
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

    private fun Fixture.join(uuid: UUID, name: String) = update(uuid, AdditionalDataUpdate(name = name))

    private fun Fixture.update(uuid: UUID, update: AdditionalDataUpdate?) {
        SocialInteractionsScreen::class.java.getDeclaredMethod("update", TabListEntryChangeEvent::class.java).apply { isAccessible = true }
            .invoke(screen, TabListEntryChangeEvent(session, mapOf(uuid to update)))
    }

    private fun Fixture.search(text: String) {
        val box = SocialInteractionsScreen::class.java.getDeclaredField("search").apply { isAccessible = true }.get(screen)
        box.javaClass.getMethod("setValue", String::class.java).invoke(box, text)
        SocialInteractionsScreen::class.java.getDeclaredMethod("onSearch").apply { isAccessible = true }.invoke(screen)
    }

    @Suppress("UNCHECKED_CAST")
    private fun Fixture.rows() = (SocialInteractionsScreen::class.java.getDeclaredField("shown").apply { isAccessible = true }.get(screen) as List<SocialList.Entry>).map { it.name }

    private fun Fixture.tab(tab: Tabs) = screen.widgets.filterIsInstance<TabButton>().single { it.tab == tab }.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS, 1)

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

    fun `live joins filtered out by the search replace the empty notice with no results`() = withScreen {
        it.tab(Tabs.ALL)
        it.search("zz")
        assertEquals(it.component("notice")?.plain, ScreenText.tr(it.renderer.context, "gui.player_interactions.empty").plain)
        it.join(UUID(0, 11), "Player1")
        assertEquals(it.rows(), emptyList<String>())
        assertEquals(it.component("notice")?.plain, ScreenText.tr(it.renderer.context, "gui.player_interactions.search.no_results").plain)
        it.join(UUID(0, 12), "zzPlayer")
        it.join(UUID(0, 13), "Azz")
        assertEquals(it.rows(), listOf("zzPlayer", "Azz"), "matching joins append in arrival order")
        assertNull(it.component("notice"))
    }

    fun `joins and leaves update the all count on the other tabs`() = withScreen {
        val all = it.screen.widgets.filterIsInstance<TabButton>().single { button -> button.tab == Tabs.ALL }
        val uuid = UUID(0, 31)
        all.cacheUpToDate = true
        it.session.tabList.uuid[uuid] = PlayerAdditional("Player3")
        it.join(uuid, "Player3")
        assertEquals(it.rows(), emptyList<String>())
        assertFalse(all.cacheUpToDate)
        all.cacheUpToDate = true
        it.session.tabList.uuid -= uuid
        it.update(uuid, null)
        assertFalse(all.cacheUpToDate)
    }

    fun `latency and game mode updates keep the all count`() = withScreen {
        val all = it.screen.widgets.filterIsInstance<TabButton>().single { button -> button.tab == Tabs.ALL }
        val uuid = UUID(0, 32)
        it.session.tabList.uuid[uuid] = PlayerAdditional("Player4")
        for (tab in listOf(Tabs.ALL, Tabs.BLOCKED)) {
            it.tab(tab)
            all.cacheUpToDate = true
            it.update(uuid, AdditionalDataUpdate(ping = 50))
            it.update(uuid, AdditionalDataUpdate(gamemode = Gamemodes.CREATIVE))
            assertTrue(all.cacheUpToDate, "$tab")
        }
    }

    fun `a muted player joining the blocked tab is listed above the blocking footer`() = withScreen {
        val uuid = UUID(0, 21)
        val muted = it.session.social.manager.muted
        muted += uuid
        try {
            it.join(uuid, "Player2")
            assertEquals(it.rows(), listOf("Player2"))
            assertNull(it.component("notice"))
            assertEquals(it.component("footer")?.plain, ScreenText.tr(it.renderer.context, "gui.socialInteractions.blocking_hint").plain)
        } finally {
            muted -= uuid
        }
    }

    fun `the scroll bar shows its cursor and drags the list`() = withScreen {
        it.tab(Tabs.ALL)
        for (id in 1..20) it.join(UUID(0, 100L + id), "Player$id")
        val list = SocialInteractionsScreen.rects(427, 240).list
        val x = list.x + list.width + 3.0f
        fun shape(x: Float, y: Float): CursorShapes {
            it.screen.onMouseMove(Vec2f(x, y), Vec2f(x, y))
            it.renderer.updateCursor()
            return it.renderer.context.window.cursorShape
        }
        fun top() = it.screen.position(it.screen.widgets.filterIsInstance<SocialEntryElement>().first())!!.y
        val top = top()
        assertEquals(shape(x, list.y + 5.0f), CursorShapes.HAND)
        it.screen.onMouseAction(Vec2f(x, list.y + 5.0f), MouseButtons.LEFT, MouseActions.PRESS, 1)
        assertEquals(shape(x, list.y + 25.0f), CursorShapes.VERTICAL_RESIZE)
        assertTrue(top() < top)
        val outside = list.y + list.height + 5.0f
        assertEquals(shape(x, outside), CursorShapes.ARROW)
        val bottom = top()
        assertEquals(bottom, top - (SocialInteractionsScreen.ENTRY_SPACER + 20 * SocialEntryElement.HEIGHT.toInt() - list.height))
        it.screen.onMouseAction(Vec2f(x, outside), MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertEquals(shape(x, list.y + 5.0f), CursorShapes.HAND)
        assertEquals(top(), bottom)
    }

    fun `the face reads the list entry under its lock`() = withScreen {
        val uuid = UUID(0, 41)
        val list = it.session.tabList
        val calls = ArrayList<Boolean>()
        list::uuid.forceSet(object : HashMap<UUID, PlayerAdditional>() {
            override fun get(key: UUID): PlayerAdditional? = super.get(key).also { calls += Thread.holdsLock(list) }
        })
        list.uuid[uuid] = PlayerAdditional("Player5")
        calls.clear()
        SocialEntryElement.face(it.renderer, SocialList.Entry(uuid, "Player5"))
        assertTrue(calls.isNotEmpty())
        assertTrue(calls.all { it }, calls.toString())
    }

    fun `opening the screen asks for no refresh of the block list`() = withScreen {
        val manager = it.session.social.manager
        val latest = SocialManager::class.java.getDeclaredField("latest").apply { isAccessible = true }
        val before = latest.get(manager)
        manager.fetch = { emptySet() }
        repeat(2) { _ -> SocialInteractionsScreen(it.renderer) }
        assertSame(latest.get(manager), before)
    }
}
