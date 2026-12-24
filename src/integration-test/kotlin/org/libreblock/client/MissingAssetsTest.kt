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
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.util.AssetsOptions
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.SettingsNotices
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.title.MissingAssetsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import java.util.Queue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The first start without a network. */
@Test(groups = ["rendering"], singleThreaded = true)
class MissingAssetsTest {
    private fun await(what: String, ready: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 60.seconds
        while (!ready()) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $what" }
            Thread.sleep(10)
        }
    }

    private fun run(test: (Client, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val previous = AssetsOptions.path
        val onboarding = GameOptionsManager.options.onboardAccessibility.value
        val root = Files.createTempDirectory("libreblock-missing-assets")
        AssetsOptions.path = root
        val profiles = createProfiles()
        profiles.resources.assets.apply {
            defaultResourcePack = false
            defaultSounds = false
            disableIndexAssets = true
        }
        profiles.resources.source.pistonObjects = "http://127.0.0.1:1/\${fullHash}/\${filename}" // nothing listens
        val packs = PackService::class.java.getDeclaredField("profile").apply { isAccessible = true } // a new client in the same process
        val previousPacks = packs.get(PackService)
        packs.set(PackService, null)
        val client = Client(profiles)
        try {
            client.start(audio = false)
            GameOptionsManager.options.onboardAccessibility.set(false)
            val gui = client.context.renderer[GUIRenderer]!!
            await("the notice") { gui.gui.screens.singleOrNull() is MissingAssetsScreen }
            test(client, gui)
        } finally {
            client.stop()
            packs.set(PackService, previousPacks)
            GameOptionsManager.options.onboardAccessibility.set(onboarding)
            AssetsOptions.path = previous
            root.toFile().deleteRecursively()
        }
    }

    /** The background and a toast, as a frame does it. */
    private fun draw(client: Client, gui: GUIRenderer) {
        val panorama = GUIManager::class.java.getDeclaredMethod("drawPanorama").apply { isAccessible = true }
        val toasts = GUIRenderer::class.java.getDeclaredField("menuToasts").apply { isAccessible = true }
        var failure: Throwable? = null
        client.rendering.runOnRenderThread {
            try {
                panorama.invoke(gui.gui)
                gui.systemToast(TextComponent("title"), TextComponent("text"))
                (toasts.get(gui) as LayoutedGUIElement<*>).apply { prepare(); prepareAsync(); postPrepare() }
            } catch (error: Throwable) {
                failure = error
            }
        }
        failure?.let { throw it }
    }

    private fun notice(gui: GUIRenderer) = gui.gui.screens.single() as MissingAssetsScreen

    fun `the player can try again until the assets are here`() = run { client, gui ->
        val first = notice(gui)
        assertEquals(first.title.message, "The assets could not be downloaded")
        assertTrue("ConnectException" in first.message.chatComponent.message, first.message.chatComponent.message)
        assertTrue(first.yesButton.size.x > 0.0f && gui.scaledSize != Vec2f.EMPTY)

        draw(client, gui)
        client.context.queue += { first.yesButton.onSubmit() }
        await("the second notice") { gui.gui.screens.singleOrNull().let { it is MissingAssetsScreen && it !== first } }
        assertNotSame(notice(gui), first)
        draw(client, gui) // what the first load freed is made again

        client.environment.profiles.resources.assets.disableJarAssets = true // the network is back
        val second = notice(gui)
        client.context.queue += { second.yesButton.onSubmit() }
        await("the title") { client.environment.assets.missing == null && gui.overlay == null && gui.gui.screens.singleOrNull() is TitleScreen }
    }

    /** The titles of the toasts over the menus, shown or waiting. */
    private fun toasts(client: Client, gui: GUIRenderer): List<String> {
        val titles = ArrayList<String>()
        client.rendering.runOnRenderThread {
            val layer = gui.toasts ?: return@runOnRenderThread
            fun field(name: String) = ToastsElement::class.java.getDeclaredField(name).apply { isAccessible = true }.get(layer)
            (field("pending") as Queue<*>).let { pending -> while (true) @Suppress("UNCHECKED_CAST") (pending.poll() as (() -> Unit)? ?: break)() }
            val visible = (field("visible") as List<*>).map { shown -> shown!!.javaClass.getDeclaredField("toast").apply { isAccessible = true }.get(shown) }
            (visible + field("queue") as List<*>).filterIsInstance<ToastsElement.SystemToast>().mapTo(titles) { it.title.message }
        }
        return titles
    }

    private fun waiting() = (SettingsNotices::class.java.getDeclaredField("known").apply { isAccessible = true }.get(SettingsNotices) as MutableCollection<*>).clear()

    fun `a notice about damaged settings waits until the start is over`() {
        for (again in listOf(true, false)) {
            waiting()
            SettingsNotices += SettingsNotices.Notice(SettingsNotices.BROKEN, "test.json")
            run { client, gui ->
                val notice = notice(gui)
                assertEquals(toasts(client, gui), listOf<String>())
                if (again) client.environment.profiles.resources.assets.disableJarAssets = true
                client.context.queue += { (if (again) notice.yesButton else notice.noButton).onSubmit() }
                await("the title") { gui.overlay == null && gui.gui.screens.singleOrNull() is TitleScreen && (!again || client.environment.assets.missing == null) }
                await("the notice about the settings") { toasts(client, gui) == listOf("Damaged settings file") }
            }
        }
    }

    fun `the player can go on without them`() = run { client, gui ->
        val notice = notice(gui)
        client.context.queue += { notice.noButton.onSubmit() }
        await("the title") { gui.gui.screens.singleOrNull() is TitleScreen }
        assertEquals(client.state, ClientStates.TITLE)
    }
}
