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

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.IntegratedAssets
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ChatSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.CloudSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ControlsSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.FontSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.GUISettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MouseSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MusicSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OnlineOptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.SkinCustomizationMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.VideoSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The title, pause and options screens show texts, never translation keys, while the game language holds only the client's built-in strings. */
@Test(groups = ["rendering"])
class ScreenTranslationKeysTest {
    private val key = Regex("[a-z][a-z0-9_]*(\\.[A-Za-z0-9_-]+)+")

    private fun run(test: (RenderContext, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            awaitFrames(client.context, 2)
            val environment = client.context.environment
            val code = environment.profiles.eros.general.language
            ScreenText.applyClient(ScreenText.ClientLoad(environment.assets, code, LanguageUtil.loadSession(code, IntegratedAssets.DEFAULTS), null))
            test(client.context, gui)
        } finally {
            ScreenText.invalidate()
            client.stop()
        }
    }

    /** Every text the element tree of [root] holds: element texts, labels and tooltips. */
    private fun texts(root: Any): List<String> {
        val seen = IdentityHashMap<Any, Unit>()
        val texts = mutableListOf<String>()
        fun visit(value: Any?) {
            if (value == null || seen.put(value, Unit) != null) return
            when (value) {
                is ChatComponent -> texts += value.message
                is Map<*, *> -> value.forEach { (k, v) -> visit(k); visit(v) }
                is Iterable<*> -> value.forEach(::visit)
                is Array<*> -> value.forEach(::visit)
                is Pair<*, *> -> { visit(value.first); visit(value.second) }
                is Element -> {
                    var type: Class<*>? = value.javaClass
                    while (type != null && type != Any::class.java) {
                        for (field in type.declaredFields) {
                            if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive || field.name == "parent") continue
                            if (!field.trySetAccessible()) continue
                            visit(field.get(value))
                        }
                        type = type.superclass
                    }
                }
            }
        }
        visit(root)
        return texts
    }

    private fun known(token: String) = IntegratedLanguage.LANGUAGE.translate(minecraft(token)) != null || IntegratedLanguage.LANGUAGE.translate(libreblock(token)) != null

    private fun rawKeys(texts: List<String>) = texts.filter { text ->
        val trimmed = text.trim()
        trimmed.matches(key) || trimmed.split(' ', '\n').map { it.trim(':', ',', '(', ')', '"', '\'') }.any { it.matches(key) && known(it) }
    }

    private fun assertTranslated(context: RenderContext, gui: GUIRenderer, create: () -> Element): List<String> {
        var screen: Element? = null
        context.rendering.runOnRenderThread { screen = create().also { gui.gui.push(it as LayoutedElement) } }
        awaitFrames(context, 2)
        val texts = texts(screen!!)
        assertTrue(texts.isNotEmpty(), "${screen!!.javaClass.simpleName} shows no text")
        assertEquals(rawKeys(texts), emptyList<String>(), "${screen!!.javaClass.simpleName} shows translation keys")
        context.rendering.runOnRenderThread { gui.gui.pop() }
        awaitFrames(context, 1)
        return texts
    }

    fun `title pause and options screens resolve every key they show`() = run { context, gui ->
        val screens = listOf<() -> Element>(
            { TitleScreen(gui, "Player", "1.21.4") },
            { PauseMenu(gui) },
            { OptionsMenu(gui) },
            { VideoSettingsMenu(gui) },
            { MusicSettingsMenu(gui) },
            { ChatSettingsMenu(gui) },
            { GUISettingsMenu(gui) },
            { CloudSettingsMenu(gui) },
            { ControlsSettingsMenu(gui) },
            { MouseSettingsMenu(gui) },
            { KeyBindsScreen(gui) },
            { LanguageSettingsMenu(gui) },
            { AccessibilityMenu(gui) },
            { FontSettingsMenu(gui) },
            { OnlineOptionsMenu(gui) },
            { SkinCustomizationMenu(gui) },
            { LanguageErrorMenu(gui, LanguageUtil.loadBuiltin(context.environment.assets), "xx_xx") },
        )
        val shown = screens.map { assertTranslated(context, gui, it) }
        assertTrue(shown.first().containsAll(listOf("Singleplayer", "Options...", "Mods & Packs")), shown.first().toString())
        assertTrue(shown[2].contains("Done"), shown[2].toString())
    }

    fun `the key check finds raw keys`() {
        LibreBlockSIT.setup()
        IntegratedLanguage.load("en_us")
        assertEquals(rawKeys(listOf("Options...", "LibreBlock 1.21.4", "menu.options", "Open menu.mods_packs:", "e.g. this")), listOf("menu.options", "Open menu.mods_packs:"))
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }
}
