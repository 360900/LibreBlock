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

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.prepareReload
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The language screen applies and saves its choice (ui/screens 50), menus without a world use the client language for text order (data/translations-fonts 17) and a pack reload rebuilds the textures (data/resource-packs 37). */
@Test(groups = ["rendering"], singleThreaded = true)
class LanguageAndPackReloadTest {

    private fun run(test: (RenderContext, GUIRenderer) -> Unit) = runWithClient { context, gui, _ -> test(context, gui) }

    private fun runWithClient(test: (RenderContext, GUIRenderer, Client) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        val listeners = PackService.reloadListeners.toList()
        try {
            client.asActive {
                try {
                    client.context.window.size = Vec2i(854, 480)
                    client.start(audio = false, assets = false)
                    val guiRenderer = client.context.renderer[GUIRenderer]!!
                    awaitFrames(client.context, 2)
                    test(client.context, guiRenderer, client)
                } finally {
                    client.stop()
                }
            }
        } finally {
            PackService.reloadListeners.clear()
            PackService.reloadListeners += listeners
        }
    }

    private fun missingLanguageAssets() = PriorityAssetsManager(MemoryAssetsManager().apply {
        push(minecraft("pack.mcmeta"), """{"language":{"zz_zz":{"name":"Z","region":"Z"}}}""")
        push(minecraft("lang/en_us.json"), """{"a":"A","options.language.load_translations_failed":"Pack title","options.language.empty_or_missing_translation":"%1${'$'}s pack message"}""")
    })

    private fun language(context: RenderContext, test: (LanguageSettingsMenu) -> Unit): String {
        val profile = context.environment.profiles.eros.general
        val previous = profile.language
        try {
            PackService.reloadListeners.clear()
            fire(context) { context.renderer[GUIRenderer]!!.let { it.gui.push(LanguageSettingsMenu(it)) } }
            awaitFrames(context, 2)
            test(screen<LanguageSettingsMenu>(context)!!)
            val reloaded = CountDownLatch(1)
            PackService.run { reloaded.countDown() }
            reloaded.await(30, TimeUnit.SECONDS)
            return profile.language
        } finally {
            profile.language = previous
            IntegratedLanguage.load(previous)
        }
    }

    fun `done applies the chosen language`() = run { context, gui ->
        val code = language(context) { screen ->
            fire(context) { screen.list.chosen = LanguageSettingsMenu.Language("xx_yy", "X", "Y") }
            click(context, gui, screen, screen.widgets[3])
        }
        assertEquals(code, "xx_yy")
    }

    fun `a chosen language is saved to the options file`() = run { context, gui ->
        val file = Files.createTempFile("libreblock-options", ".txt")
        try {
            GameOptionsManager.enabled = true
            GameOptionsManager.attach(context.environment.profiles, GameOptions(file))
            language(context) { screen ->
                fire(context) { screen.list.chosen = LanguageSettingsMenu.Language("xx_yy", "X", "Y") }
                click(context, gui, screen, screen.widgets[3])
            }
            assertTrue("lang:xx_yy" in Files.readAllLines(file))
        } finally {
            GameOptionsManager.enabled = false
            Files.deleteIfExists(file)
        }
    }

    fun `enter on the list applies the chosen language`() = run { context, _ ->
        val code = language(context) { screen ->
            fire(context) {
                screen.focus(screen.list)
                screen.list.chosen = LanguageSettingsMenu.Language("zz_zz", "Z", "Z")
            }
            key(context, KeyCodes.KEY_ENTER)
        }
        assertEquals(code, "zz_zz")
    }

    fun `text order without a world follows the client language`() = run { context, _ ->
        val language = context.font.language()
        assertNotNull(language)
        assertSame(language, ScreenText.client(context.environment.assets, context.environment.profiles.eros.general.language))
    }

    fun `missing translations open the language error screen and keep the previous language`() = runWithClient { context, _, _ ->
        try {
            var previous: Translator? = null
            fire(context) { previous = ScreenText.client(context.environment.assets, "en_us") }
            assertNotNull(previous)
            var result: Translator? = null
            fire(context) { result = ScreenText.client(missingLanguageAssets(), "zz_zz") }
            assertSame(result, previous)
            awaitFrames(context, 2)
            val error = screen<LanguageErrorMenu>(context)
            assertNotNull(error)
            assertEquals(error!!.titleText.message, "Couldn't load translations")
            assertEquals(error.messageText.message, "zz_zz (no text available)")
        } finally {
            ScreenText.invalidate()
        }
    }

    fun `a prepared client language keeps the previous language snapshot`() = runWithClient { _, _, _ ->
        val previous = IntegratedLanguage.LANGUAGE
        val load = ScreenText.prepareClient(missingLanguageAssets(), "zz_zz", previous)
        assertSame(load.language, previous)
        assertEquals(load.missing, "zz_zz")
    }

    fun `missing translations without a previous language show the pre-reload english fallback`() = runWithClient { context, _, _ ->
        val loaded = ScreenText::class.java.getDeclaredField("loaded").apply { isAccessible = true }
        val saved = loaded.get(ScreenText)
        try {
            var result: Translator? = null
            fire(context) {
                loaded.set(ScreenText, null)
                result = ScreenText.client(missingLanguageAssets(), "zz_zz")
            }
            assertNull(result)
            awaitFrames(context, 2)
            val error = screen<LanguageErrorMenu>(context)
            assertNotNull(error)
            assertEquals(error!!.titleText.message, "Couldn't load translations")
            assertEquals(error.messageText.message, "zz_zz (no text available)")
        } finally {
            fire(context) { loaded.set(ScreenText, saved) }
        }
    }

    /**
     * Runs a full resource reload on [assets] with the client and session language set to [client] and [sessionCode].
     * The swap, the reload and the restore each happen within one render thread task, so no frame draws text with a language that is not loaded yet.
     */
    private fun reloadLanguages(context: RenderContext, assets: SessionAssetsManager, session: PlaySession, client: String, sessionCode: String) {
        val environment = context.environment
        val clientProfile = environment.profiles.eros.general
        val previousClient = clientProfile.language
        val previousSession = session.profiles.session.language
        val previousAssets = session.assets
        onPacks { PackService.bind(session) }
        try {
            fire(context) {
                context.environment = environment.copy(assets = assets)
                SESSION_ASSETS.set(session, assets)
                clientProfile.language = client
                session.profiles.session.language = sessionCode
                val reload = context.prepareReload()
                try {
                    reload.prepare()
                    reload.apply()
                } finally {
                    reload.close()
                }
            }
            awaitFrames(context, 2)
        } finally {
            fire(context) {
                clientProfile.language = previousClient
                session.profiles.session.language = previousSession
                SESSION_ASSETS.set(session, previousAssets)
                context.environment = environment
            }
            PackService.leave(session, false)
            onPacks {}
        }
    }

    /** Runs [task] on the pack service and waits for it */
    private fun onPacks(task: () -> Unit) {
        val done = CountDownLatch(1)
        PackService.run {
            try {
                task()
            } finally {
                done.countDown()
            }
        }
        assertTrue(done.await(30, TimeUnit.SECONDS))
    }

    /** The context's assets with a language that has no translations on top */
    private fun withMissingLanguage(context: RenderContext) = SessionAssetsManager(context.environment.assets.properties).apply {
        this += MemoryAssetsManager().apply { push(minecraft("pack.mcmeta"), """{"language":{"zz_zz":{"name":"Z","region":"Z"}}}""") }
        this += context.environment.assets
    }

    fun `missing translations for the client and the world open one error screen`() = runWithClient { context, gui, _ ->
        val session = createSession()
        val previous = session.language
        try {
            reloadLanguages(context, withMissingLanguage(context), session, "zz_zz", "zz_zz")
            assertEquals(gui.gui.screens.count { it is LanguageErrorMenu }, 1)
            assertSame(session.language, previous)
        } finally {
            fire(context) { gui.gui.clear() }
            ScreenText.invalidate()
        }
    }

    fun `missing translations only for the world open its error screen`() = runWithClient { context, gui, _ ->
        val session = createSession()
        val previous = session.language
        try {
            reloadLanguages(context, withMissingLanguage(context), session, "en_us", "zz_zz")
            assertEquals(gui.gui.screens.count { it is LanguageErrorMenu }, 1)
            assertSame(session.language, previous)
        } finally {
            fire(context) { gui.gui.clear() }
            ScreenText.invalidate()
        }
    }

    fun `a pack reload rebuilds the textures`() = run { context, _ ->
        val textures = context.profile.textures
        val previous = textures.mipmaps
        val mipmaps = if (previous == 1) 2 else 1
        try {
            textures.mipmaps = mipmaps
            PackService.reloads.reload()
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (context.textures.static.mipmaps != mipmaps && !timeout.hasPassedNow()) Thread.sleep(20)
            assertEquals(context.textures.static.mipmaps, mipmaps)
        } finally {
            textures.mipmaps = previous
        }
    }

    fun `a pack reload reports every listener`() = run { _, _ ->
        val progress = mutableListOf<Double>()
        val sample: () -> Unit = { progress += PackService.reloads.progress }
        PackService.reloadListeners.add(0, sample)
        PackService.reloadListeners += sample
        PackService.reloads.reload()
        assertEquals(progress.size, 2)
        assertTrue(progress.first() < 0.5, "Progress before the listeners: ${progress.first()}")
        assertEquals(progress.last(), 1.0)
    }

    fun `the result of a pack reload waits for the overlay`() = run { _, gui ->
        PackService.reloads.reload()
        val state = gui.overlay!!.state
        assertTrue(state.fadeOutStart - state.fadeInStart >= 1000L, "Handled after ${state.fadeOutStart - state.fadeInStart} ms")
    }

    private fun click(context: RenderContext, gui: GUIRenderer, screen: SpecScreen, element: Element) {
        val local = screen.position(element)!! + element.size / 2.0f
        val size = Vec2f(context.window.size)
        fire(context) { context.events.fire(MouseMoveEvent(context, position = Vec2f(local.x * size.x / gui.scaledSize.x, local.y * size.y / gui.scaledSize.y), delta = Vec2f.EMPTY)) }
        awaitFrames(context, 1)
        key(context, KeyCodes.MOUSE_BUTTON_LEFT)
    }

    private fun key(context: RenderContext, code: KeyCodes) {
        fire(context) {
            context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.PRESS))
            context.events.fire(KeyInputEvent(context, code, KeyChangeTypes.RELEASE))
        }
        awaitFrames(context, 1)
    }

    private fun fire(context: RenderContext, action: () -> Unit) = context.rendering.runOnRenderThread(action)

    private inline fun <reified T> screen(context: RenderContext): T? {
        return (context.renderer[GUIRenderer]!!.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? T
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private companion object {
        val SESSION_ASSETS = PlaySession::assets.field
    }
}
