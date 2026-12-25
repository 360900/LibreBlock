/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.crash.ReportedException
import org.libreblock.commands.arguments.UnattendedCommandOutcome
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionKeys
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.LecternMenu
import org.libreblock.data.container.types.LoomMenu
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.hud.HUDManager
import org.libreblock.gui.rendering.gui.hud.HudCarry
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatLog
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.input.interaction.spectator.SpectatorMenu
import org.libreblock.modding.event.events.chat.ChatConfigurationEvent
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.configuration.ResetChatS2CP
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.container.ChestScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.LecternScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ConfirmCommandDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.EnvironmentAttributeOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.WaitingScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.gui.rendering.gui.gui.screen.title.AccessibilityOnboardingScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.DataPackFailureScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.OptimizeScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.StartingWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.UpgradeWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldErrorScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldMessageScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldWaitingScreen
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.TutorialHost
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugChartsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugCrash
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.tags.TagManager
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** other/gaps-6 test vectors on a remote client: Part 1 and the first-server trigger of Part 5. */
@Test(groups = ["rendering"])
class ScreenInterruptionTest {

    private fun awaitFrames(context: RenderContext, frames: Int = 2) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out" }
            Thread.sleep(20)
        }
    }

    private fun notice(pause: Boolean, escape: Boolean = true) = mapOf("type" to "minecraft:notice", "title" to "d", "pause" to (if (pause) 1 else 0).toByte(), "can_close_with_escape" to (if (escape) 1 else 0).toByte())

    private class Fixture(val client: Client, val play: PlaySession) {
        val context get() = client.context
        val guiRenderer get() = context.renderer[GUIRenderer]!!
        val network get() = play.connection as TestNetwork
        val screens get() = guiRenderer.gui.screens

        fun run(action: (GUIRenderer) -> Unit) = context.rendering.runOnRenderThread { action(guiRenderer) }
        fun sent(): List<C2SPacket> = generateSequence { network.take() }.toList()
        fun key(code: KeyCodes, change: KeyChangeTypes) = context.events.fire(KeyInputEvent(context, code, change))

        fun f3f6() = run {
            key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_F6, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_F6, KeyChangeTypes.RELEASE)
            key(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        }
    }

    private fun play(before: () -> Unit = {}, test: Fixture.() -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            before()
            val play = createSession().also { session = it }
            play::assets.forceSet(AssetsLoader.create(play.profiles.resources, play.version))
            play.assets.load()
            play::error.forceSet(DataObserver(null))
            play::customChatCompletions.forceSet(CustomChatCompletions())
            play.state = PlaySessionStates.LOADING
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            await { client.state == ClientStates.PLAYING }
            awaitFrames(client.context)
            Fixture(client, play).apply { sent() }.test()
        } finally {
            client.stop()
            session?.assets?.unload()
        }
    }

    private fun Fixture.reconfigure() {
        play::util.forceSet(SessionUtil(play))
        client.asActive { ReconfigureS2CP(PlayInByteBuffer(ByteArray(0), play)).handle(play) }
        awaitFrames(context)
    }

    private fun Fixture.login() {
        play.world.loaded = true
        play.state = PlaySessionStates.SPAWNING
        awaitFrames(context)
        assertTrue(screens.single() is TerrainScreen)
        play.state = PlaySessionStates.PLAYING
        awaitFrames(context)
    }

    fun `a reconfiguration takes the open chat, whose input comes back as a draft`() = play {
        run { ChatElement.open(it, "hello") }
        reconfigure()
        assertTrue(screens.single() is ReconfigureScreen)
        login()
        assertTrue(screens.isEmpty())
        run { it.gui.open(ChatElement) }
        assertEquals(chatInput(), "hello")
    }

    fun `a chat screen hidden by a level load comes back after the reconfiguration`() = play {
        run { ChatElement.open(it, "hello") }
        play.state = PlaySessionStates.SPAWNING
        awaitFrames(context)
        assertTrue(screens.single() is TerrainScreen)
        reconfigure()
        assertTrue(screens.single() is ReconfigureScreen)
        play.state = PlaySessionStates.JOINING
        login()
        assertTrue(screens.single() is ChatElement)
        assertEquals(chatInput(), "hello")
    }

    private fun Fixture.chatInput(): String {
        val chat = guiRenderer.gui[ChatElement].layout
        return (ChatElement::class.java.getDeclaredField("input").apply { isAccessible = true }.get(chat) as TextInputElement).value
    }

    fun `chat lines come back after a reconfiguration unless the server reset them`() {
        for ((reset, lines) in listOf(false to 3, true to 0)) play {
            val chat = guiRenderer.gui[ChatElement].layout
            val log = chat.log
            repeat(3) { play.chat.system(TextComponent("line $it")) }
            assertEquals(log.messages.size, 3)
            reconfigure()
            assertEquals(log.messages.size, 0)
            if (reset) ResetChatS2CP(PlayInByteBuffer(ByteArray(0), play)).handle(play)
            play.events.fire(ChatConfigurationEvent(play, ChatConfigurationEvent.Phases.RESUME))
            assertEquals(log.messages.size, lines)
        }
    }

    private val ChatElement.log get() = ChatElement::class.java.getDeclaredField("log").apply { isAccessible = true }.get(this) as ChatLog<*, *>

    fun `a transfer keeps the draft and the perspective but no chat lines`() = play {
        run { gui ->
            ChatElement.open(gui, "hello")
            play.chat.system(TextComponent("line"))
            context.camera.view.perspective = 2
            val old = gui.hud!!
            assertEquals(old[ChatElement]!!.layout.log.messages.size, 1)
            val carry = HudCarry(context, old)
            context.camera.view.perspective = 0
            val next = HUDManager(gui).apply { register(ChatElement) }
            try {
                carry.restore(context, next)
                assertEquals(next[ChatElement]!!.layout.keptDraft, "hello")
                assertEquals(next[ChatElement]!!.layout.log.messages.size, 0)
                assertEquals(context.camera.view.perspective, 2)
            } finally {
                context.camera.view.perspective = 0
                next.unload()
            }
        }
    }

    fun `a new connection keeps the spectator menu, which ends by the clock`() = play {
        val menu = context.spectatorMenu
        val root = { SpectatorMenu.Category(emptyList(), SpectatorMenu.TELEPORT_PROMPT) }
        val now = System.nanoTime() / 1_000_000
        menu.hotbarKey(0, now, root) {}
        val next = createSession()
        try {
            next::assets.forceSet(AssetsLoader.create(next.profiles.resources, next.version))
            next.assets.load()
            next::error.forceSet(DataObserver(null))
            next.state = PlaySessionStates.LOADING
            client.leavePlay()
            await { client.state == ClientStates.TITLE }
            client.connect({ next }, starter = {})
            next.state = PlaySessionStates.PLAYING
            await { context.session === next && client.state == ClientStates.PLAYING }
            awaitFrames(context)
            assertTrue(menu.open)
            assertSame(next.camera.interactions.spectatorMenu.menu, menu)
            assertEquals(menu.lastSelection, now)
            assertTrue(menu.frame(now + 1000) > 0.0f)
            assertEquals(menu.frame(now + 5000), 0.0f)
            assertFalse(menu.open)
        } finally {
            menu.close()
            next.assets.unload()
        }
    }

    fun `a remote client keeps ticking under the pause screen`() = play {
        // the test sessions share their profiles
        val delay = play.profiles.gui.chat.delay
        play.profiles.gui.chat.delay = 2.0
        try {
            run { it.gui.pause() }
            assertTrue((screens.single() as PauseMenu).showMenu)
            val queue = play.chat.queue
            repeat(3) { queue.add(play.chat.delay, null) { true } }
            await { queue.size == 2 }
            val first = queue.released
            await { queue.size == 1 }
            assertTrue(queue.released - first >= 2000)
        } finally {
            play.profiles.gui.chat.delay = delay
        }
    }

    fun `focus loss with the inventory open cancels item use without pausing`() = play {
        play.player.itemUse.start(Hands.MAIN, ItemStack(play.registries.item[minecraft("bow")]!!), 72000)
        run { ContainerGUIManager.setContainer(it, play.player.items.inventory) }
        val inventory = screens.single()
        run { it.gui.pauseRequest() }
        assertEquals(screens.single(), inventory)
        assertFalse(play.player.itemUse.active)
        assertEquals(sent().filterIsInstance<PlayerActionC2SP>().single().action, PlayerActionC2SP.Actions.CANCEL_ITEM_USE)
        run { it.gui.clear(); it.gui.pauseRequest() }
        assertTrue(screens.single() is PauseMenu)
    }

    fun `a nether portal closes containers and non-pausing dialogs`() = play {
        val chest = ContainerTestUtil.createChest(play, id = 3)
        play.player.items.opened = chest
        run { ContainerGUIManager.setContainer(it, chest) }
        assertTrue(screens.single() is ChestScreen)
        run { it.gui.closeInPortal() }
        assertTrue(screens.isEmpty())
        assertEquals(sent().filterIsInstance<CloseContainerC2SP>().single().containerId, 3)

        val lectern = LecternMenu(play, ContainerTestUtil.menuType("lectern"), null, 5)
        play.player.items.containers[5] = lectern
        play.player.items.opened = lectern
        run { ContainerGUIManager.setContainer(it, lectern) }
        assertTrue(screens.single() is LecternScreen)
        run { it.gui.closeInPortal() }
        assertTrue(screens.isEmpty())
        assertTrue(sent().none { it is CloseContainerC2SP })

        run { it.gui.open(ChatElement); it.gui.closeInPortal() }
        assertTrue(screens.single() is ChatElement)
        run { it.gui.clear(); DialogScreens.open(it, DialogCodec.decode(notice(pause = true), play.registries)); it.gui.closeInPortal() }
        assertTrue(screens.single() is DialogScreen)
        run { it.gui.clear(); DialogScreens.open(it, DialogCodec.decode(notice(pause = false), play.registries)); it.gui.closeInPortal() }
        assertTrue(screens.isEmpty())
        assertTrue(sent().none { it is CloseContainerC2SP })
    }

    fun `the lectern sends its close only on escape and f3 f6`() = play {
        fun open() {
            val lectern = LecternMenu(play, ContainerTestUtil.menuType("lectern"), null, 5)
            play.player.items.containers[5] = lectern
            play.player.items.opened = lectern
            run { ContainerGUIManager.setContainer(it, lectern) }
            assertTrue(screens.single() is LecternScreen)
        }
        open()
        run { it.gui.open(RespawnMenu) }
        assertTrue(screens.single() is RespawnMenu, screens.toString())
        assertTrue(sent().none { it is CloseContainerC2SP })

        run { it.gui.clear() }
        open()
        run { it.gui.popOrPause() }
        assertTrue(screens.isEmpty())
        assertEquals(sent().filterIsInstance<CloseContainerC2SP>().single().containerId, 5)

        open()
        f3f6()
        assertTrue(screens.single() is DebugOptionsScreen, screens.toString())
        assertEquals(sent().filterIsInstance<CloseContainerC2SP>().single().containerId, 5)
        run { it.gui.clear() }
    }

    fun `the lectern take book button follows the may-build ability, not the game mode`() = play {
        fun buttons(mayBuild: Boolean, gamemode: Gamemodes): Int {
            play.tabList.uuid.getOrPut(play.player.uuid!!) { PlayerAdditional("Player") }.gamemode = gamemode
            play.player.abilities = play.player.abilities.copy(mayBuild = mayBuild)
            val lectern = LecternMenu(play, ContainerTestUtil.menuType("lectern"), null, 5)
            play.player.items.containers[5] = lectern
            play.player.items.opened = lectern
            var count = 0
            run {
                it.gui.clear()
                ContainerGUIManager.setContainer(it, lectern)
                val screen = screens.single() as LecternScreen
                screen.forceSilentApply()
                count = screen.narratables().count { entry -> entry.element is ButtonElement }
            }
            return count
        }
        assertEquals(buttons(mayBuild = false, gamemode = Gamemodes.SURVIVAL), 1)
        assertEquals(buttons(mayBuild = true, gamemode = Gamemodes.ADVENTURE), 2)
        run { it.gui.clear() }
    }

    fun `the lectern done button of a player who may not build sends the close`() = play {
        play.player.abilities = play.player.abilities.copy(mayBuild = false)
        val lectern = LecternMenu(play, ContainerTestUtil.menuType("lectern"), null, 5)
        play.player.items.containers[5] = lectern
        play.player.items.opened = lectern
        run {
            ContainerGUIManager.setContainer(it, lectern)
            val screen = screens.single() as LecternScreen
            screen.forceSilentApply()
            (screen.narratables().single { entry -> entry.element is ButtonElement }.element as ButtonElement).submit()
        }
        assertTrue(screens.isEmpty())
        assertEquals(sent().filterIsInstance<CloseContainerC2SP>().single().containerId, 5)
    }

    /** An F3 combination also runs with the debug options screen open and refreshes it. */
    fun `f3 f6 interrupts escapable screens only`() = play {
        val debug = context.debug
        run { it.gui.open(ChatElement) }
        f3f6()
        assertTrue(screens.singleOrNull() is DebugOptionsScreen, screens.toString())
        assertFalse(debug.overlayVisible)
        val list = DebugOptionsScreen::class.java.getDeclaredField("list").apply { isAccessible = true }.get(screens.single()) as ScrollListElement
        val rows = list.items
        val tooltips = ContainerGUIManager.advancedTooltips
        try {
            run {
                key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
                key(KeyCodes.KEY_H, KeyChangeTypes.PRESS)
                key(KeyCodes.KEY_H, KeyChangeTypes.RELEASE)
                key(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            }
            assertEquals(ContainerGUIManager.advancedTooltips, !tooltips)
            assertNotSame(list.items, rows)
            assertTrue(screens.single() is DebugOptionsScreen)
        } finally {
            ContainerGUIManager.advancedTooltips = tooltips
        }
        f3f6()
        assertTrue(screens.isEmpty())

        run { DialogScreens.warn(it) }
        assertTrue(screens.single() is DialogConfirmScreen)
        f3f6()
        assertTrue(screens.single() is DialogConfirmScreen)
        assertFalse(debug.overlayVisible)

        run { it.gui.clear(); ConfirmCommandDialog(it, UnattendedCommandOutcome.Confirm(messageKey = UnattendedCommandOutcome.PARSE_ERRORS_KEY, command = "x", primaryButton = UnattendedCommandOutcome.Confirm.PrimaryButton.RunCommand(), cancelButtonKey = UnattendedCommandOutcome.BACK_KEY)).show() }
        assertTrue(screens.single() is ConfirmCommandDialog, screens.toString())
        f3f6()
        assertTrue(screens.single() is ConfirmCommandDialog, screens.toString())
        assertFalse(debug.overlayVisible)

        run { it.gui.clear(); it.gui.push(WaitingScreen(it)) }
        awaitFrames(context)
        f3f6()
        assertTrue(screens.single() is WaitingScreen)
        await { (screens.single() as WaitingScreen).state.active }
        awaitFrames(context)
        f3f6()
        assertTrue(screens.single() is DebugOptionsScreen)

        val held: List<(GUIRenderer) -> Screen> = listOf(
            { WorldWaitingScreen(it, TextComponent("t"), TextComponent("m")) },
            { WorldMessageScreen(it, TextComponent("m")) },
            { WorldErrorScreen(it, TextComponent("t"), TextComponent("m")) {} },
            { DataPackFailureScreen(it, {}, {}) },
            { UpgradeWorldScreen(it, { null }, { false }, {}) {} },
        )
        for (create in held) {
            var screen: Screen? = null
            run { it.gui.clear(); screen = create(it); it.gui.push(screen!!) }
            awaitFrames(context)
            f3f6()
            assertSame(screens.single(), screen, screens.toString())
            assertFalse(debug.overlayVisible)
        }

        run { it.gui.clear(); it.gui.push(AccessibilityOnboardingScreen(it) {}) }
        f3f6()
        assertTrue(screens.single() is DebugOptionsScreen, screens.toString())
        run { it.gui.clear() }
    }

    fun `F3 and 5 toggles environment attribute options without toggling the overlay`() = play {
        val debug = context.debug
        val bindings = context.input.bindings
        await { libreblock("debug_oit") in bindings.names() }
        assertTrue(libreblock("debug_environment_attributes") in bindings.names())
        fun chord(code: KeyCodes) = assertTrue(run {
            key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            key(code, KeyChangeTypes.PRESS)
            key(code, KeyChangeTypes.RELEASE)
            key(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
        })
        fun assertPreview(expected: Int) = assertTrue(run { renderer ->
            val hud = renderer.hud!!
            val debugText = hud[DebugHUDElement]!!
            val system = context.system as DummyRenderSystem
            hud.drawAsync()
            var draws = 0
            val previous = system.onDraw
            system.onDraw = { if (it === debugText.mesh?.buffer) draws++ }
            try {
                hud.drawDebugPreview()
                assertEquals(draws, expected, "debug preview behind blur")
                hud.drawDebug()
                assertEquals(draws, expected + 1, "the normal HUD pass still draws the overlay")
            } finally {
                system.onDraw = previous
            }
        })
        assertFalse(debug.overlayVisible)
        chord(KeyCodes.KEY_5)
        assertTrue(screens.single() is EnvironmentAttributeOptionsScreen, screens.toString())
        assertFalse(debug.overlayVisible)
        chord(KeyCodes.KEY_5)
        assertTrue(screens.isEmpty(), screens.toString())
        assertFalse(debug.overlayVisible)

        chord(KeyCodes.KEY_2)
        assertTrue(debug.overlayVisible)
        chord(KeyCodes.KEY_2)
        assertPreview(0)
        chord(KeyCodes.KEY_5)
        assertTrue(screens.single() is EnvironmentAttributeOptionsScreen, screens.toString())
        assertTrue(debug.overlayVisible)
        assertPreview(1)
        chord(KeyCodes.KEY_5)
        assertTrue(screens.isEmpty(), screens.toString())
        assertTrue(debug.overlayVisible)
        assertPreview(0)
    }

    fun `a held digit keeps navigating the visible profiler pie`() = play {
        run {
            val charts = it.hud!![DebugChartsElement]!!
            val separator = HudSpec.PROFILER_SEPARATOR
            val branch = "root${separator}draw"
            val leaf = "$branch${separator}world"
            key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
            key(KeyCodes.KEY_1, KeyChangeTypes.RELEASE)
            key(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
            context.profilerSnapshot = mapOf("root" to 100L, branch to 100L, leaf to 100L)
            charts.prepareAsync()

            key(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
            assertEquals(charts.layout.profilerPath, branch)
            key(KeyCodes.KEY_1, KeyChangeTypes.REPEAT)
            assertEquals(charts.layout.profilerPath, leaf)
            key(KeyCodes.KEY_1, KeyChangeTypes.RELEASE)
            assertEquals(charts.layout.profilerPath, leaf)
            key(KeyCodes.KEY_KP_0, KeyChangeTypes.REPEAT)
            assertEquals(charts.layout.profilerPath, branch)
        }
    }

    fun `the narrator hotkey takes the layout B and reads the text focus when the key comes`() = play {
        var mode = NarratorModes.OFF
        val narrator = Narrator(object : NarratorBackend {
            override val active = true
            override fun say(text: String, interrupt: Boolean, volume: Float) = Unit
            override fun clear() = Unit
        }, { mode }, { mode = it }, { 1.0f })
        RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(context, narrator)
        val window = context.window as DummyWindow
        val selected = CreativeInventory.selected
        fun tap(code: KeyCodes) {
            key(code, KeyChangeTypes.PRESS)
            key(code, KeyChangeTypes.RELEASE)
        }
        fun control(code: KeyCodes) {
            key(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
            tap(code)
            key(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.RELEASE)
        }
        // the layout puts B on the physical N key and another letter on the physical B key
        window.layout = mapOf(KeyCodes.KEY_N to "b", KeyCodes.KEY_B to "x")
        try {
            // without the registry the creative tabs end the connection, and its screen can come before the key
            SyncedRegistryCollector().apply { addEntries(LoomMenu.BANNER_PATTERN, listOf(minecraft("base") to mapOf("asset_id" to "minecraft:base", "translation_key" to "block.minecraft.banner.base"))) }
                .finish(play.registries, TagManager(), KnownPackRepository.EMPTY, emptySet(), strict = false)
            play.player.abilities = Abilities(infiniteMaterials = true)
            CreativeInventory.selected = CreativeTabs.SEARCH
            run { ContainerGUIManager.setContainer(it, play.player.items.inventory) }
            awaitFrames(context, 1)
            assertTrue(screens.single() is CreativeScreen, screens.toString())
            assertTrue(guiRenderer.gui.capturesTextInput)
            // the search box has the focus when the key comes; Tab takes it away in the same frame
            run {
                control(KeyCodes.KEY_N)
                tap(KeyCodes.KEY_TAB)
            }
            assertFalse(guiRenderer.gui.capturesTextInput)
            awaitFrames(context)
            assertEquals(mode, NarratorModes.OFF)
            run { control(KeyCodes.KEY_B) }
            awaitFrames(context)
            assertEquals(mode, NarratorModes.OFF)
            run { control(KeyCodes.KEY_N) }
            awaitFrames(context)
            assertEquals(mode, NarratorModes.OFF.next())
            run { it.gui.clear() }

            run { DialogScreens.open(it, DialogFlowHarness.dialog(play, "inputs" to listOf(mapOf("type" to "minecraft:text", "key" to "t", "label" to "L")))) }
            awaitFrames(context, 1)
            val dialog = screens.first() as DialogScreen
            assertFalse(dialog.capturesTextInput)
            // the text box gets the focus in the same frame, after the key
            val before = mode
            run {
                control(KeyCodes.KEY_N)
                tap(KeyCodes.KEY_TAB)
                tap(KeyCodes.KEY_TAB)
            }
            assertTrue(dialog.capturesTextInput)
            awaitFrames(context)
            assertEquals(mode, before.next())
            run { control(KeyCodes.KEY_N) }
            awaitFrames(context)
            assertEquals(mode, before.next())
        } finally {
            window.layout = emptyMap()
            CreativeInventory.selected = selected
            run { it.gui.clear() }
        }
    }

    fun `world screens that ignore escape do not close on escape`() {
        val screens = listOf(OptimizeScreen::class.java, StartingWorldScreen::class.java, UpgradeWorldScreen::class.java, WorldMessageScreen::class.java, DataPackFailureScreen::class.java, WorldErrorScreen::class.java, WorldWaitingScreen::class.java)
        for (type in screens) assertFalse((type.allocate() as EscapeHandler).closesOnEscape, type.simpleName)
        assertTrue(object : EscapeHandler {
            override fun onEscape() = Unit
        }.closesOnEscape)
    }

    fun `the first remote server shows the other players toast once`() = play({ GameOptionsManager.options.joinedFirstServer.set(false) }) {
        play.world.loaded = false
        TutorialHost.tick(play)
        assertFalse(GameOptionsManager.options.joinedFirstServer.value)
        play.world.loaded = true
        TutorialHost.tick(play)
        assertTrue(GameOptionsManager.options.joinedFirstServer.value)
        val toasts = guiRenderer.hud!![ToastsElement]!!.layout
        await { toasts.shown + toasts.waiting == 1 }
        TutorialHost.tick(play)
        awaitFrames(context)
        assertEquals(toasts.shown + toasts.waiting, 1)
    }

    fun `f3 f6 opens debug options over the title screen`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!.gui
            assertTrue(gui.screens.single() is TitleScreen)
            client.context.rendering.runOnRenderThread { gui.debugOptions() }
            assertTrue(gui.screens.single() is DebugOptionsScreen)
            client.context.rendering.runOnRenderThread { gui.debugOptions() }
            assertTrue(gui.screens.single() is TitleScreen)
        } finally {
            client.stop()
        }
    }

    fun `title screen runs debug chords without a world`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val tooltips = ContainerGUIManager.advancedTooltips
        val transparency = GameOptionsManager.options.improvedTransparency.value
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            val controls = context.environment.profiles.controls
            val pause = controls.pauseOnLostFocus
            assertTrue(context.rendering.runOnRenderThread {
                val queuedSpeech = mutableListOf<String>()
                val narrator = Narrator(object : NarratorBackend {
                    override val active = true
                    override fun say(text: String, interrupt: Boolean, volume: Float) {
                        if (!interrupt) queuedSpeech += text
                    }
                    override fun clear() = Unit
                }, { NarratorModes.SYSTEM })
                RenderContext::class.java.getDeclaredField("_narrator").apply { isAccessible = true }.set(context, narrator)

                fun key(code: KeyCodes, change: KeyChangeTypes) = context.events.fire(KeyInputEvent(context, code, change))
                fun chord(code: KeyCodes, overlay: Boolean = false) {
                    key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
                    key(code, KeyChangeTypes.PRESS)
                    key(code, KeyChangeTypes.RELEASE)
                    key(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
                    assertEquals(context.debug.overlayVisible, overlay, code.toString())
                    assertTrue(gui.screens.single() is TitleScreen, gui.screens.toString())
                }

                chord(KeyCodes.KEY_H)
                assertEquals(ContainerGUIManager.advancedTooltips, !tooltips)
                chord(KeyCodes.KEY_P)
                assertEquals(controls.pauseOnLostFocus, !pause)
                chord(KeyCodes.KEY_X)
                assertEquals(GameOptionsManager.options.improvedTransparency.value, !transparency)
                for (key in listOf(KeyCodes.KEY_A, KeyCodes.KEY_D, KeyCodes.KEY_I, KeyCodes.KEY_N, KeyCodes.KEY_V)) chord(key)

                val actions = mutableListOf<String>()
                val sharedKeyActions = listOf("clear_chunk_cache", "debug_clear_chat", "debug_version")
                for (path in sharedKeyActions) {
                    val name = libreblock(path)
                    val binding = controls.bindings.getValue(name)
                    context.input.bindings.register(name, binding) { actions += path }
                    controls.bindings[name] = KeyBinding(binding).also { OptionKeys.rebind(it, "key.keyboard.v") }
                }
                chord(KeyCodes.KEY_V)
                assertEquals(actions, sharedKeyActions)

                chord(KeyCodes.KEY_L)
                val shortcuts = context.debugShortcuts!!
                val capture = shortcuts.capture!!
                shortcuts.profilingFrameStart(System.nanoTime())
                assertSame(shortcuts.capture, capture)
                assertEquals(capture.frame, 1)
                chord(KeyCodes.KEY_L)
                assertTrue(capture.stopRequested)
                shortcuts.cancelProfiling()
                chord(KeyCodes.KEY_F4, overlay = true)
                assertTrue(queuedSpeech.isEmpty(), queuedSpeech.toString())
            })
        } finally {
            client.stop()
            ContainerGUIManager.advancedTooltips = tooltips
            GameOptionsManager.options.improvedTransparency.set(transparency)
        }
    }

    fun `the title screen toggles the overlay and runs the F3 and C hold, which swallows F3 and F6 and expires`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            fun key(code: KeyCodes, change: KeyChangeTypes) = context.events.fire(KeyInputEvent(context, code, change))
            fun tap(code: KeyCodes) {
                key(code, KeyChangeTypes.PRESS)
                key(code, KeyChangeTypes.RELEASE)
            }
            assertTrue(gui.screens.single() is TitleScreen)
            // the render loop ticks the hold too, so all of it runs in one render task
            assertTrue(context.rendering.runOnRenderThread {
                val original = context.input.debugCrash
                val crashes = ClientCrashes.enabled
                var now = 50_000L
                val crash = DebugCrash(context.input) { now }
                context.input::debugCrash.forceSet(crash)
                ClientCrashes.enabled = false
                try {
                    val visible = context.debug.overlayVisible
                    tap(KeyCodes.KEY_F3)
                    assertEquals(context.debug.overlayVisible, !visible)
                    tap(KeyCodes.KEY_F3)
                    assertEquals(context.debug.overlayVisible, visible)

                    // C first: the hold starts with the F3 press, without a repeat
                    key(KeyCodes.KEY_C, KeyChangeTypes.PRESS)
                    assertFalse(crash.hold.suppressing(now + 101))
                    key(KeyCodes.KEY_F3, KeyChangeTypes.PRESS)
                    now += 101
                    assertTrue(crash.suppressing())
                    tap(KeyCodes.KEY_F6)
                    assertTrue(gui.screens.single() is TitleScreen, gui.screens.toString())

                    now += 9_000
                    crash.tick()
                    now += 1_000
                    val error = runCatching { crash.tick() }.exceptionOrNull()
                    assertTrue(error is ReportedException, error.toString())
                    assertFalse(crash.suppressing())

                    key(KeyCodes.KEY_C, KeyChangeTypes.RELEASE)
                    key(KeyCodes.KEY_F3, KeyChangeTypes.RELEASE)
                    // F3 served as the hold's modifier, so its release does not toggle the overlay
                    assertEquals(context.debug.overlayVisible, visible)
                } finally {
                    context.input::debugCrash.forceSet(original)
                    ClientCrashes.enabled = crashes
                    context.debug.overlayVisible = false
                }
            })
        } finally {
            client.stop()
        }
    }
}
