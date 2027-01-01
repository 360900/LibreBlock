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

package org.libreblock.client

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.CrashReport
import org.libreblock.client.crash.ReportedException
import org.libreblock.client.notifications.PeriodicNotifications
import org.libreblock.client.resourcepack.PackService
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.SmithingMenu
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.ExperienceCondition
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.dimension.Dimension
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.chunk.update.AbstractWorldUpdate
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.font.renderer.component.DummyComponentConsumer
import org.libreblock.gui.rendering.frame.LostFocusPause
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.framebuffer.world.overlay.Overlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.SmithingScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.reload.ResourceReloadManager.ReloadReason
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayLayout
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.util.ScreenshotTaker
import org.libreblock.modding.event.events.PlayerDeathEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.NettyClient
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.play.entity.player.ClientActionC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.RespawnS2CP
import org.libreblock.protocol.packets.s2c.play.entity.player.HealthS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.recipes.book.RecipeBookTypes
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerState
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.terminal.RunConfiguration
import org.libreblock.test.ITUtil.allocate
import de.bixilon.kutil.latch.AbstractLatch
import java.io.FileNotFoundException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.ref.WeakReference
import java.nio.file.Files
import java.util.Collections
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

@Test(groups = ["rendering"])
class ClientLifecycleTest {

    fun `closing the window disconnects before closing the screen and releases client assets`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            client.notifications.reload(listOf(PeriodicNotifications.Notification(1, 1, "test", "test")))
            assertTrue(client.notifications.running)
            val context = client.context
            val session = createPlaySession()
            client.enterPlay(session)
            val closed = mutableListOf<PlaySessionStates>()
            context.rendering.runOnRenderThread {
                val gui = context.renderer[GUIRenderer]!!
                gui.gui.push(object : Screen(gui) {
                    override fun onClose() {
                        closed += session.state
                    }
                })
                context.events.fire(WindowCloseEvent(context, window = context.window))
            }
            context.thread.join(5000)
            assertFalse(context.thread.isAlive)
            assertEquals(closed, listOf(PlaySessionStates.DISCONNECTED))
            assertEquals(client.state, ClientStates.QUITTING)
            assertNull(client.session)
            assertFalse(session.assets.loaded)
            assertFalse(client.environment.assets.loaded)
            assertFalse(client.notifications.running)
            assertTrue(PackService.ui === PackService.NOOP_UI)
        } finally {
            client.stop()
        }
    }

    fun `an undersized startup target returns to windowed mode at its pixel size`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val context = client.context
        val window = context.window as DummyWindow
        window.fullscreenPixels = Vec2i(1200, 900)
        context::system.forceSet(object : RenderSystem by context.system {
            override val maxTextureSize = 1024
        })
        window.fullscreen = true
        try {
            client.start(audio = false, assets = false)
            assertFalse(window.fullscreen)
            assertEquals(window.size, Vec2i(1024, 900))
            assertTrue(window.lastError?.contains("1200×900") == true)
        } finally {
            client.stop()
        }
    }

    fun `a headless display error dialog does not abort startup`() {
        val home = Files.createTempDirectory("libreblock-headless-display-error")
        try {
            val (code, output) = ClientProcessChild.run("headless-display-error", home, mapOf("java.awt.headless" to "true"))
            assertEquals(code, 0, output)
            assertTrue(output.lineSequence().any { "Could not show the error dialog" in it && "HeadlessException" in it }, output)
        } finally {
            home.toFile().deleteRecursively()
        }
    }

    fun `shutdown still saves options and server preferences and prints the log`() {
        val home = Files.createTempDirectory("libreblock-shutdown")
        try {
            val (code, output) = ClientProcessChild.run("shutdown", home)
            assertEquals(code, 0, output)
            val options = GameOptions(home.resolve(GameOptionsManager.FILE))
            assertTrue(options.load())
            assertEquals(options.maxFps.value, 60)
            val servers = ServerList(home).apply { load() }
            assertEquals(servers.visible.single().resourcePackPolicy, ServerData.ResourcePackPolicy.DISABLED)
            assertTrue(ClientProcessChild.SHUTDOWN_LOG in output, output)
        } finally {
            home.toFile().deleteRecursively()
        }
    }

    fun `an exit from outside waits until the graphics context is gone`() {
        val home = Files.createTempDirectory("libreblock-exit-while-drawing")
        try {
            val (code, output) = ClientProcessChild.run("exit-while-drawing", home)
            assertEquals(code, 0, output)
            assertTrue(ClientProcessChild.DESTROYED in output, output)
        } finally {
            home.toFile().deleteRecursively()
        }
    }

    /** The crash sequence would wait for the exit that waits for the render loop. */
    fun `a frame that fails while the process exits is no crash`() {
        val home = Files.createTempDirectory("libreblock-exit-while-frame-fails")
        try {
            val (code, output) = ClientProcessChild.run("exit-while-frame-fails", home)
            assertEquals(code, 0, output)
            assertTrue(ClientProcessChild.DESTROYED in output, output)
            assertTrue("The last frame failed" in output, output)
            assertFalse("Crash Report" in output, output)
            assertFalse("did not end within" in output, output)
        } finally {
            home.toFile().deleteRecursively()
        }
    }

    fun `attach detach and attach again`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            assertEquals(client.state, ClientStates.TITLE)

            val context = client.context
            val window = context.window
            val loop = client.loop
            assertTrue(context.window is DummyWindow)
            assertTrue(context.system is DummyRenderSystem)
            assertNull(context.session)

            val guiRenderer = context.renderer[GUIRenderer]
            assertNotNull(guiRenderer)
            assertNull(guiRenderer?.hud)
            assertTrue((guiRenderer?.gui?.elementOrder?.singleOrNull() as? LayoutedGUIElement<*>)?.layout is TitleScreen)

            awaitFrames(context, 2)
            assertSamplers(context)
            val base = Snapshot.of(context)
            val session = createPlaySession()
            var expected = base

            repeat(3) { cycle ->
                client.enterPlay(session)
                assertEquals(client.state, ClientStates.PLAYING)
                assertEquals(context.session, session)
                assertNotNull(guiRenderer?.hud)
                assertTrue(guiRenderer?.gui?.elementOrder?.isEmpty() == true)
                assertTrue(context.renderer.count() > base.renderers)
                assertTrue(context.framebuffer.count() > base.framebuffers)
                assertTrue(context.textures.static.textureCount() > base.textures)
                assertTrue(context.textures.static.arrayCount() > base.textureArrays)
                assertTrue(context.events.size > base.listeners)
                assertTrue(context.input.bindings.count() > base.bindings)
                assertTrue(context.system.shader.count() > base.shaders)
                assertTrue(context.system.textureUnits.used <= context.system.textureUnits.limit, "${context.system.textureUnits.used} texture units used")
                val resolutions = Integer.numberOfTrailingZeros(context.textures.static.maxResolution) - Integer.numberOfTrailingZeros(TextureArrayLayout.MIN_RESOLUTION) + 1
                assertTrue(context.textures.static.arrayCount() <= resolutions, "${context.textures.static.arrayCount()} static texture arrays")
                awaitFrames(context, 2)
                assertSamplers(context)

                client.leavePlay()
                assertEquals(client.state, ClientStates.TITLE)
                assertNull(context.session)
                assertNull(guiRenderer?.hud)
                assertTrue((guiRenderer?.gui?.elementOrder?.singleOrNull() as? LayoutedGUIElement<*>)?.layout is TitleScreen)
                awaitFrames(context, 2)
                assertSamplers(context)
                val current = Snapshot.of(context)
                if (cycle == 0) {
                    assertEquals(current.copy(shaders = base.shaders), base)
                    expected = current
                } else {
                    assertEquals(current, expected)
                }
                assertTrue(context.window === window)
                assertTrue(client.loop === loop)
            }
        } finally {
            client.stop()
        }
    }

    fun `the light texture is updated before the frame is drawn`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            client.enterPlay(createPlaySession())
            val light = context.environment.profiles.rendering.light
            val drawn = CompletableFuture<Float>()
            context.rendering.runOnRenderThread {
                context.renderer.register(object : Renderer {
                    override val context get() = client.context
                    override val framebuffer = null
                    override fun prePrepareDraw() {
                        drawn.complete(context.light.map.buffer.color(0, 0)[0])
                    }
                })
                context.light.map.buffer[0, 0] = Vec3f(0.0f)
                light.fullbright = !light.fullbright
                light.fullbright = true
            }
            assertEquals(drawn.get(30, SECONDS), 1.0f)
        } finally {
            client.stop()
        }
    }

    fun `frame samples survive a disconnect while tick ping and bandwidth logs clear`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val first = createPlaySession()
            client.enterPlay(first)
            awaitFrames(context, 2)
            first.debugSamples.ticks += longArrayOf(1L, 2L, 3L, 4L)
            first.debugSamples.ping += 25L
            first.debugSamples.bandwidth += 128L
            awaitFrames(context, 2)
            val before = first.debugSamples.frames.toList()
            assertTrue(before.isNotEmpty())
            client.leavePlay()
            assertEquals(first.debugSamples.ticks.size, 0)
            assertEquals(first.debugSamples.ping.size, 0)
            assertEquals(first.debugSamples.bandwidth.size, 0)
            assertTrue(before.last() in first.debugSamples.frames.toList())
            awaitFrames(context, 2)
            val second = createPlaySession()
            client.enterPlay(second)
            assertTrue(second.debugSamples.frames === context.debugSamples.frames)
            assertTrue(before.last() in second.debugSamples.frames.toList())
            awaitFrames(context, 2)
            assertTrue(second.debugSamples.frames.size >= before.size)
            assertEquals(second.debugSamples.ticks.size, 0)
            assertEquals(second.debugSamples.ping.size, 0)
            assertEquals(second.debugSamples.bandwidth.size, 0)
        } finally {
            client.stop()
        }
    }

    /** The death screen opens on the tick after the death. */
    private fun awaitDeathScreen(context: RenderContext): RespawnMenu {
        val start = TimeSource.Monotonic.markNow()
        while (true) {
            var menu: RespawnMenu? = null
            context.rendering.runOnRenderThread {
                menu = (context.renderer[GUIRenderer]!!.gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? RespawnMenu
            }
            menu?.let { return it }
            check(start.elapsedNow() < 10.seconds) { "No death screen" }
            Thread.sleep(10)
        }
    }

    fun `death opens the respawn screen in a session attached after the title`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            val session = createPlaySession()
            session.state = PlaySessionStates.PLAYING
            client.enterPlay(session)

            val out = PlayOutByteBuffer(session)
            out.writeFloat(-2.0f)
            out.writeVarInt(20)
            out.writeFloat(5.0f)
            HealthS2CP(PlayInByteBuffer(out.toArray(), session)).handle(session)
            assertEquals(session.state, PlaySessionStates.DEAD)

            val menu = awaitDeathScreen(context)

            context.rendering.runOnRenderThread { menu.respawn() }
            assertTrue(menu.respawnButton.disabled)
            val network = session.connection as TestNetwork
            val sent = generateSequence { network.take() }.filterIsInstance<ClientActionC2SP>().map { it.action }.toList()
            assertEquals(sent, listOf(ClientActionC2SP.ClientActions.PERFORM_RESPAWN))

            context.rendering.runOnRenderThread { session.state = PlaySessionStates.SPAWNING }
            assertTrue(gui.elementOrder.none { (it as? LayoutedGUIElement<*>)?.layout is RespawnMenu })
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `container and respawn menu work after a second respawn`() {
        LibreBlockSIT.setup(); LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            val dimension = DimensionProperties(minY = -64, height = 384)
            session.registries.dimension.add(0, Dimension(minecraft("overworld"), dimension))
            session.world.dimension = dimension; session.world.name = minecraft("overworld")
            client.enterPlay(session)
            val context = client.context; val gui = context.renderer[GUIRenderer]!!.gui
            val world = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"
            fun respawn() = PlayPacketTestUtil.read(session, "00 $world 00 00 00 00 00 3F 00", ::RespawnS2CP).handle(session)
            repeat(2) {
                context.rendering.runOnRenderThread { respawn() }; awaitFrames(context, 2)
                context.rendering.runOnRenderThread { session.state = PlaySessionStates.PLAYING }; awaitFrames(context, 1)
            }
            context.rendering.runOnRenderThread { session.player.items.opened = session.player.items.inventory }; awaitFrames(context, 2)
            context.rendering.runOnRenderThread { assertTrue(gui.screens.any { it is ContainerScreen<*> }, "no container screen after the second respawn") }
            context.rendering.runOnRenderThread { session.player.items.opened = null; session.player.healthCondition = HealthCondition(hp = 0.0f) }; awaitFrames(context, 2)
            context.rendering.runOnRenderThread { assertTrue(gui.screens.any { it is RespawnMenu }, "no respawn menu after the second respawn") }
            context.rendering.runOnRenderThread { respawn() }; awaitFrames(context, 2)
            context.rendering.runOnRenderThread { assertTrue(gui.screens.none { it is RespawnMenu }, "respawn menu stays after respawning") }
        } finally { client.stop() }
    }

    @Test(timeOut = 30_000)
    fun `disconnect with a container open draws a frame`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val gui = guiRenderer.gui
            val session = createPlaySession()
            client.enterPlay(session)
            val chest = ContainerTestUtil.createChest(session, id = 3)
            val stack = ItemStack(session.registries.item[minecraft("paper")]!!)
            val previousModel = stack.item.model
            val model = RecordingItemModel()
            try {
                context.rendering.runOnRenderThread {
                    stack.item.model = model
                    chest.setItem(0, stack)
                    ContainerGUIManager.setContainer(guiRenderer, chest)
                }
                awaitFrames(context, 2)
                context.rendering.runOnRenderThread { assertTrue(gui.screens.any { it is ContainerScreen<*> }, "no container screen before the disconnect") }
                assertTrue(model.rendered, "container item was not drawn before the disconnect")

                client.leavePlay(title = false)
                model.rendered = false
                awaitFrames(context, 2)
                assertNull(context.session)
                context.rendering.runOnRenderThread { assertTrue(gui.screens.any { it is ContainerScreen<*> }, "no container screen after the disconnect") }
                assertTrue(model.rendered, "container item was not drawn after the disconnect")
                client.leavePlay()
                awaitFrames(context, 1)
                context.rendering.runOnRenderThread { assertTrue(gui.screens.single() is TitleScreen, gui.screens.toString()) }
            } finally {
                stack.item.model = previousModel
            }
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `smithing screen left open draws a frame after leaving play`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val gui = guiRenderer.gui
            val session = createPlaySession()
            client.enterPlay(session)
            val menu = SmithingMenu(session, ContainerTestUtil.menuType("smithing"), null, 7)
            menu.setItem(3, ItemStack(session.registries.item[minecraft("diamond_chestplate")]!!))
            context.rendering.runOnRenderThread {
                ContainerGUIManager.setContainer(guiRenderer, menu)
            }
            awaitFrames(context, 2)
            var screen: SmithingScreen? = null
            var previewQuads = 0
            context.rendering.runOnRenderThread {
                val active = gui.screens.filterIsInstance<SmithingScreen>().single()
                screen = active
                val portrait = ContainerScreen::class.java.getDeclaredField("portrait").apply { isAccessible = true }.get(active) as? EntityPortrait
                assertNotNull(portrait, "no smithing preview before leaving play")
                previewQuads = portrait!!.quads(EntityPortrait.Pose(210.0f, 0.0f, 25.0f)).size
            }
            assertTrue(previewQuads > 0, "the smithing preview drew no quads before leaving play")

            client.leavePlay(title = false)
            awaitFrames(context, 2)
            assertNull(context.session)
            assertNull(context.cameraOrNull)
            context.rendering.runOnRenderThread { assertTrue(gui.screens.any { it is SmithingScreen }, "no smithing screen after leaving play") }

            val next = createPlaySession()
            val attaching = CompletableFuture.runAsync { client.enterPlay(next) }
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (context.preparing !== next || context.renderer[EntitiesRenderer] == null) {
                check(!timeout.hasPassedNow()) { "Timed out waiting for the next session to prepare" }
                Thread.sleep(5)
            }
            context.rendering.runOnRenderThread {
                val active = screen!!
                val cache = GuiMeshCache(context, guiRenderer.halfSize)
                active.forceRender(Vec2f.EMPTY, cache, null)
            }
            attaching.get(30, SECONDS)
            awaitFrames(context, 2)
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `hovering a container slot draws its tooltip after leaving play`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            val gui = guiRenderer.gui
            val session = createPlaySession()
            val inventory = session.player.items.inventory
            val paper = ItemStack(session.registries.item[minecraft("paper")]!!)
            val bundle = ItemStack(session.registries.item[minecraft("bundle")]!!, components = ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to listOf(paper))))
            val previousPaperModel = paper.item.model
            val previousBundleModel = bundle.item.model
            val paperModel = RecordingItemModel()
            try {
                client.enterPlay(session)
                context.rendering.runOnRenderThread {
                    paper.item.model = paperModel
                    bundle.item.model = RecordingItemModel()
                    session.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
                    inventory.setItem(36, bundle)
                    session.player.items.opened = inventory
                }
                awaitFrames(context, 2)
                var screen: ContainerScreen<*>? = null
                context.rendering.runOnRenderThread {
                    screen = gui.screens.filterIsInstance<ContainerScreen<*>>().single()
                }
                assertNotNull(screen)

                client.leavePlay(title = false)
                awaitFrames(context, 1)
                paperModel.rendered = false
                context.rendering.runOnRenderThread {
                    val active = screen!!
                    val slot = active.container.slots.single { it.stack === bundle }
                    val position = Vec2f((active.left + slot.x + 8).toFloat(), (active.top + slot.y + 8).toFloat())
                    active.onMouseMove(position, position)
                }
                awaitFrames(context, 2)
                assertNull(context.session)
                context.rendering.runOnRenderThread { assertEquals(screen!!.hoveredSlot?.stack, bundle) }
                assertTrue(paperModel.rendered, "the bundle tooltip preview was not drawn after the disconnect")
            } finally {
                paper.item.model = previousPaperModel
                bundle.item.model = previousBundleModel
            }
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `item tooltip popper draws chat hover tooltip without a session`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)
            assertNull(context.session)

            val item = object : Item(minecraft("paper")) {
                init {
                    defaults = mapOf("minecraft:item_name" to mapOf("translate" to "item.minecraft.paper"))
                }
            }
            val stack = ItemStack(item, components = ItemComponents(added = mapOf(minecraft("custom_name") to "Chat Hover")))
            context.rendering.runOnRenderThread {
                val popper = ItemInfoPopper(guiRenderer, Vec2f(20.0f, 30.0f), stack, wrap = false)
                val sprites = Popper::class.java.getDeclaredMethod("getTooltipSprites").apply { isAccessible = true }.invoke(popper)
                assertEquals(sprites, Popper.DEFAULT_SPRITES)
                assertTrue(popper.size.x > 0.0f, "the item tooltip had no content")

                val consumer = DummyComponentConsumer()
                popper.forceRender(Vec2f.EMPTY, consumer, null)
                assertTrue(consumer.quads.isNotEmpty(), "the item tooltip text was not drawn")
            }
        } finally {
            client.stop()
        }
    }

    @Test(timeOut = 30_000)
    fun `raw item element draws and decorates without a session`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val guiRenderer = context.renderer[GUIRenderer]!!
            awaitFrames(context, 2)
            assertNull(context.session)

            val item = object : Item(minecraft("paper")) {}
            val model = RecordingItemModel()
            item.model = model
            val stack = ItemStack(
                item,
                count = 3,
                components = ItemComponents(
                    added = mapOf(
                        minecraft("max_damage") to 10,
                        minecraft("damage") to 4,
                    ),
                ),
            )
            context.rendering.runOnRenderThread {
                val element = RawItemElement(guiRenderer, stack = stack, parent = null)
                val consumer = DummyComponentConsumer()
                element.forceRender(Vec2f.EMPTY, consumer, null)
                assertTrue(model.rendered, "the item model was not drawn")
                assertTrue(consumer.quads.isNotEmpty(), "the item decorations were not drawn")

                val cooldown = RawItemElement::class.java.getDeclaredField("cooldown").apply { isAccessible = true }.getFloat(element)
                assertEquals(cooldown, 0.0f)

                val decorations = DummyComponentConsumer()
                element.renderDecorations(Vec2f.EMPTY, decorations, null)
                assertTrue(decorations.quads.isNotEmpty(), "the item decorations were not drawn directly")
            }
        } finally {
            client.stop()
        }
    }

    private class RecordingItemModel : ItemRender {
        @Volatile
        var rendered = false

        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
            rendered = true
        }

        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Unit
    }

    /** The death screen prints the player metadata score, not the experience total. */
    fun `death screen shows the player metadata score`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            val session = createPlaySession()
            session.state = PlaySessionStates.PLAYING
            client.enterPlay(session)

            EntityDataLayout.load(session.registries.parent!!)
            session.player.data[18] = 1234
            session.player.experienceCondition = ExperienceCondition(total = 7)
            assertEquals(session.player.score, 1234)

            val out = PlayOutByteBuffer(session)
            out.writeFloat(-2.0f)
            out.writeVarInt(20)
            out.writeFloat(5.0f)
            HealthS2CP(PlayInByteBuffer(out.toArray(), session)).handle(session)

            val menu = awaitDeathScreen(context)
            var rendered: String? = null
            context.rendering.runOnRenderThread { rendered = menu.scoreText().message }
            assertEquals(rendered, "Score: 1234")
        } finally {
            client.stop()
        }
    }

    fun `f3 toggles the debug overlay on release alone`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val session = createPlaySession()
            client.enterPlay(session)
            val debug = context.debug
            assertFalse(debug.overlayVisible)

            context.rendering.runOnRenderThread {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS))
                assertFalse(debug.overlayVisible)
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
                assertTrue(debug.overlayVisible)

                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_G, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_G, KeyChangeTypes.RELEASE))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
                assertTrue(debug.overlayVisible)

                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.PRESS))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F3, KeyChangeTypes.RELEASE))
                assertFalse(debug.overlayVisible)
            }
        } finally {
            client.stop()
        }
    }

    fun `screenshot reads the full main target and waits for the gpu fence before saving`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val home = RunConfiguration.home
        val dir = Files.createTempDirectory("libreblock-screenshot")
        RunConfiguration.home = dir
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val size = Vec2i(4, 4)
            var fenceReady = false
            var takes = 0
            val base = context.system
            val system = object : RenderSystem by base {
                override fun readPixels(start: Vec2i, size: Vec2i) = error("synchronous read")
                override fun readPixelsAsync(start: Vec2i, size: Vec2i) = error("screenshot read the bound framebuffer")
                override fun readColorAsync(source: Framebuffer): RenderSystem.Readback {
                    assertTrue(source === context.framebuffer.main)
                    assertEquals(source.size, size)
                    return object : RenderSystem.Readback {
                        override val ready get() = fenceReady
                        override fun take() = RGBA8Buffer(size).also { takes++ }
                    }
                }
            }
            context.rendering.runOnRenderThread {
                context::system.forceSet(system)
                val window = context.window
                context::window.forceSet(object : Window by window {
                    override val framebufferSize = size
                })
                window.size = Vec2i(2, 2)
                context.framebuffer.update()
                context.framebuffer.gui.bind()
                context.screenshotTaker.takeScreenshot()
            }
            assertTrue(Files.list(dir).use { it.count() } == 0L)
            context.rendering.runOnRenderThread { context.screenshotTaker.poll() }
            assertEquals(0, takes)
            context.rendering.runOnRenderThread { fenceReady = true; context.screenshotTaker.poll() }
            assertEquals(1, takes)
            val screenshots = dir.resolve("screenshots")
            val deadline = System.nanoTime() + 5_000_000_000L
            while ((!Files.isDirectory(screenshots) || !Files.list(screenshots).use { it.findAny().isPresent }) && System.nanoTime() < deadline) Thread.sleep(10)
            assertTrue(Files.list(screenshots).use { it.findAny().isPresent })
        } finally {
            RunConfiguration.home = home
            client.stop()
            dir.toFile().deleteRecursively()
        }
    }

    fun `pending screenshot readback is cancelled when the screenshot is cancelled and when the window closes`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var cancelled = 0
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val size = Vec2i(2, 2)
            var taken = 0
            val readback = object : RenderSystem.Readback {
                override val ready = false
                override fun take(): TextureBuffer {
                    taken++
                    error("readback is not ready")
                }
                override fun cancel() { cancelled++ }
            }
            val base = context.system
            val system = object : RenderSystem by base {
                override fun readColorAsync(source: Framebuffer) = readback
            }
            context.rendering.runOnRenderThread {
                context::system.forceSet(system)
                context.window.size = size
                context.screenshotTaker.takeScreenshot()
            }
            context.rendering.runOnRenderThread { context.screenshotTaker.cancel() }
            assertEquals(1, cancelled)
            assertEquals(0, taken)
            context.rendering.runOnRenderThread { context.screenshotTaker.takeScreenshot() }
            assertEquals(1, cancelled)
        } finally {
            client.stop()
        }
        assertEquals(2, cancelled)
    }

    /** The world thumbnail reads the main render target after the world is drawn, before the gui. */
    fun `world thumbnail is read before post effects and the gui`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val dir = Files.createTempDirectory("libreblock-thumbnail")
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val session = createPlaySession()
            session.world.loaded = true
            client.enterPlay(session)
            val events = mutableListOf<String>()
            val manager = context.framebuffer
            fun overlay(name: String) = object : Overlay {
                override val render get() = true
                override fun draw() { events += name }
            }
            fun Framebuffer.recording(name: String) = object : Framebuffer by this {
                override fun bindTexture() {
                    events += name
                    this@recording.bindTexture()
                }
            }
            context.rendering.runOnRenderThread {
                val base = context.system
                val world = manager.world.framebuffer
                val gui = manager.gui.framebuffer
                try {
                    context::system.forceSet(object : RenderSystem by base {
                        override fun readPixelsAsync(start: Vec2i, size: Vec2i) = object : RenderSystem.Readback {
                            override val ready = false
                            override fun take() = error("not ready")
                        }.also { events += "read" }
                    })
                    manager.world.framebuffer = world.recording("world")
                    manager.gui.framebuffer = gui.recording("gui")
                    val overlays = WorldFramebuffer::class.java.getDeclaredField("overlay").apply { isAccessible = true }.get(manager.world)
                    @Suppress("UNCHECKED_CAST")
                    fun add(field: String, overlay: Overlay) = (OverlayManager::class.java.getDeclaredField(field).apply { isAccessible = true }.get(overlays) as MutableCollection<Overlay>).add(overlay)
                    overlay("hud overlay").let { add("overlays", it) }
                    overlay("world overlay").let { add("overlays", it); add("world", it) }
                    ScreenshotTaker::class.java.getDeclaredField("thumbnail").apply { isAccessible = true }.set(context.screenshotTaker, dir.resolve("icon.png").toFile())
                    manager.draw()
                    assertEquals(events, listOf("world overlay", "read", "hud overlay", "world", "gui"))
                } finally {
                    context.screenshotTaker.cancel()
                    manager.world.framebuffer = world
                    manager.gui.framebuffer = gui
                    context::system.forceSet(base)
                }
            }
        } finally {
            client.stop()
            dir.toFile().deleteRecursively()
        }
    }

    fun `a world icon deleted after it was found is not taken again in the session`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val dir = Files.createTempDirectory("libreblock-thumbnail")
        val session = createPlaySession()
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            client.enterPlay(session)
            val store = WorldStore(dir)
            val world = SingleplayerWorld(directory = "Copied", directSave = true)
            val manager = SingleplayerManager(store)
            SingleplayerManager::class.java.getDeclaredField("world").apply { isAccessible = true }.set(manager, world)
            val server = Files.createDirectories(store.serverDirectory(world))
            SingleplayerManager::class.java.getDeclaredField("directory").apply { isAccessible = true }.set(manager, server)
            SingleplayerManager::class.java.getDeclaredMethod("setState", SingleplayerState::class.java).apply { isAccessible = true }.invoke(manager, SingleplayerState.RUNNING)
            SingleplayerSessions.attach(session, manager)
            val icon = store.saveFolder(world).resolve(ScreenshotTaker.ICON_FILE)
            Files.write(icon, byteArrayOf(1))
            val done = ScreenshotTaker::class.java.getDeclaredField("thumbnailDone").apply { isAccessible = true }
            context.rendering.runOnRenderThread {
                val now = System.currentTimeMillis() + 60_000L
                context.screenshotTaker.tickThumbnail(now)
                assertTrue(done.getBoolean(context.screenshotTaker))
                assertFalse(Files.exists(server.resolve("world")))
                Files.delete(icon)
                session.world.name = minecraft("the_nether")
                context.screenshotTaker.tickThumbnail(now + 60_000L)
                assertTrue(done.getBoolean(context.screenshotTaker))
            }
        } finally {
            SingleplayerSessions.detach(session)
            client.stop()
            dir.toFile().deleteRecursively()
        }
    }

    fun `minimized frames run the queue and reload without presenting or losing the title`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val enabled = GameOptionsManager.enabled
        val options = GameOptionsManager.options
        val maxFps = options.maxFps.value
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val window = context.window as DummyWindow
            awaitFrames(context, 1)
            val title = window.title.substringBefore(" | FPS:")
            var presented = 0
            var frames = 0L
            var ticks = 0L
            lateinit var reload: CompletableFuture<Unit>
            context.rendering.runOnRenderThread {
                options.maxFps.set(260)
                GameOptionsManager.enabled = true
                window.focused = false
                window.iconified = true
                presented = window.presentedFrames
                frames = context.renderStats.totalFrames
                ticks = ClientCrashes.ticks
                reload = context.reloadManager.requestReload(ReloadReason.INITIAL)
            }
            repeat(5) { awaitLoopStep(context) }
            reload.get(30, SECONDS)
            assertEquals(context.state, RenderingStates.BACKGROUND)
            assertEquals(window.title.substringBefore(" | FPS:"), title)
            assertEquals(context.framerateLimit, 10)
            assertEquals(window.presentedFrames, presented)
            assertTrue(context.renderStats.totalFrames > frames)
            assertTrue(ClientCrashes.ticks > ticks)

            context.rendering.runOnRenderThread {
                window.iconified = false
                window.focused = true
            }
            awaitFrames(context, 2)
            assertEquals(context.state, RenderingStates.RUNNING)
            assertTrue(window.presentedFrames > presented)
        } finally {
            client.stop()
            GameOptionsManager.enabled = enabled
            options.maxFps.set(maxFps)
        }
    }

    fun `focus loss pauses a minimized singleplayer world and cancels item use`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = true })
        val session = createPlaySession()
        SingleplayerSessions.attach(session, SingleplayerManager::class.java.allocate())
        try {
            client.start(audio = false, assets = false)
            client.enterPlay(session)
            val context = client.context
            val window = context.window as DummyWindow
            val gui = context.renderer[GUIRenderer]!!.gui
            assertFalse(context.paused)
            context.rendering.runOnRenderThread {
                session.player.itemUse.start(Hands.MAIN, ItemStack(session.registries.item[minecraft("bow")]!!), 72_000)
                window.focused = false
                window.iconified = true
            }
            Thread.sleep(LostFocusPause.DELAY + 1L)
            awaitLoopStep(context)

            assertTrue(window.iconified)
            assertTrue(context.paused)
            assertTrue(TickTimer.GAME.paused)
            assertTrue((gui.screens.singleOrNull() as? PauseMenu)?.showMenu == true)
            assertFalse(session.player.itemUse.active)
        } finally {
            SingleplayerSessions.detach(session)
            client.stop()
            TickTimer.GAME.paused = false
        }
    }

    fun `a stored crash reaches the main loop while minimized`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)
            val context = client.context
            val window = context.window as DummyWindow
            val report = CrashReport("Relayed crash", IllegalStateException("background task failed"))
            val stopped = CountDownLatch(1)
            context::state.observe(this) { if (it == RenderingStates.STOPPED) stopped.countDown() }
            context.rendering.runOnRenderThread {
                window.focused = false
                window.iconified = true
                context.afterFrame += {
                    ClientCrashes.store(report)
                    context.queue += { context.state = RenderingStates.QUITTING }
                }
            }
            assertTrue(stopped.await(30, SECONDS))
            assertSame((session.error as? ReportedException)?.report, report)
        } finally {
            client.stop()
            ClientCrashes.clear()
        }
    }

    /** A client in a world: health packets through the receiver, and what is on the screen. */
    private inner class DeathRig(pauseOnLostFocus: Boolean) {
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = pauseOnLostFocus })
        val context get() = client.context
        val window get() = context.window as DummyWindow
        val gui get() = context.renderer[GUIRenderer]!!.gui
        lateinit var session: PlaySession
        private lateinit var receive: (Float) -> Unit

        fun attach() {
            session = createPlaySession()
            session.state = PlaySessionStates.PLAYING
            client.enterPlay(session)
            val connection = NetworkConnection(ServerAddress("test"), false)
            val receiver = NettyClient(connection, session).receiver
            connection.state = ProtocolStates.PLAY
            receive = {
                val out = PlayOutByteBuffer(session)
                out.writeFloat(it)
                out.writeVarInt(7)
                out.writeFloat(0.0f)
                receiver.onReceive(DefaultPackets.S2C[ProtocolStates.PLAY]!!["set_health"]!!, HealthS2CP(PlayInByteBuffer(out.toArray(), session)))
            }
        }

        fun minimize(value: Boolean) = context.rendering.runOnRenderThread {
            window.focused = !value
            window.iconified = value
        }

        fun health(value: Float) = receive(value)

        fun <T> screens(read: (List<Any?>) -> T): T {
            var result: T? = null
            context.rendering.runOnRenderThread { result = read(gui.elementOrder.map { (it as? LayoutedGUIElement<*>)?.layout ?: it }) }
            return result!!
        }

        fun await(name: String, condition: (List<Any?>) -> Boolean) {
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (!screens(condition)) {
                check(!timeout.hasPassedNow()) { "$name: screens ${screens { it }}, state ${session.state}, health ${session.player.healthCondition}, attached ${context.session === session}" }
                awaitLoopStep(context)
            }
        }

        fun awaitDeath(name: String) = await("No death screen $name") { screens -> screens.any { it is RespawnMenu } }
    }

    private fun death(pauseOnLostFocus: Boolean, test: DeathRig.() -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val rig = DeathRig(pauseOnLostFocus)
        try {
            rig.client.start(audio = false, assets = false)
            rig.test()
        } finally {
            rig.client.stop()
            TickTimer.GAME.paused = false
        }
    }

    fun `health 0 opens the death screen whatever the delays, minimized or not`() = death(pauseOnLostFocus = false) {
        for (minimized in listOf(false, true)) for (delays in listOf(0L to 0L, 0L to 700L, 700L to 0L, 60L to 60L)) {
            attach()
            Thread.sleep(delays.first)
            minimize(minimized)
            Thread.sleep(delays.second)
            health(0.0f)
            awaitDeath("minimized $minimized, delays $delays")
            client.leavePlay()
            minimize(false)
        }
    }

    fun `health 0 behind the pause screen of a lost focus opens the death screen once that closes`() = death(pauseOnLostFocus = true) {
        attach()
        minimize(true)
        await("No pause screen") { screens -> screens.firstOrNull() is PauseMenu }
        health(0.0f)
        repeat(5) { awaitLoopStep(context) }
        assertTrue(screens { screens -> screens.none { it is RespawnMenu } })
        minimize(false)
        awaitLoopStep(context)
        context.rendering.runOnRenderThread { gui.pop() }
        awaitDeath("after the pause screen")
    }

    fun `the kill packet opens the death screen in place of the pause screen while minimized`() = death(pauseOnLostFocus = true) {
        attach()
        minimize(true)
        await("No pause screen") { screens -> screens.firstOrNull() is PauseMenu }
        health(0.0f)
        session.events.fire(PlayerDeathEvent(session, TextComponent("fell")))
        awaitDeath("in place of the pause screen")
        assertTrue(screens { screens -> screens.none { it is PauseMenu } })
        assertTrue(window.iconified)
    }

    fun `a packet arriving while minimized is handled before the window is restored`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false }) // the pause screen would come first on a slow machine
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val window = context.window as DummyWindow
            val gui = context.renderer[GUIRenderer]!!.gui
            val session = createPlaySession()
            session.state = PlaySessionStates.PLAYING
            client.enterPlay(session)
            val connection = NetworkConnection(ServerAddress("test"), false)
            val receiver = NettyClient(connection, session).receiver
            connection.state = ProtocolStates.PLAY

            context.rendering.runOnRenderThread {
                window.focused = false
                window.iconified = true
            }
            awaitLoopStep(context)
            val presented = window.presentedFrames

            val out = PlayOutByteBuffer(session)
            out.writeFloat(0.0f)
            out.writeVarInt(7)
            out.writeFloat(0.0f)
            receiver.onReceive(DefaultPackets.S2C[ProtocolStates.PLAY]!!["set_health"]!!, HealthS2CP(PlayInByteBuffer(out.toArray(), session)))

            fun respawnMenu() = gui.elementOrder.any { (it as? LayoutedGUIElement<*>)?.layout is RespawnMenu }
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            var open = false
            while (!open) {
                check(!timeout.hasPassedNow()) { "No death screen while minimized: screens ${gui.elementOrder.map { (it as? LayoutedGUIElement<*>)?.layout ?: it }}, state ${session.state}, health ${session.player.healthCondition}, attached ${context.session === session}" }
                awaitLoopStep(context)
                context.rendering.runOnRenderThread { open = respawnMenu() }
            }
            assertEquals(session.state, PlaySessionStates.DEAD)
            assertEquals(session.player.healthCondition.hunger, 7)
            assertTrue(window.iconified)
            assertEquals(window.presentedFrames, presented)
        } finally {
            client.stop()
        }
    }

    private fun awaitLoopStep(context: RenderContext) {
        val ran = CountDownLatch(1)
        context.queue += { context.afterFrame += { ran.countDown() } }
        assertTrue(ran.await(30, SECONDS))
    }

    fun `every task queued before a frame runs in that frame`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val frames = Collections.synchronizedList(ArrayList<Long>())
            val done = CountDownLatch(2)
            val task = Runnable { Thread.sleep(5); frames += context.renderStats.totalFrames; done.countDown() }
            context.queue += { context.queue += task; context.queue += task }
            assertTrue(done.await(30, SECONDS))
            assertEquals(frames[0], frames[1])
        } finally {
            client.stop()
        }
    }

    fun `a screenshot result without a session is narrated`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val spoken = CopyOnWriteArrayList<String>()
            val backend = object : NarratorBackend {
                override val active = true
                override fun say(text: String, interrupt: Boolean, volume: Float) {
                    spoken += text
                }

                override fun clear() = Unit
            }
            context.rendering.runOnRenderThread {
                RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(context, Narrator(backend, { NarratorModes.SYSTEM }))
                context.window.size = Vec2i(3, 3)
                context.framebuffer.update()
                context.screenshotTaker.takeScreenshot(2)
            }
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (spoken.isEmpty() && !timeout.hasPassedNow()) Thread.sleep(20)
            awaitFrames(context, 2) // a second message would come by then
            val translator = ScreenText.loadedLanguage() ?: IntegratedLanguage.LANGUAGE
            assertEquals(spoken, listOf(ScreenshotTaker.failureMessage(translator, "Dimensions 3x3 are not divisible by downscale factor 2").plain))
        } finally {
            client.stop()
        }
    }

    fun `every frame snapshots the effective framerate limit for the debug overlay`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        val previous = GameOptionsManager.options
        val file = Files.createTempFile("libreblock-options", ".txt")
        val options = GameOptions(file).apply {
            maxFps.set(20)
            inactivityFpsLimit.set("minimized")
        }
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            GameOptionsManager.attach(profiles, options)
            GameOptionsManager.enabled = true
            context.framerateLimit = 30
            awaitFrames(context, 2)
            assertEquals(context.framerateLimit, OptionsSpec.MENU_FPS)

            val gui = context.renderer[GUIRenderer]!!
            context.rendering.runOnRenderThread { gui.gui.clear(); gui.showReload(false, { false }) }
            awaitFrames(context, 2)
            assertEquals(context.framerateLimit, OptionsSpec.MENU_FPS)
            context.rendering.runOnRenderThread { gui.hideReload() }
            awaitFrames(context, 2)
            assertEquals(context.framerateLimit, 20)

            val session = createPlaySession()
            client.enterPlay(session)
            context.rendering.runOnRenderThread { context.renderer[GUIRenderer]!!.gui.open(TitleScreen) }
            awaitFrames(context, 2)
            assertEquals(context.framerateLimit, OptionsSpec.MENU_FPS)
            session.world.loaded = true
            awaitFrames(context, 2)
            assertEquals(context.framerateLimit, 20)
        } finally {
            GameOptionsManager.enabled = false
            GameOptionsManager.attach(profiles, previous)
            client.stop()
            Files.deleteIfExists(file)
        }
    }

    fun `world events reach a renderer listener only while attached`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            var received = 0
            val listener = context.events.listen<WorldUpdateEvent> { received++ }
            val update = object : AbstractWorldUpdate {
                override val chunk: Chunk get() = error("not used")
            }

            val session = createPlaySession()
            client.enterPlay(session)
            context.rendering.runOnRenderThread { session.events.fire(WorldUpdateEvent(session, update)) }
            assertEquals(1, received)

            client.leavePlay()
            context.rendering.runOnRenderThread { session.events.fire(WorldUpdateEvent(session, update)) }
            assertEquals(1, received)

            context.events.unregister(listener)
        } finally {
            client.stop()
        }
    }

    fun `leaving play ends the session before the renderer detaches`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val session = createPlaySession()
            client.enterPlay(session)
            var attached: PlaySession? = null
            session::state.observe(this) { if (it == PlaySessionStates.DISCONNECTED) attached = context.session }

            client.leavePlay()
            assertEquals(session.state, PlaySessionStates.DISCONNECTED)
            assertTrue(attached === session)
            assertNull(context.session)
        } finally {
            client.stop()
        }
    }

    private fun Client.play(session: PlaySession) {
        connect(session, starter = {})
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (state != ClientStates.PLAYING) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for the session to attach" }
            Thread.sleep(20)
        }
    }

    /** The client observes each session it connects; those observers end with the session, so a session that ended is not kept in memory. */
    fun `client keeps no session that ended`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            var session: PlaySession? = createPlaySession()
            val ended = WeakReference(session)
            client.play(session!!)
            client.leavePlay()
            session = null
            assertTrue(client.heldObservers.isEmpty())

            client.play(createPlaySession()) // the render context lets go of the last camera when the next session attaches
            client.leavePlay()
            awaitFrames(client.context, 2)
            for (attempt in 0 until 100) {
                if (ended.get() == null) break
                System.gc()
                Thread.sleep(50)
            }
            assertNull(ended.get())
        } finally {
            client.stop()
        }
    }

    fun `assets of an ended session are unloaded when the renderer detached`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val session = createPlaySession()
            client.enterPlay(session)

            session.releaseAssets() // the connection ended while frames still draw the session
            assertTrue(session.assets.loaded)

            client.leavePlay()
            assertFalse(session.assets.loaded)
        } finally {
            client.stop()
        }
    }

    fun `assets of an ended session without a renderer are unloaded at once`() {
        LibreBlockSIT.setup()
        val session = createPlaySession()

        session.releaseAssets()
        assertFalse(session.assets.loaded)
    }

    fun `input works across attach detach and environment switch`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.start(audio = false, assets = false)
            val context = client.context

            fun press() {
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F24, KeyChangeTypes.PRESS))
                assertTrue(context.input.isKeyDown(KeyCodes.KEY_F24))
                context.events.fire(KeyInputEvent(context, KeyCodes.KEY_F24, KeyChangeTypes.RELEASE))
                assertFalse(context.input.isKeyDown(KeyCodes.KEY_F24))
            }

            press()

            val session = createPlaySession()
            client.enterPlay(session)
            press()

            client.leavePlay()
            press()

            replacement = ClientAssets.createIntegrated(client.profiles)
            client.applyEnvironment(replacement)
            press()
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    fun `leaving a world takes the atlas of the menus in a frame of its own`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!
            client.enterPlay(createPlaySession())
            awaitFrames(context, 2)
            val world = gui.atlas
            val left = CompletableFuture<AtlasManager>()
            fun follow() {
                context.afterFrame += { if (context.session == null) left.complete(gui.atlas) else follow() }
            }
            context.queue += { follow() }
            client.leavePlay()
            assertSame(left.get(30, SECONDS), world)
            awaitFrames(context, 2)
            assertNotSame(gui.atlas, world)
            assertSame(gui.atlas.assets, client.environment.assets)
        } finally {
            client.stop()
        }
    }

    fun `the render thread does not read the language of the first screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        val environment = ClientAssets.createIntegrated(profiles)
        val reads = ConcurrentHashMap<Thread, MutableSet<String>>()
        environment.assets += object : AssetsManager {
            override val loaded get() = true
            override fun load(latch: AbstractLatch?) = Unit
            override fun unload() = Unit
            override fun getAssetsManager(path: ResourceLocation): AssetsManager? = null
            override fun get(path: ResourceLocation) = throw FileNotFoundException(path.toString())
            override fun getOrNull(path: ResourceLocation): InputStream? {
                reads.getOrPut(Thread.currentThread()) { ConcurrentHashMap.newKeySet() } += path.path
                return null
            }
        }
        ScreenText.invalidate()
        val client = Client(profiles, environment)
        try {
            client.start(audio = false, assets = false)
            awaitFrames(client.context, 2)
            assertTrue(reads.values.any { "lang/en_us.json" in it })
            assertEquals(reads[client.context.thread]?.filter { it.startsWith("lang/") } ?: emptyList<String>(), emptyList<String>())
        } finally {
            client.stop()
        }
    }

    fun `switch environment unloads replaced assets`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var replacement: RenderEnvironment? = null
        try {
            client.start(audio = false, assets = false)
            val previous = client.environment.assets
            assertTrue(previous.loaded)

            replacement = ClientAssets.createIntegrated(client.profiles)
            client.applyEnvironment(replacement)

            assertFalse(previous.loaded)
            assertEquals(client.environment, replacement)
            assertEquals(client.context.environment, replacement)
        } finally {
            replacement?.assets?.unload()
            client.stop()
        }
    }

    private fun assertSamplers(context: RenderContext) {
        val array = context.textures.static as DummyStaticTextureArray
        val indices = array.textureIndices
        for (shader in context.system.shader) {
            if (shader !is TextureShader) continue
            val native = shader.native
            assertTrue(native is DummyNativeShader)
            val samplers = (native as DummyNativeShader).samplers

            for (index in indices) {
                assertEquals(samplers["uTextures[$index]"], index, "Missing sampler for texture unit $index on $shader")
            }
            for ((name, unit) in samplers) {
                val index = name.removePrefix("uTextures[").removeSuffix("]").toIntOrNull() ?: continue
                if (index in indices) continue
                assertEquals(unit, 0, "Stale sampler $name points at texture unit $unit on $shader")
            }
        }
    }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::sessionId.forceSet(UUID.randomUUID())
        session::util.forceSet(SessionUtil(session))
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        return session
    }

    private fun awaitFrames(context: RenderContext, frames: Int) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private data class Snapshot(
        val renderers: Int,
        val listeners: Int,
        val bindings: Int,
        val shaders: Int,
        val framebuffers: Int,
        val textures: Int,
        val textureArrays: Int,
        val textureUnits: Int,
    ) {
        companion object {
            fun of(context: RenderContext) = Snapshot(
                renderers = context.renderer.count(),
                listeners = context.events.size,
                bindings = context.input.bindings.count(),
                shaders = context.system.shader.count(),
                framebuffers = context.framebuffer.count(),
                textures = context.textures.static.textureCount(),
                textureArrays = context.textures.static.arrayCount(),
                textureUnits = context.system.textureUnits.used,
            )
        }
    }
}
