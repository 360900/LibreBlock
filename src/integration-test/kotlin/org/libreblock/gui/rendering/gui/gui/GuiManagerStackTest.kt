/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.data.physics.spec.MovementSpecUtil.packets
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsRollScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.renderer.renderer.pipeline.RendererPipeline
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.network.session.play.tick.FrameTicks
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.play.entity.player.ChangeGameModeC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.protocol.packets.s2c.play.combat.KillCombatEventS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu

@Test(groups = ["rendering"])
class GuiManagerStackTest {

    fun `title is the root screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            val title = gui.elementOrder.single()

            assertEquals(client.state, ClientStates.TITLE)
            assertTrue((title as LayoutedGUIElement<*>).layout is TitleScreen)

            runOnRenderThread(client.context) { gui.popOrPause() }
            assertEquals(gui.elementOrder.single(), title)

            runOnRenderThread(client.context) { gui.pause() }
            assertEquals(gui.elementOrder.single(), title)

            val session = createPlaySession()
            client.enterPlay(session)
            assertEquals(client.state, ClientStates.PLAYING)
            assertNull(gui.elementOrder.singleOrNull())

            runOnRenderThread(client.context) { gui.pause() }
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is PauseMenu)

            client.leavePlay()
            assertEquals(client.state, ClientStates.TITLE)
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is TitleScreen)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 10_000)
    fun `atlas reload rebuilds the title`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            val atlas = renderer.atlas

            runOnRenderThread(client.context) {
                renderer.unload()
                renderer.reloadAtlas()
                gui.open(TitleScreen)
            }

            assertNotSame(renderer.atlas, atlas)
            assertEquals(gui.elementOrder.size, 1)
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is TitleScreen)
        } finally {
            client.stop()
        }
    }

    fun `environment switch waits for play to end`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val replacement = ClientAssets.createIntegrated(client.profiles)
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())

            client.applyEnvironment(replacement)
            assertNotSame(client.environment, replacement)

            client.leavePlay()
            assertSame(client.environment, replacement)
        } finally {
            replacement.assets.unload()
            client.stop()
        }
    }

    @Test(timeOut = 10_000)
    fun `transient screens unload when replaced`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui

            runOnRenderThread(client.context) {
                gui.push(TestScreen(renderer))
                val element = gui.elementOrder.first() as LayoutedGUIElement<*>
                element.prepareAsync()
                element.postPrepare()
                assertNotNull(element.mesh)

                renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
                gui.open(TitleScreen)
                assertNull(element.mesh)

                element.prepareAsync()
                assertNull(element.mesh)
            }
            assertTrue(renderer.widgetInput.inputType.isKeyboard)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `a screen opened from play already has the released pointer`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val renderer = client.context.renderer[GUIRenderer]!!
            val screen = TestScreen(renderer)
            runOnRenderThread(client.context) { renderer.gui.rearrange { it += renderer.gui.layout(screen) } }
            assertSame(screen.handlerOnOpen, renderer)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `entering play while dead opens the death screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            session.player.healthCondition = HealthCondition(hp = 0.0f)
            client.enterPlay(session)
            val gui = client.context.renderer[GUIRenderer]!!.gui

            val death = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout
            assertTrue(death is RespawnMenu)
            assertNull((death as RespawnMenu).cause)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `dying before the gui listens keeps the cause for the first death screen only`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            session.player.healthCondition = HealthCondition(hp = 0.0f)
            val buffer = PlayOutByteBuffer(session)
            buffer.writeVarInt(session.player.id)
            val cause = "Tester was slain".encodeToByteArray()
            buffer.writeByte(0x08); buffer.writeShort(cause.size); buffer.writeBareByteArray(cause)
            KillCombatEventS2CP(PlayInByteBuffer(buffer.toArray(), session)).handle(session)
            client.enterPlay(session)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            fun death() = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as RespawnMenu

            assertEquals(death().cause?.message, "Tester was slain")
            runOnRenderThread(client.context) { gui.clear(); gui.openNoScreen() }
            assertNull(death().cause)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `closing the last screen while dead opens the death screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            session.player.healthCondition = HealthCondition(hp = 0.0f)
            client.enterPlay(session)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            runOnRenderThread(client.context) {
                gui.clear()
                assertNull(gui.elementOrder.singleOrNull())
                gui.pause()
                gui.pop()
                assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is RespawnMenu)
            }
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `the death screen opened for no screen keeps the break and a requested screen aborts it`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            val breaking = session.camera.interactions.breaking
            runOnRenderThread(client.context) { ChatElement.open(renderer, "kept"); gui.clear(preserveChat = true) }
            breaking::destroying.forceSet(true)
            runOnRenderThread(client.context) { gui.openNoScreen() }
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is ChatElement)
            assertTrue(breaking.destroying)
            runOnRenderThread(client.context) { gui.clear() }

            session.player.healthCondition = HealthCondition(hp = 0.0f)
            while (gui.elementOrder.isEmpty()) Thread.sleep(10) // the next tick opens it
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is RespawnMenu)
            assertTrue(breaking.destroying)

            runOnRenderThread(client.context) { gui.clear(); gui.openNoScreen() }
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is RespawnMenu)
            assertTrue(breaking.destroying)

            runOnRenderThread(client.context) { gui.clear(); gui.pause() }
            assertFalse(breaking.destroying)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `closing the last screen alive leaves no screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val gui = client.context.renderer[GUIRenderer]!!.gui

            runOnRenderThread(client.context) { gui.pause() }
            runOnRenderThread(client.context) { gui.pop() }

            assertNull(gui.elementOrder.singleOrNull())
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `only a moved mouse schedules a mouse narration`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            lateinit var credits: CreditsRollScreen
            val next = ArrayList<Long>()
            var narrated: Any? = null
            runOnRenderThread(client.context) {
                gui.pause()
                next += gui.narration.schedule.next
                credits = CreditsRollScreen(renderer, poem = false)
                gui.push(credits)
                narrated = gui.narration.screen
                gui.remove(credits)
                next += gui.narration.schedule.next
                gui.onMouseMove(renderer.currentMousePosition)
                next += gui.narration.schedule.next
            }
            assertSame(narrated, credits)
            assertTrue("The LibreBlock contributors" in credits.narrationTitle, credits.narrationTitle)
            assertEquals(next.take(2), listOf(Long.MAX_VALUE, Long.MAX_VALUE))
            assertTrue(next.last() < Long.MAX_VALUE)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `what lies still below the top screen is uploaded once`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val renderer = context.renderer[GUIRenderer]!!
            val system = context.system as DummyRenderSystem
            context.environment.profiles.gui.menuBackgroundBlur = 0 // a frame blurs only once
            fun uploads(draw: () -> Unit): List<Int> {
                val uploads = ArrayList<Int>()
                runOnRenderThread(context) {
                    draw() // what the elements have yet to upload themselves
                    renderer.gui.draw()
                    repeat(3) {
                        var count = 0
                        system.onUpload = { count++ }
                        try {
                            draw()
                        } finally {
                            system.onUpload = null
                        }
                        uploads += count
                    }
                }
                return uploads
            }

            val behind = OptionsMenu(renderer)
            runOnRenderThread(context) { renderer.gui.push(PopupScreen(renderer, behind, ChatComponent.of("Title"), ChatComponent.of("Message"), emptyList())) }
            awaitFrames(context, 2)
            assertEquals(uploads { renderer.gui.draw() }, listOf(0, 0, 0))

            runOnRenderThread(context) { renderer.gui.push(CreditsRollScreen(renderer, poem = false)) }
            awaitFrames(context, 2)
            assertEquals(uploads { context.renderer[TitleBackgroundRenderer]!!.draw() }, listOf(0, 0, 0))
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `credits neither draw nor scroll before they are opened`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            lateinit var credits: CreditsRollScreen
            var unopened = -1
            var unopenedScroll = -1.0f
            var opened = -1
            runOnRenderThread(client.context) {
                credits = CreditsRollScreen(renderer, poem = false)
                val layout = gui.layout(credits)
                credits.drawAsync()
                Thread.sleep(20)
                credits.drawAsync()
                unopenedScroll = credits.scroll
                unopened = quads(credits)
                gui.rearrange { it.add(0, layout) }
                opened = quads(credits)
            }
            assertEquals(unopened, 0)
            assertEquals(unopenedScroll, 0.0f)
            assertTrue(credits.lines.any { it.text.isNotEmpty() })
            assertTrue(opened > 0)
        } finally {
            client.stop()
        }
    }

    fun `poem credits clear the stack, suppress end flash audio and respawn`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            runOnRenderThread(client.context) {
                gui.pause()
                CreditsRollScreen.open(renderer, poem = true)
            }
            assertTrue(session.world.environment.suppressEndFlashAudio)
            runOnRenderThread(client.context) { gui.popOrPause() }
            assertTrue(gui.elementOrder.isEmpty())
            assertFalse(session.world.environment.suppressEndFlashAudio)
            val sent = generateSequence { (session.connection as TestNetwork).take() }.filterIsInstance<ClientActionC2SP>().map { it.action }
            assertEquals(sent.toList(), listOf(ClientActionC2SP.ClientActions.PERFORM_RESPAWN))
        } finally {
            client.stop()
        }
    }

    /** An open chat screen survives the terrain screen with its input (ui/title-loading, ui/screens). */
    @Test(timeOut = 30_000)
    fun `open chat is preserved across the terrain loading screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            runOnRenderThread(client.context) { ChatElement.open(renderer, "hello chat") }
            val chat = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as ChatElement
            val input = ChatElement::class.java.getDeclaredField("input").apply { isAccessible = true }.get(chat) as TextInputElement
            assertEquals(input.value, "hello chat")

            runOnRenderThread(client.context) { session.state = PlaySessionStates.SPAWNING }
            val terrain = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as? TerrainScreen
            assertNotNull(terrain)
            assertTrue(gui.elementOrder.none { (it as? LayoutedGUIElement<*>)?.layout is ChatElement })

            runOnRenderThread(client.context) {
                session.state = PlaySessionStates.PLAYING
                terrain!!.tick()
            }
            assertSame((gui.elementOrder.single() as LayoutedGUIElement<*>).layout, chat)
            assertEquals(input.value, "hello chat")
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `an open chat ticks once per client tick`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val renderer = client.context.renderer[GUIRenderer]!!
            val tick = ChatElement::class.java.getDeclaredField("tick").apply { isAccessible = true }
            val ticks = GUIManager::class.java.getDeclaredField("ticks")
            var ticked = 0L
            runOnRenderThread(client.context) {
                renderer.gui.open(ChatElement)
                val chat = (renderer.gui.elementOrder.single() as LayoutedGUIElement<*>).layout as ChatElement
                ticks.forceSet(renderer.gui, FrameTicks())
                renderer.hud!!::ticks.forceSet(FrameTicks())
                val before = tick.getLong(chat)
                renderer.hud!!.drawAsync()
                renderer.gui.drawAsync()
                ticked = tick.getLong(chat) - before
            }
            assertEquals(ticked, 1L)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `an open chat is still prepared while the HUD is hidden`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val renderer = client.context.renderer[GUIRenderer]!!
            val lastRevision = GUIMeshElement::class.java.getDeclaredField("lastRevision").apply { isAccessible = true }
            var prepared = -1L
            var revision = 0L
            runOnRenderThread(client.context) {
                renderer.hudHidden = true
                renderer.gui.open(ChatElement)
                val chat = renderer.gui.elementOrder.single() as LayoutedGUIElement<*>
                lastRevision.setLong(chat, -1L)
                renderer.hud!!.drawAsync()
                renderer.gui.drawAsync()
                prepared = lastRevision.getLong(chat)
                revision = chat.element.cache.revision
            }
            assertEquals(prepared, revision)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `normal clear and open do not keep a preserved chat`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            runOnRenderThread(client.context) { ChatElement.open(renderer, "not preserved") }
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is ChatElement)

            runOnRenderThread(client.context) { gui.clear() }
            assertNull(gui.elementOrder.singleOrNull())
            runOnRenderThread(client.context) { gui.openNoScreen() }
            assertNull(gui.elementOrder.singleOrNull())

            runOnRenderThread(client.context) { ChatElement.open(renderer, "not preserved by open") }
            val chat = gui.elementOrder.single() as LayoutedGUIElement<*>
            runOnRenderThread(client.context) { session.state = PlaySessionStates.SPAWNING }
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is TerrainScreen)
            assertEquals(chat.state, ElementStates.HIDDEN)

            runOnRenderThread(client.context) { gui.open(TitleScreen) }
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is TitleScreen)
            assertEquals(chat.state, ElementStates.CLOSED)
        } finally {
            client.stop()
        }
    }

    /** The frame that shows the terrain screen first does not wait for the world, the next ones draw it behind. */
    @Test(timeOut = 30_000)
    fun `the first frame of the terrain screen has no world`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            session.world.loaded = true
            client.enterPlay(session)
            val context = client.context
            val frames = Collections.synchronizedList(ArrayList<String>())
            val done = CountDownLatch(1)
            runOnRenderThread(context) {
                val world = object : WorldRenderer {
                    override val context = context
                    override val framebuffer get() = null
                    override val layers = LayerSettings()
                    override fun registerLayers() = Unit
                    override fun postDraw() {
                        frames += "end"
                        if (frames.count { it == "end" } == 6) done.countDown()
                    }
                }
                world.layers.register(OpaqueLayer, null, { frames += "world" })
                context.renderer.register(world)
                val pipeline = RendererManager::class.java.getDeclaredField("pipeline").apply { isAccessible = true }.get(context.renderer) as RendererPipeline
                pipeline.world.rebuild()
                session.state = PlaySessionStates.SPAWNING
                session.state = PlaySessionStates.PLAYING // closed before a frame
                assertFalse(context.withoutWorld)
                frames += "open"
                session.state = PlaySessionStates.SPAWNING
                assertTrue(context.withoutWorld)
                session.load.start(WorldLoadReasons.OTHER)
                TerrainScreen.cover(context.renderer[GUIRenderer]!!, session) // open already: no other frame without the world
            }
            assertTrue(done.await(20, TimeUnit.SECONDS))
            assertEquals(synchronized(frames) { frames.take(6) }, listOf("open", "end", "world", "end", "world", "end"))
            assertFalse(context.withoutWorld)
        } finally {
            client.stop()
        }
    }

    /** A session in reconfiguration (or before its level is created) draws only the GUI, also without a terrain screen. */
    @Test(timeOut = 30_000)
    fun `a session without a loaded level draws no world`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            val context = client.context
            val frames = Collections.synchronizedList(ArrayList<String>())
            runOnRenderThread(context) {
                val world = object : WorldRenderer {
                    override val context = context
                    override val framebuffer get() = null
                    override val layers = LayerSettings()
                    override fun registerLayers() = Unit
                    override fun postDraw() = Unit
                }
                world.layers.register(OpaqueLayer, null, { frames += "world" })
                context.renderer.register(world)
                val pipeline = RendererManager::class.java.getDeclaredField("pipeline").apply { isAccessible = true }.get(context.renderer) as RendererPipeline
                pipeline.world.rebuild()
                session.world.loaded = false
                context.withoutWorld = false
            }
            awaitFrames(context, 3)
            assertTrue(frames.isEmpty(), frames.toString())
            runOnRenderThread(context) { session.world.loaded = true }
            awaitFrames(context, 2)
            assertTrue("world" in frames, frames.toString())
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `closeInPortal keeps a chat preserved by the terrain screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            runOnRenderThread(client.context) { ChatElement.open(renderer, "portal chat") }
            val chat = gui.elementOrder.single() as LayoutedGUIElement<*>
            assertTrue(chat.layout is ChatElement)

            runOnRenderThread(client.context) { session.state = PlaySessionStates.SPAWNING }
            val terrain = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as? TerrainScreen
            assertNotNull(terrain)
            assertEquals(chat.state, ElementStates.HIDDEN)

            runOnRenderThread(client.context) { gui.closeInPortal() }
            assertEquals(chat.state, ElementStates.HIDDEN)

            runOnRenderThread(client.context) {
                session.state = PlaySessionStates.PLAYING
                terrain!!.tick()
            }
            assertSame(gui.elementOrder.single(), chat)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `escape pauses an unpublished singleplayer world and focus loss shows the full menu`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        val session = createPlaySession()
        val manager = SingleplayerManager::class.java.allocate()
        SingleplayerSessions.attach(session, manager)
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(session)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            TickTimer.GAME.paused = false

            runOnRenderThread(context) { gui.pause() }
            awaitFrames(context)
            assertTrue(TickTimer.GAME.paused)
            assertTrue(context.paused)
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout.let { it is PauseMenu && it.showMenu })
            runOnRenderThread(context) { gui.pop() }
            awaitFrames(context)
            assertFalse(TickTimer.GAME.paused)
            assertFalse(context.paused)

            runOnRenderThread(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS))
            }
            awaitFrames(context)
            val paused = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as PauseMenu
            assertFalse(paused.showMenu)
            assertTrue(TickTimer.GAME.paused)
            runOnRenderThread(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
                gui.pop()
            }
            awaitFrames(context)
            assertFalse(TickTimer.GAME.paused)

            runOnRenderThread(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS))
                gui.pauseRequest()
            }
            awaitFrames(context)
            val full = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as PauseMenu
            assertTrue(full.showMenu)
            assertTrue(TickTimer.GAME.paused)
            runOnRenderThread(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
                gui.pop()
            }
            awaitFrames(context)
            assertFalse(TickTimer.GAME.paused)
        } finally {
            SingleplayerSessions.detach(session)
            TickTimer.GAME.paused = false
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `F3 and Escape closing an ordinary screen is not a debug action`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val context = client.context
            val renderer = context.renderer[GUIRenderer]!!
            runOnRenderThread(context) {
                renderer.gui.push(TestScreen(renderer))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS))
            }
            awaitFrames(context)
            assertTrue(renderer.gui.elementOrder.isEmpty())
            assertFalse(context.input.debugModifierUsed)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `respawning releases a toggled sneak`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false; controls.toggle.sneak = true })
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            session::util.forceSet(SessionUtil(session))
            client.enterPlay(session)
            val context = client.context
            runOnRenderThread(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE))
            }
            assertTrue(BindingsManager.SNEAK in context.input.bindings)
            session.util.respawn()
            val timeout = TimeSource.Monotonic.markNow() + 20.seconds
            while (BindingsManager.SNEAK in context.input.bindings && !timeout.hasPassedNow()) Thread.sleep(20)
            assertFalse(BindingsManager.SNEAK in context.input.bindings)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `the smooth camera stays on in the next world`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val smooth = libreblock("smooth_camera")
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false; controls.bindings[smooth] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F7)) })
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val tap = { runOnRenderThread(context) {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F7, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F7, KeyChangeTypes.RELEASE))
            } }
            client.enterPlay(createPlaySession())
            tap()
            assertTrue(context.input.smoothCamera)
            client.leavePlay()
            client.enterPlay(createPlaySession())
            assertTrue(context.input.smoothCamera)
            tap()
            assertFalse(context.input.smoothCamera)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `the game mode switcher cycles with the bound switch key`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false; controls.bindings[GameModeSwitcherScreen.SWITCH] = KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_F7)) })
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val context = client.context
            val renderer = context.renderer[GUIRenderer]!!
            val switcher = GameModeSwitcherScreen(renderer)
            runOnRenderThread(context) { renderer.gui.push(switcher) }
            val initial = switcher.selected
            runOnRenderThread(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F4, KeyChangeTypes.PRESS)) }
            assertEquals(switcher.selected, initial)
            runOnRenderThread(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F7, KeyChangeTypes.PRESS)) }
            assertEquals(switcher.selected, GameModeSwitcherScreen.nextMode(initial))
            runOnRenderThread(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F7, KeyChangeTypes.REPEAT)) }
            assertEquals(switcher.selected, GameModeSwitcherScreen.nextMode(GameModeSwitcherScreen.nextMode(initial)))
            runOnRenderThread(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F7, KeyChangeTypes.RELEASE)) }
            assertEquals(switcher.selected, GameModeSwitcherScreen.nextMode(GameModeSwitcherScreen.nextMode(initial)))
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `releasing F3 before F4 applies the game mode and closes the switcher`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            session.player.permissionLevel = GameModeSwitcherScreen.GAME_MASTER
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            val key = { code: KeyCodes, change: KeyChangeTypes -> runOnRenderThread(context) { context.events.fire(KeyInputEvent(context, code, change)) } }
            key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
            val switcher = (gui.elementOrder.single() as LayoutedGUIElement<*>).layout as GameModeSwitcherScreen
            assertNotSame(switcher.selected, session.player.localGamemode)
            key(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            assertTrue(gui.elementOrder.isEmpty())
            val sent = generateSequence { (session.connection as TestNetwork).take() }.filterIsInstance<ChangeGameModeC2SP>().map { it.gameMode }
            assertEquals(sent.toList(), listOf(switcher.selected))
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `Escape closes the game mode switcher without a mode change or a pause`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            session.player.permissionLevel = GameModeSwitcherScreen.GAME_MASTER
            var toggles = 0
            context.input.onDebugOverlayToggle = { toggles++ }
            fun key(key: KeyCodes, change: KeyChangeTypes) = runOnRenderThread(context) { context.events.fire(KeyInputEvent(context, key, change)) }
            fun top() = (gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout

            session.packets()
            key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
            assertTrue(top() is GameModeSwitcherScreen)
            key(KeyCodes.KEY_F4, KeyChangeTypes.RELEASE)
            key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
            assertTrue(gui.elementOrder.isEmpty())
            key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE)
            key(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            assertTrue(gui.elementOrder.isEmpty())
            assertEquals(toggles, 0)
            assertTrue(session.packets().none { it is ChangeGameModeC2SP })

            key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_F4, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
            assertTrue(gui.elementOrder.isEmpty())
            key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.REPEAT)
            assertTrue(top() is PauseMenu)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `a held Escape closes one screen per repeat, then pauses and resumes by turns`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val context = client.context
            val renderer = context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            fun escape(change: KeyChangeTypes): Any? {
                runOnRenderThread(context) { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_ESCAPE, change)) }
                return (gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout
            }
            val lower = TestScreen(renderer)
            var answers = 0
            runOnRenderThread(context) {
                gui.push(lower)
                gui.push(URLConfirmationDialog(renderer, "https://example.org") { answers++ })
                gui.push(TestScreen(renderer))
            }

            assertTrue(escape(KeyChangeTypes.PRESS) is URLConfirmationDialog)
            assertSame(escape(KeyChangeTypes.REPEAT), lower)
            assertEquals(answers, 1)
            assertNull(escape(KeyChangeTypes.REPEAT))
            repeat(2) {
                assertTrue(escape(KeyChangeTypes.REPEAT) is PauseMenu)
                assertNull(escape(KeyChangeTypes.REPEAT))
            }
            assertNull(escape(KeyChangeTypes.RELEASE))
        } finally {
            client.stop()
        }
    }

    /** A screen opened over another draws that screen below its own stratum. */
    @Test(timeOut = 30_000)
    fun `a background screen is drawn below the screen on top`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(createPlaySession())
            val context = client.context
            val renderer = context.renderer[GUIRenderer]!!
            val behind = TestScreen(renderer)
            runOnRenderThread(context) {
                renderer.gui.push(behind)
                renderer.gui.push(OverScreen(renderer, behind))
            }
            awaitFrames(context)
            val renders = behind.renders
            awaitFrames(context, 2)
            assertTrue(behind.renders > renders)
        } finally {
            client.stop()
        }
    }

    private class QuadCounter : GuiVertexConsumer {
        var quads = 0
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
            quads++
        }

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads++
        }

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            quads++
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads++
        }
    }

    private fun quads(screen: Screen) = QuadCounter().also { screen.forceRender(Vec2f.EMPTY, it, null) }.quads

    private class OverScreen(guiRenderer: GUIRenderer, override val backgroundScreen: Screen) : Menu(guiRenderer)

    private class TestScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer) {
        var handlerOnOpen: Any? = null
        var renders = 0

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            renders++
            super.forceRender(offset, consumer, options)
        }

        init {
            this += ButtonElement(guiRenderer, "Test") {}
        }

        override fun onOpen() {
            handlerOnOpen = context.input.handler.handler
            super.onOpen()
        }
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        return session
    }

    private fun runOnRenderThread(context: RenderContext, action: () -> Unit) {
        val latch = SimpleLatch(1)
        context.queue += {
            try {
                action()
            } finally {
                latch.dec()
            }
        }
        latch.await()
    }

    private fun awaitFrames(context: RenderContext, frames: Int = 1) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    /** Capturing the pointer in between warps it, and that movement would count as mouse input and drop the keyboard focus. */
    fun `a screen replacing another one keeps the pointer released`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            val modes = ArrayList<CursorModes>()
            runOnRenderThread(client.context) {
                val window = client.context.window as DummyWindow
                window.onCursorMode = { modes += it }
                gui.open(TitleScreen)
                gui.open(OptionsMenu)
                gui.pop()
                window.onCursorMode = {}
            }
            assertEquals(modes, emptyList<CursorModes>())
            assertTrue((gui.elementOrder.single() as LayoutedGUIElement<*>).layout is TitleScreen)
            assertNotNull(client.context.input.handler.handler)
        } finally {
            client.stop()
        }
    }
}
