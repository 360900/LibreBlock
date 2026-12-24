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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.manager.Language
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.gui.rendering.RenderLoader.followLanguage
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.VideoSettingsMenu
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Screen texts and toasts made while a world is loaded show the language that is active when they are drawn */
@Test(groups = ["gui"])
class ScreenTextLanguageTest {

    private fun language(name: String, vararg entries: Pair<String, String>) = LanguageFile(name, Namespaces.MINECRAFT, mutableMapOf(*entries))

    private fun renderer(session: PlaySession): GUIRenderer {
        val renderer = GuiRenderTestUtil.create()
        val context = renderer.context
        context.session = session
        context.font.language = { session.languageOrNull }
        context::events.forceSet(EventMaster())
        session.events.addParent(context.events)
        context.followLanguage()
        return renderer
    }

    fun `screen texts follow the session language`() {
        val session = createSession()
        session.language = language("first", "menu.test" to "First %s")
        val context = renderer(session).context
        val text = ScreenText.tr(context, "menu.test", "a")
        val known = ScreenText.trOrNull(context, "menu.test", "b")!!
        assertEquals(text.message, "First a")
        assertEquals(known.message, "First b")

        session.language = language("second", "menu.test" to "Second %s")
        assertEquals(text.message, "Second a")
        assertEquals(known.message, "Second b")
        assertNull(ScreenText.trOrNull(context, "menu.unknown_test_key"))
    }

    /** The connect screen is drawn with the session's assets, and the title after it with the client's: neither may read a language file again */
    fun `the menus take the language of a session and get their own back`() {
        val session = createSession()
        val language = Language(arrayOf(language("session", "menu.test" to "Session")))
        session.language = language
        val code = session.profiles.eros.general.language
        val assets = PriorityAssetsManager()
        val menus = language("menus", "menu.test" to "Menus")
        try {
            ScreenText.applyClient(ScreenText.ClientLoad(assets, code, menus, null))
            assertSame(ScreenText.client(assets, code), menus)
            ScreenText.attach(session, code)
            assertSame(ScreenText.client(session.assets, code), language)
            assertSame(ScreenText.client(assets, code), menus)
            assertSame(ScreenText.loadedLanguage(), menus)

            ScreenText.attach(session, "other")
            assertSame(ScreenText.loadedLanguage(), menus)
        } finally {
            ScreenText.invalidate()
        }
    }

    /** Counts how often a translation formats it */
    private class Counted {
        var count = 0
        override fun toString() = "c".also { count++ }
    }

    /** A known key is translated once, like with [ScreenText.tr], not once to check it and again to show it */
    fun `known keys are translated once`() {
        val session = createSession()
        session.language = language("first", "menu.test" to "First %s")
        val context = renderer(session).context
        val shown = Counted()
        assertEquals(ScreenText.tr(context, "menu.test", shown).message, "First c")
        val checked = Counted()
        assertEquals(ScreenText.trOrNull(context, "menu.test", checked)!!.message, "First c")
        assertEquals(shown.count, 1)
        assertEquals(checked.count, shown.count)

        // a language change after the check translates it again
        val changed = Counted()
        val text = ScreenText.trOrNull(context, "menu.test", changed)!!
        session.language = language("second", "menu.test" to "Second %s")
        assertEquals(text.message, "Second c")
    }

    fun `video settings off and percent labels follow the session language`() {
        val session = createSession()
        session.language = language("fr", "options.generic_value" to "%s : %s", "options.percent_value" to "%s : %s %%", "options.off" to "NON", "options.renderClouds" to "Nuages", "options.attackIndicator" to "Viseur", "options.entityDistanceScaling" to "Entités")
        val options = GameOptionsManager.options
        val previous = Triple(options.renderClouds.value, options.attackIndicator.value, options.entityDistanceScaling.value)
        try {
            options.renderClouds.set("false")
            options.attackIndicator.set(0)
            options.entityDistanceScaling.set(1.0)
            val gui = GuiRenderTestUtil.create(session).apply { context.profile = session.profiles.rendering }
            val labels = VideoSettingsMenu(gui).widgets.mapNotNull { (it as? SliderElement)?.textElement?.chatComponent?.message ?: (it as? AbstractButtonElement)?.textElement?.chatComponent?.message }
            assertTrue("Nuages : NON" in labels, "$labels")
            assertTrue("Viseur : NON" in labels, "$labels")
            assertTrue("Entités : 100 %" in labels, "$labels")
        } finally {
            options.renderClouds.set(previous.first)
            options.attackIndicator.set(previous.second)
            options.entityDistanceScaling.set(previous.third)
        }
    }

    /** The slider labels of the given captions, with their positions. */
    private fun SpecScreen.sliders(vararg captions: String) = widgets.filterIsInstance<SliderElement>().mapNotNull { slider ->
        val text = slider.textElement.chatComponent.message
        captions.firstOrNull { text.startsWith(it) }?.let { Pair(text, slider.value) }
    }

    fun `fov, notification time and anisotropy sliders follow a resource reload without moving`() {
        val session = createSession()
        session.language = language("first", "options.generic_value" to "%s = %s", "options.multiplier" to "×%s", "options.fov" to "Sicht", "options.notifications.display_time" to "Meldung", "options.maxAnisotropy" to "Filter")
        val options = GameOptionsManager.options
        val previous = Triple(options.notificationDisplayTime.value, options.maxAnisotropyBit.value, options.textureFiltering.value)
        val gui = GuiRenderTestUtil.create(session).apply { context.profile = session.profiles.rendering }
        val fov = gui.context.profile.camera.fov
        try {
            options.notificationDisplayTime.set(1.5)
            options.maxAnisotropyBit.set(2)
            options.textureFiltering.set(2)
            gui.context.profile.camera.fov = 90.0f
            val menus = listOf(OptionsMenu(gui), AccessibilityMenu(gui), VideoSettingsMenu(gui))
            val before = menus.flatMap { it.sliders("Sicht", "Meldung", "Filter") }
            assertEquals(before.map { it.first }, listOf("Sicht = 90", "Meldung = ×1.5", "Filter = ×4"))

            session.language = language("second", "options.generic_value" to "%s: %s", "options.multiplier" to "%s fois", "options.fov" to "Champ", "options.notifications.display_time" to "Avis", "options.maxAnisotropy" to "Filtrage")
            ScreenText.invalidate()
            for (menu in menus) menu.tick()
            val after = menus.flatMap { it.sliders("Champ", "Avis", "Filtrage") }
            assertEquals(after.map { it.first }, listOf("Champ: 90", "Avis: 1.5 fois", "Filtrage: 4 fois"))
            assertEquals(after.map { it.second }, before.map { it.second })
        } finally {
            options.notificationDisplayTime.set(previous.first)
            options.maxAnisotropyBit.set(previous.second)
            options.textureFiltering.set(previous.third)
            gui.context.profile.camera.fov = fov
        }
    }

    fun `toasts follow the session language`() {
        val session = createSession()
        session.language = language("first", "toast.test" to "zz")
        val renderer = renderer(session)
        val toasts = ToastsElement(renderer)
        val toast = toasts.SystemToast(null, ScreenText.tr(renderer.context, "toast.test"), null)
        assertEquals(toast.title.message, "zz")
        val height = toast.height

        val revision = renderer.context.fontRevision
        session.language = language("second", "toast.test" to "zzzzz zzzzz zzzzz zzzzz zzzzz zzzzz")
        assertTrue(renderer.context.fontRevision > revision, "the language change did not start a new layout")
        assertEquals(toast.title.message, "zzzzz zzzzz zzzzz zzzzz zzzzz zzzzz")
        assertTrue(toast.height > height, "the toast kept the size of the old title: ${toast.height}")
    }
}
