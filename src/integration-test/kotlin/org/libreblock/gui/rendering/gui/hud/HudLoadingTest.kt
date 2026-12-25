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

package org.libreblock.gui.rendering.gui.hud

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.AssetsProgress
import org.libreblock.camera.SessionCamera
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyCodePointRenderer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.hud.elements.other.SavingIndicatorElement
import org.libreblock.gui.rendering.gui.hud.elements.other.SleepOverlayElement
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.title.TitleSpec
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

@Test(groups = ["gui", "hud"])
class HudLoadingTest {
    fun `debug overlay waits for startup assets but draws during level loading`() {
        val session = createSession()
        val gui = gui(session) {
            for (entry in listOf(
                DebugEntries.FPS, DebugEntries.CHUNK_SOURCE_STATS, DebugEntries.CHUNK_RENDER_STATS, DebugEntries.CHUNK_SECTION_STATUS,
                DebugEntries.PLAYER_POSITION, DebugEntries.PLAYER_SECTION_POSITION, DebugEntries.PLAYER_SPEED, DebugEntries.LIGHT_LEVELS,
                DebugEntries.HEIGHTMAP, DebugEntries.BIOME, DebugEntries.LOOKING_AT_BLOCK_STATE, DebugEntries.LOOKING_AT_FLUID_STATE, DebugEntries.LOOKING_AT_ENTITY,
            )) this[entry] = DebugEntryStatus.ALWAYS_ON
        }
        val hud = gui.hud!!
        val debug = hud[DebugHUDElement]!!
        val assets = AssetsProgress()
        gui.context.assetsProgress = assets
        val draws = mutableListOf<VertexBuffer>()
        val system = gui.context.system as DummyRenderSystem
        system.onDraw = { draws += it }

        val screen = LayoutedGUIElement(TerrainScreen(gui, session))
        val camera = session.camera
        fun frame(expectedAccents: Set<Int>) {
            assertFalse(session.world.loaded)
            assertNotNull(session.load.tracker)
            debug.tick()
            hud.drawAsync(gui.levelLoading)
            draws.clear()
            hud.drawDebug()
            assertEquals(draws, listOf(requireNotNull(debug.mesh).buffer))

            val recording = RecordingGuiConsumer()
            debug.layout.forceRender(Vec2f.EMPTY, recording, null)
            assertTrue(recording.chars.isNotEmpty())
            val accents = recording.quads.filter { it.end.x - it.start.x == 1.0f }.map { it.tint.argb }.toSet()
            assertEquals(accents, expectedAccents)
        }

        try {
            session.load.start(WorldLoadReasons.OTHER)
            assertNull(camera.entity.physics.positionInfo.chunk)
            gui.gui.elementOrder += screen
            hud.drawAsync(gui.levelLoading)
            hud.drawDebug()
            assertTrue(draws.isEmpty())
            assertNull(debug.mesh)
            assets.finish()
            frame(setOf(0xFFFFFFFF.toInt(), 0xFF00FF00.toInt()))

            session::camera.forceSet(SessionCamera(session))
            frame(setOf(0xFF00FF00.toInt()))
        } finally {
            session.load.stop()
            session::camera.forceSet(camera)
            system.onDraw = null
            gui.gui.elementOrder.clear()
            screen.unload()
            hud.unload()
            gui.context.queue.work()
        }
    }

    /** The HUD block belongs to a rendered level: a session that is configured again has none. */
    fun `hud block needs a level`() {
        val session = createSession()
        val gui = gui(session) {}
        val hud = gui.hud!!
        hud.register(SleepOverlayElement)
        val block = HUDManager::class.java.getDeclaredField("values").apply { isAccessible = true }
        fun drawn(loaded: Boolean): Collection<*> {
            session.world.loaded = loaded
            gui.prepareDrawAsync()
            return block.get(hud) as Collection<*>
        }
        try {
            assertEquals(drawn(true).toList(), listOf(hud[SleepOverlayElement]))
            assertTrue(drawn(false).isEmpty())
        } finally {
            hud.unload()
            gui.context.queue.work()
        }
    }

    fun `speed entry shows the known movement of the camera entity`() {
        val session = createSession()
        val gui = gui(session) { this[DebugEntries.PLAYER_SPEED] = DebugEntryStatus.ALWAYS_ON }
        val text = StringBuilder()
        val glyph = DummyCodePointRenderer()
        gui.context.font = FontManager(object : FontType {
            override fun get(codePoint: Int) = glyph.also { text.appendCodePoint(codePoint) }
        })
        val minecart = Minecart(session, EntityType(Minecart.identifier, null, 0.98f, 0.7f, factory = Minecart), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY).apply { init() }
        val debug = gui.hud!![DebugHUDElement]!!
        fun shown(entity: Entity): String {
            session.camera::entity.forceSet(DataObserver(entity))
            entity.physics.velocity.put(Vec3d(2.0, 0.0, 0.0))
            text.clear()
            debug.layout.forceRender(Vec2f.EMPTY, RecordingGuiConsumer(), null)
            return text.toString()
        }
        try {
            assertTrue("2.000" in shown(session.player), "$text")
            assertTrue("0.400" in shown(minecart), "$text")
        } finally {
            gui.hud!!.unload()
            gui.context.queue.work()
        }
    }

    fun `debug overlay still draws over a later resource reload`() {
        val gui = gui(createSession()) { this[DebugEntries.FPS] = DebugEntryStatus.ALWAYS_ON }
        val hud = gui.hud!!
        val debug = hud[DebugHUDElement]!!
        gui.context.assetsProgress = AssetsProgress().apply { finish() }
        val draws = mutableListOf<VertexBuffer>()
        val system = gui.context.system as DummyRenderSystem
        system.onDraw = { draws += it }
        val clock = TitleSpec.clock
        var now = 1000L
        TitleSpec.clock = { now }
        try {
            gui.prepareDrawAsync()
            gui.draw()
            assertEquals(draws, listOf(requireNotNull(debug.mesh).buffer))

            gui.showReload(fadeIn = true, complete = { false })
            val reload = requireNotNull(gui.overlay)
            gui.prepareDrawAsync()
            now += 500
            gui.prepareDrawAsync()
            assertTrue(reload.hidesScreen)
            assertTrue(gui.context.overlayActive)
            draws.clear()
            gui.draw()
            assertEquals(draws, listOf(requireNotNull(reload.element.mesh).buffer, requireNotNull(debug.mesh).buffer))
        } finally {
            TitleSpec.clock = clock
            system.onDraw = null
            gui.hideReload()
            hud.unload()
            gui.context.queue.work()
        }
    }

    fun `saving indicator and toasts draw over the reload overlay and below the debug overlay`() {
        val gui = gui(createSession()) { this[DebugEntries.FPS] = DebugEntryStatus.ALWAYS_ON }
        val hud = gui.hud!!
        hud.register(SavingIndicatorElement)
        hud.register(ToastsElement)
        val saving = hud[SavingIndicatorElement]!!
        val toasts = hud[ToastsElement]!!
        val assets = AssetsProgress()
        gui.context.assetsProgress = assets
        val draws = mutableListOf<VertexBuffer>()
        val system = gui.context.system as DummyRenderSystem
        system.onDraw = { draws += it }
        val clock = TitleSpec.clock
        var now = 1000L
        TitleSpec.clock = { now }
        fun draw(): List<VertexBuffer> {
            repeat(20) { saving.layout.indicator.tick(true) }
            saving.layout.cacheUpToDate = false
            gui.prepareDrawAsync()
            draws.clear()
            gui.draw()
            return draws.toList()
        }
        try {
            gui.showReload(fadeIn = false, complete = { false })
            val reload = requireNotNull(gui.overlay)
            gui.systemToast(TextComponent("toast"), null)
            gui.context.queue.work()
            draw()
            Thread.sleep(100)
            assertEquals(draw(), listOf(reload.element, saving).map { requireNotNull(it.mesh).buffer })
            assertEquals(toasts.layout.shown, 1)

            assets.finish()
            assertTrue(reload.hidesScreen)
            val drawn = draw()
            assertNotNull(toasts.mesh)
            assertEquals(drawn, listOf(reload.element, saving, toasts, hud[DebugHUDElement]!!).map { requireNotNull(it.mesh).buffer })
        } finally {
            TitleSpec.clock = clock
            system.onDraw = null
            gui.hideReload()
            hud.unload()
            gui.context.queue.work()
        }
    }

    fun `an element that fails to unload keeps none of the others`() {
        val gui = gui(createSession()) {}
        val hud = HUDManager(gui)

        class Element(override val guiRenderer: GUIRenderer, private val error: Throwable?) : HUDElement {
            override val context get() = guiRenderer.context
            override var enabled = true
            var unloaded = false
            override fun unload() {
                unloaded = true
                error?.let { throw it }
            }
        }

        val failure = IllegalStateException("broken element")
        val elements = List(3) { Element(gui, failure.takeIf { _ -> it == 0 }) }
        for ((builder, element) in HUDManager.DEFAULT_ELEMENTS.zip(elements)) hud.built[builder] = element
        assertSame(expectThrows(IllegalStateException::class.java) { hud.unload() }, failure)
        assertTrue(elements.all { it.unloaded })
        assertTrue(hud.built.isEmpty())
    }

    private fun gui(session: PlaySession, entries: DebugEntryOptions.() -> Unit): GUIRenderer {
        val context = Rendering(RenderEnvironment.from(session)).context
        context::thread.forceSet(Thread.currentThread())
        context.session = session
        context.font = FontManager(object : FontType {
            private val glyph = DummyCodePointRenderer()
            override fun get(codePoint: Int) = glyph
        })
        context::debug.forceSet(DebugEntryOptions().apply(entries))
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        (context.window as DummyWindow).size = Vec2i(960, 540)
        val gui = requireNotNull(context.renderer.register(GUIRenderer))
        gui::halfSize.forceSet((gui.scaledSize / 2.0f)._0)
        gui::hud.forceSet(HUDManager(gui).apply { register(DebugHUDElement) })
        return gui
    }
}
