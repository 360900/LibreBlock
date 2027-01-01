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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.client.Client
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsRollScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.RedrawProbe.Companion.resize
import org.libreblock.gui.rendering.prepareReload
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Collections
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** What lies below the top screen keeps its mesh only as long as it is the same picture. */
@Test(groups = ["rendering"], singleThreaded = true)
class KeptGuiMeshesTest {

    /** A square that moves in every frame, and one that moves in every tick. */
    private class Moving(gui: GUIRenderer) : Element(gui) {
        var animated = false
        var frames = 0
        var ticks = 0

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            if (animated) {
                frames++
                GuiAnimation.mark()
            }
            canvas.fill(frames, 0, frames + 5, 5, -1)
            canvas.fill(ticks, 10, ticks + 5, 15, -1)
        }

        override fun tick() {
            ticks++
            cacheUpToDate = false
        }

        override fun forceSilentApply() = Unit
    }

    private class Behind(gui: GUIRenderer) : SpecScreen(gui) {
        val moving = add(Moving(gui))
        val label = trButton(LABEL) {}

        override fun layout(width: Int, height: Int) = move(label, width / 2, height / 2)
    }

    private class Popup(gui: GUIRenderer, private val behind: Behind) : PopupScreen(gui, behind, ChatComponent.of("Title"), ChatComponent.of("Message"), emptyList()) {
        @Volatile var ticking = false

        override fun tick() {
            super.tick()
            if (ticking) behind.tick()
        }
    }

    private class Scene(val client: Client) {
        val context = client.context
        val gui = context.renderer[GUIRenderer]!!
        val system = context.system as DummyRenderSystem

        fun <T> render(action: () -> T): T {
            var result: Result<T>? = null
            assertTrue(context.rendering.runOnRenderThread { result = runCatching(action) })
            return result!!.getOrThrow()
        }

        fun frames(count: Int = 2) {
            val start = context.renderStats.totalFrames
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (context.renderStats.totalFrames < start + count) {
                check(!timeout.hasPassedNow()) { "Timed out waiting for $count frames" }
                Thread.sleep(20)
            }
        }

        fun drawn(draw: () -> Unit): List<DummyVertexBuffer> {
            val drawn = ArrayList<VertexBuffer>()
            system.onDraw = { drawn += it }
            try {
                draw()
            } finally {
                system.onDraw = null
            }
            return drawn.map { it as DummyVertexBuffer }
        }
    }

    private fun run(test: Scene.() -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.context.window.size = Vec2i(854, 480)
            client.start(audio = false, assets = false)
            client.context.environment.profiles.gui.menuBackgroundBlur = 0
            Scene(client).test()
        } finally {
            client.stop()
            ScreenText.invalidate()
        }
    }

    /** The screen behind a popup is kept, and drawn anew after [change]: as one that is drawn for the first time. */
    private fun changes(change: Scene.(Behind, Popup) -> Unit) = run {
        val behind = Behind(gui)
        val popup = Popup(gui, behind)
        render { gui.gui.push(behind); gui.gui.push(popup) }
        frames()
        fun shown() = render { drawn(gui.gui::draw) }.also { assertEquals(it.size, 2) }.first() // the popup is the other one

        val before = shown()
        frames()
        assertSame(shown(), before)
        change(behind, popup)
        frames()
        render {
            val after = drawn(gui.gui::draw).first()
            assertNotSame(after, before)
            behind.moving.animated = false // the square stays where it was drawn
            behind.moving.cacheUpToDate = false
            val fresh = KeptGuiMeshes(gui)
            assertEquals(after.data, drawn { fresh.draw({}) { behind.forceRender(Vec2f.EMPTY, it, null) } }.single().data)
            fresh.unload()
        }
    }

    @Test(timeOut = 60_000)
    fun `a screen behind a popup is drawn anew after a resize`() = changes { _, _ ->
        val size = gui.scaledSize
        render { context.window.size = Vec2i(1000, 600) }
        frames()
        assertFalse(gui.scaledSize == size)
    }

    private fun Scene.reload() = render {
        val reload = context.prepareReload()
        try {
            reload.prepare()
            reload.apply()
        } finally {
            reload.close()
        }
    }

    @Test(timeOut = 60_000)
    fun `a screen behind a popup is drawn anew after a reload`() = changes { _, _ -> reload() }

    @Test(timeOut = 60_000)
    fun `a screen behind a popup is drawn anew after a language change`() = changes { behind, _ ->
        val environment = context.environment
        val assets = SessionAssetsManager(environment.assets.properties).apply {
            this += MemoryAssetsManager().apply {
                push(minecraft("pack.mcmeta"), """{"language":{"zz_zz":{"name":"Z","region":"Z"}}}""")
                push(minecraft("lang/zz_zz.json"), """{"$LABEL":"Other"}""")
            }
            this += environment.assets
        }
        render {
            context.environment = environment.copy(assets = assets)
            environment.profiles.eros.general.language = "zz_zz"
        }
        reload()
        frames()
        assertEquals(behind.label.textElement.chatComponent.message, "Other")
    }

    @Test(timeOut = 60_000)
    fun `a screen behind a popup is drawn anew while it is animated`() = changes { behind, _ -> render { behind.moving.animated = true; behind.moving.cacheUpToDate = false } }

    @Test(timeOut = 60_000)
    fun `a screen behind a popup is drawn anew after a tick`() = changes { behind, popup ->
        popup.ticking = true
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (behind.moving.ticks == 0) {
            check(!timeout.hasPassedNow()) { "No tick" }
            Thread.sleep(20)
        }
        popup.ticking = false
    }

    @Test(timeOut = 60_000)
    fun `the same quads are uploaded again for another size and other fonts only`() = run {
        render {
            val meshes = KeptGuiMeshes(gui)
            fun shown() = drawn { meshes.draw({}) { it.addQuad(Vec2f.EMPTY, gui.halfSize * 2.0f, ChatColors.WHITE, null) }; meshes.finish() }.single()
            val first = shown()
            assertSame(shown(), first)

            context.fontRevision++
            val fonts = shown()
            assertNotSame(fonts, first)
            assertSame(shown(), fonts)

            gui.resize(gui.scaledSize * 2.0f)
            val size = shown()
            assertEquals(size.data, first.data)
            assertNotSame(size, fonts)
            assertSame(shown(), size)
            meshes.unload()
        }
    }

    @Test(timeOut = 60_000)
    fun `the meshes of the credits are freed once, by the render thread, when they end`() {
        val freed = Collections.synchronizedList(ArrayList<Pair<DummyVertexBuffer, Thread>>())
        lateinit var meshes: List<DummyVertexBuffer>
        lateinit var thread: Thread
        fun assertFreed() = assertEquals(meshes.map { mesh -> freed.filter { it.first === mesh }.map { it.second } }, meshes.map { listOf(thread) })
        run {
            thread = context.thread
            render { gui.gui.push(CreditsRollScreen(gui, poem = false)) }
            frames()
            render {
                system.onUnload = { freed += Pair(it, Thread.currentThread()) }
                meshes = drawn { context.renderer[TitleBackgroundRenderer]!!.draw() }
                assertTrue(meshes.isNotEmpty())
                assertTrue(freed.none { (mesh) -> mesh in meshes })
                gui.gui.pop()
            }
            frames()
            assertFreed()
        }
        assertFreed() // not again at the end
    }

    private companion object {
        const val LABEL = "test.label"
    }
}
