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
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.language.OwnText
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostOptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.TipButton
import org.libreblock.singleplayer.CreationSettings
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerProfileManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldHost
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.process.FakeServer
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeAsset
import org.libreblock.singleplayer.runtime.RuntimeManifest
import org.libreblock.singleplayer.runtime.SingleplayerRuntime
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.test.ITUtil.allocate
import org.libreblock.test.testGamemode
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.ClientTestUtil.asActive
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.text.TextVisit
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.entities.event.EntityEventHandler
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.difficulty.WorldDifficulty
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.GameRulesScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.HostedWorld
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.WorldOptionsSpec as Spec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.IconButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.s2c.play.LowDiskSpaceWarningS2CP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.versions.Versions
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The world options and game rules screens on a 427 by 240 GUI (spec ui/world-options-remote parts A and B) and the pause menu links (spec ui/screens statement 22). */
@Test(groups = ["rendering"], singleThreaded = true)
class WorldOptionsScreensTest {
    private lateinit var context: RenderContext
    private lateinit var gui: GUIRenderer
    private lateinit var session: PlaySession

    private fun run(test: () -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles().apply { controls.pauseOnLostFocus = false }
        val client = Client(profiles)
        client.asActive {
            try {
                client.context.window.size = Vec2i(854, 480)
                client.start(audio = false, assets = false)
                context = client.context
                gui = context.renderer[GUIRenderer]!!
                session = createSession().apply {
                    this::assets.forceSet(AssetsLoader.create(profiles.resources, version))
                    assets.load()
                    this::error.forceSet(DataObserver(null))
                    features = setOf(minecraft("vanilla"))
                    state = PlaySessionStates.LOADING
                }
                client.connect({ session }, starter = {})
                session.state = PlaySessionStates.PLAYING
                awaitState(client, ClientStates.PLAYING)
                frames()
                assertEquals(gui.scaledSize, Vec2f(427, 240))
                sent()
                session.player.permissionLevel = 2
                session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, false)
                session.world.hardcore = false
                test()
            } finally {
                client.stop()
            }
        }
    }

    private fun awaitState(client: Client, state: ClientStates) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (client.state != state) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $state, got ${client.state}" }
            Thread.sleep(20)
        }
    }

    private fun frames(count: Int = 2) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + count) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $count frames" }
            Thread.sleep(20)
        }
    }

    private fun fire(action: () -> Unit) {
        context.rendering.runOnRenderThread(action)
        frames()
    }

    private fun t(key: String, vararg data: Any?) = ScreenText.tr(context, key, *data).message
    private fun top() = gui.gui.screens.first()
    private fun press(button: ButtonElement) = fire { button.submit() }
    private fun label(button: ButtonElement) = button.textElement.chatComponent.message
    private fun pos(screen: org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen, element: org.libreblock.gui.rendering.gui.elements.Element) = screen.position(element)!!

    private fun sent(): List<String> {
        val out = ArrayList<String>()
        val network = session.connection as TestNetwork
        while (true) {
            val packet = network.take() as? PlayC2SPacket ?: break
            val buffer = PlayOutByteBuffer(session)
            buffer.writeVarInt(Versions["26.4"]!!.c2s[ProtocolStates.PLAY, DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]])
            packet.write(buffer)
            out += buffer.toArray().joinToString(" ") { "%02X".format(it) }
        }
        return out
    }

    private fun options(): WorldOptionsScreen {
        fire { gui.gui.push(PauseMenu(gui)) }
        fire { WorldOptionsScreen.open(gui) }
        return top() as WorldOptionsScreen
    }

    private fun difficulty(name: String) = "${t("options.difficulty")}: ${t("options.difficulty.$name")}"

    private class Recorder(private val mode: NarrationTriggers = NarrationTriggers.KEYBOARD) : NarrationOutput {
        val parts = mutableListOf<String>()
        override val trigger get() = mode
        override fun tr(key: String, vararg data: Any?) = if (data.isEmpty()) key else "$key(${data.joinToString()})"
        override fun add(type: NarrationElements, vararg text: String) { parts += "$type ${text.joinToString()}" }
        override fun nest() = this
    }

    fun `world options layout`() = run {
        val screen = options()
        assertEquals(pos(screen, screen.difficulty), Vec2f(59, 62))
        assertEquals(screen.difficulty.size, Vec2f(130, 20))
        assertEquals(pos(screen, screen.lock), Vec2f(189, 62))
        assertEquals(pos(screen, screen.gameRules), Vec2f(217, 62))
        assertEquals(pos(screen, screen.apply), Vec2f(59, 214))
        assertEquals(pos(screen, screen.cancel), Vec2f(217, 214))
        val header = screen.widgets.first()
        assertEquals(header.size.y, 17.0f)
        assertEquals(pos(screen, header), Vec2f(59 + (300 - (header.size.x.toInt() - 8)) / 2, 41))

        assertEquals(screen.widgets, listOf(header, screen.difficulty, screen.lock, screen.gameRules, screen.apply, screen.cancel))

        fire { screen.layout(427, 140) }
        assertEquals(pos(screen, screen.gameRules), Vec2f(217, 62))
        assertEquals(pos(screen, screen.apply), Vec2f(59, 114))
        assertEquals(pos(screen, screen.cancel), Vec2f(217, 114))
    }

    fun `world options rules`() = run {
        var screen = options()
        assertEquals(label(screen.difficulty), difficulty("normal"))
        assertFalse(screen.lock.locked)
        assertFalse(screen.difficulty.disabled)
        assertFalse(screen.lock.disabled)
        assertNull(screen.difficulty.tooltip)
        assertFalse(screen.gameRules.disabled)
        assertTrue(screen.apply.disabled)
        fire { screen.close() }

        session.player.permissionLevel = 1
        screen = options()
        assertTrue(screen.difficulty.disabled)
        assertTrue(screen.lock.disabled)
        assertEquals(screen.difficulty.tooltip!!.message, t("options.worldOptions.difficulty.disabled.operator.tooltip"))
        assertTrue(screen.gameRules.disabled)
        assertEquals(screen.gameRules.tooltip!!.message, t("editGamerule.inGame.disabled.tooltip"))
        fire { screen.close() }

        session.player.permissionLevel = 3
        session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, true)
        session.world.hardcore = true
        screen = options()
        assertTrue(screen.lock.locked)
        assertTrue(screen.lock.disabled)
        assertEquals(screen.difficulty.tooltip!!.message, t("options.worldOptions.difficulty.disabled.locked.tooltip"))
        fire { screen.close() }

        session.player.permissionLevel = 2
        session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, false)
        screen = options()
        assertTrue(screen.lock.locked)
        assertEquals(screen.difficulty.tooltip!!.message, t("options.worldOptions.difficulty.disabled.hardcore.tooltip"))
        assertFalse(screen.gameRules.disabled)
    }

    fun `world options difficulty lock narrates its state after the title`() = run {
        val screen = options()
        val narration = Recorder()
        fire { screen.lock.narrate(narration, true) }
        press(screen.lock)
        fire { screen.lock.narrate(narration, false) }
        assertEquals(narration.parts, listOf(
            "TITLE gui.narrate.button(narrator.button.difficulty_lock). narrator.button.difficulty_lock.unlocked",
            "USAGE narration.button.usage.focused",
            "TITLE gui.narrate.button(narrator.button.difficulty_lock). narrator.button.difficulty_lock.locked",
            "USAGE narration.button.usage.hovered",
        ))
    }

    fun `world options difficulty button is a cycle button`() = run {
        val screen = options()
        val narration = Recorder()
        fire { screen.difficulty.narrate(narration, true) }
        assertEquals(narration.parts, listOf(
            "TITLE gui.narrate.button(options.generic_value(${t("options.difficulty")}, ${t("options.difficulty.normal")}))",
            "USAGE narration.cycle_button.usage.focused(options.generic_value(${t("options.difficulty")}, ${t("options.difficulty.hard")}))",
        ))
        fire { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.PRESS)) }
        fire { screen.difficulty.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS) }
        fire { context.events.fire(KeyInputEvent(context, KeyCodes.KEY_LEFT_SHIFT, KeyChangeTypes.RELEASE)) }
        assertEquals(label(screen.difficulty), difficulty("easy"))
        assertFalse(screen.apply.disabled)
        press(screen.difficulty)
        assertEquals(label(screen.difficulty), difficulty("normal"))
        assertTrue(screen.apply.disabled)
    }

    fun `world options wheel deltas accumulate fractionally`() = run {
        val screen = hosted(FakeHost())
        fire { screen.onScroll(Vec2f(200, 100), Vec2f(0.0f, -0.25f)) }
        assertEquals(screen.scroll.toDouble(), 2.5)
        fire { screen.layout(427, 240) }
        assertEquals(pos(screen, screen.defaultMode!!), Vec2f(59, Spec.rowY(1, 2)))
        fire { screen.onScroll(Vec2f(200, 100), Vec2f(0.0f, -0.25f)) }
        assertEquals(screen.scroll.toDouble(), 5.0)
        fire { screen.layout(427, 240) }
        assertEquals(pos(screen, screen.defaultMode!!), Vec2f(59, Spec.rowY(1, 5)))
    }

    fun `world options apply`() = run {
        var screen = options()
        press(screen.difficulty)
        assertEquals(label(screen.difficulty), difficulty("hard"))
        assertFalse(screen.apply.disabled)
        press(screen.apply)
        assertEquals(sent(), listOf("04 03"))
        assertTrue(top() is PauseMenu)

        screen = options()
        press(screen.lock)
        press(screen.apply)
        val popup = top() as PopupScreen
        assertEquals(popup.message.chatComponent.message, t("difficulty.lock.question", t("options.difficulty.normal")))
        press(popup.buttons[1])
        assertTrue(top() === screen)
        assertTrue(screen.lock.locked)
        assertFalse(screen.apply.disabled)
        press(screen.apply)
        press((top() as PopupScreen).buttons[0])
        assertEquals(sent(), listOf("1D 01"))
        assertTrue(top() is PauseMenu)

        screen = options()
        press(screen.difficulty)
        press(screen.lock)
        press(screen.apply)
        press((top() as PopupScreen).buttons[0])
        assertEquals(sent(), listOf("04 03", "1D 01"))

        screen = options()
        press(screen.lock)
        press(screen.lock)
        assertTrue(screen.apply.disabled)
        press(screen.cancel)
        assertTrue(top() is PauseMenu)
        assertEquals(sent(), emptyList<String>())
    }

    fun `difficulty packet and permission notices`() = run {
        var screen = options()
        press(screen.difficulty)
        session.world.difficulty = WorldDifficulty(Difficulties.EASY, false)
        fire { WorldOptionsScreen.difficultyChanged(gui) }
        assertEquals(label(screen.difficulty), difficulty("easy"))
        assertFalse(screen.apply.disabled)
        press(screen.difficulty)
        assertEquals(label(screen.difficulty), difficulty("normal"))
        assertTrue(screen.apply.disabled)
        fire { screen.close() }

        session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, true)
        screen = options()
        assertTrue(screen.lock.locked)
        assertTrue(screen.lock.disabled)
        session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, false)
        fire { WorldOptionsScreen.difficultyChanged(gui) }
        assertTrue(screen.lock.locked)
        assertFalse(screen.lock.disabled)
        assertTrue(screen.apply.disabled)
        press(screen.lock)
        assertFalse(screen.lock.locked)
        assertFalse(screen.apply.disabled)
        press(screen.apply)
        press((top() as PopupScreen).buttons[0])
        assertEquals(sent(), listOf("1D 01"))
        assertTrue(top() is PauseMenu)

        session.world.difficulty = WorldDifficulty(Difficulties.NORMAL, false)
        screen = options()
        fire { EntityEventHandler.handle(session, session.player, 27) }
        assertTrue(top() === screen)
        fire { EntityEventHandler.handle(session, session.player, 25) }
        assertTrue(screen.gameRules.disabled)
        assertTrue(screen.difficulty.disabled)
        assertTrue(top() is PauseMenu)

        fire { EntityEventHandler.handle(session, session.player, 26) }
        options()
        fire { GameRulesScreen.open(gui) }
        assertEquals(sent(), listOf("0C 02"))
        fire { EntityEventHandler.handle(session, session.player, 24) }
        assertTrue(top() is PauseMenu)
        assertEquals(sent(), emptyList<String>())
    }

    private fun rules(): GameRulesScreen {
        options()
        fire { GameRulesScreen.open(gui) }
        val screen = top() as GameRulesScreen
        assertEquals(sent(), listOf("0C 02"))
        return screen
    }

    fun `game rules layout`() = run {
        val screen = rules()
        val title = HudCanvas.width(gui, ScreenText.tr(context, "editGamerule.title"))
        assertTrue(title <= 200)
        assertEquals(pos(screen, screen.search), Vec2f(113, 17))
        assertEquals(screen.search.size, Vec2f(200, 15))
        assertEquals(pos(screen, screen.done), Vec2f(59, 214))
        assertEquals(pos(screen, screen.cancel), Vec2f(217, 214))
        assertEquals(GameRulesScreen.loadingTop(240), 66)
        assertTrue(screen.focusedElement === screen.search)
        assertFalse(screen.done.disabled)

        fire { receive(gui, GameRules.enabled(session.features).associate { it.identifier to GameRules.format(it.default) }) }
        assertEquals(screen.rows.size, 65)
        val header = screen.rows[0].element
        assertEquals(pos(screen, header), Vec2f(213 - header.size.x.toInt() / 2, 42))
        assertEquals(pos(screen, screen.rows[1].element), Vec2f(276, 64))
        assertEquals(screen.rows[1].element.size, Vec2f(44, 20))
        assertEquals((screen.rows[1] as GameRulesScreen.Row.Rule).rule.id, "command_block_output")
        fire { screen.onScroll(Vec2f(200, 100), Vec2f(0, -1000)) }
        assertEquals(screen.scroll, 1393.0)

        fire { receive(gui, mapOf(minecraft("pvp") to "false")) }
        assertEquals(screen.rows.size, 65)
        assertEquals(sent(), emptyList<String>())
    }

    fun `game rules wheel deltas accumulate fractionally`() = run {
        val screen = rules()
        fire { receive(gui, GameRules.enabled(session.features).associate { it.identifier to GameRules.format(it.default) }) }
        fire { repeat(6) { screen.onScroll(Vec2f(200, 100), Vec2f(0.0f, -0.05f)) } }
        assertEquals(screen.scroll, 3.6, 1.0e-5)
        fire { screen.layout(427, 240) }
        val header = screen.rows[0].element
        assertEquals(pos(screen, header), Vec2f(213 - header.size.x.toInt() / 2, 39))
    }

    fun `game rules wheel hovers the rule that moved under the pointer`() = run {
        val screen = rules()
        fire { receive(gui, GameRules.enabled(session.features).associate { it.identifier to GameRules.format(it.default) }) }
        val field = GameRulesScreen::class.java.getDeclaredField("hovered").apply { isAccessible = true }
        fun hovered() = field.get(screen) as GameRulesScreen.Row.Rule?
        val first = (1 until screen.rows.size - 1).first { screen.rows[it] is GameRulesScreen.Row.Rule && screen.rows[it + 1] is GameRulesScreen.Row.Rule }
        val notch = GameRulesScreen.ENTRY_HEIGHT / 2
        val pointer = Vec2f(213, GameRulesScreen.HEADER + 2 + GameRulesScreen.ENTRY_HEIGHT * first + 5 - notch * 2 * (first / 2))
        fire { screen.onScroll(pointer, Vec2f(0, -2 * (first / 2))) }
        fire { screen.onMouseMove(pointer, pointer) }
        assertSame(hovered(), screen.rows[first])
        fire { screen.onScroll(pointer, Vec2f(0, -2)) }
        assertSame(hovered(), screen.rows[first + 1], "the wheel moved the next rule under the still pointer")
    }

    fun `game rules narrate as one widget-row list with hovered rows and margins`() = run {
        val screen = rules()
        fire { receive(gui, mapOf(minecraft("keep_inventory") to "false", minecraft("random_tick_speed") to "3")) }
        val rows = screen.rows
        assertEquals(rows.size, 4)
        val candidates = screen.narratables()
        assertEquals(candidates.size, 4)
        assertFalse(candidates.first().hovered)
        val header = rows.indexOfFirst { it is GameRulesScreen.Row.Header }
        val rule = rows.indexOfFirst { it is GameRulesScreen.Row.Rule }
        val headerElement = (rows[header] as GameRulesScreen.Row.Header).element
        val control = rows[rule].element
        val controlAt = pos(screen, control)
        val left = 427 / 2 - GameRulesScreen.ROW_WIDTH / 2
        fun point(x: Float, y: Float) { val p = Vec2f(x, y); fire { screen.onMouseMove(p, p) } }
        fun hovered() = screen.narratables().single { it.hovered }
        fun parts(): List<String> {
            val recorder = Recorder(NarrationTriggers.MOUSE)
            fire { hovered().narrate(recorder) }
            return recorder.parts
        }

        point(controlAt.x + 5, controlAt.y + 5)
        val controlParts = parts()
        assertTrue(controlParts.any { it.startsWith("TITLE gui.narrate.button(options.generic_value(") }, controlParts.toString())
        assertTrue("USAGE narration.cycle_button.usage.hovered(${t("options.on")})" in controlParts, controlParts.toString())
        assertTrue("POSITION narrator.position.list(${rule + 1}, ${rows.size})" in controlParts, controlParts.toString())
        assertTrue(controlParts.none { it.startsWith("POSITION narrator.position.object_list") }, controlParts.toString())

        point(left + 5.0f, GameRulesScreen.HEADER + 2 + GameRulesScreen.ENTRY_HEIGHT * rule + 5.0f)
        assertEquals(parts(), listOf("POSITION narrator.position.list(${rule + 1}, ${rows.size})"))

        val headerAt = pos(screen, headerElement)
        point(headerAt.x + headerElement.size.x / 2, headerAt.y + 5)
        val headerParts = parts()
        assertEquals(headerParts.first(), "TITLE ${headerElement.text.plain}")
        assertTrue("POSITION narrator.position.list(${header + 1}, ${rows.size})" in headerParts, headerParts.toString())
    }

    private fun row(screen: GameRulesScreen, path: String) = screen.rows.first { it is GameRulesScreen.Row.Rule && it.rule.id == path }.element

    fun `boolean game rules narrate the switch to the next value`() = run {
        val screen = rules()
        fire { receive(gui, mapOf(minecraft("keep_inventory") to "false")) }
        val narration = Recorder()
        fire { (row(screen, "keep_inventory") as ButtonElement).narrate(narration, true) }
        assertTrue(narration.parts.first().startsWith("TITLE gui.narrate.button(options.generic_value("), narration.parts.toString())
        assertEquals(narration.parts.last(), "USAGE narration.cycle_button.usage.focused(${t("options.on")})")
    }

    fun `game rules done and cancel`() = run {
        var screen = rules()
        fire { receive(gui, mapOf(minecraft("keep_inventory") to "false", minecraft("random_tick_speed") to "3", minecraft("pvp") to "true")) }
        press(row(screen, "keep_inventory") as ButtonElement)
        assertEquals(label(row(screen, "keep_inventory") as ButtonElement), t("options.on"))
        press(screen.done)
        assertEquals(sent(), listOf("3A 01 18 6D 69 6E 65 63 72 61 66 74 3A 6B 65 65 70 5F 69 6E 76 65 6E 74 6F 72 79 04 74 72 75 65"))
        assertTrue(top() is WorldOptionsScreen)

        fire { GameRulesScreen.open(gui) }
        screen = top() as GameRulesScreen
        sent()
        fire { receive(gui, mapOf(minecraft("keep_inventory") to "false", minecraft("random_tick_speed") to "3", minecraft("pvp") to "true")) }
        press(row(screen, "keep_inventory") as ButtonElement)
        fire { (row(screen, "random_tick_speed") as TextBoxElement).value = "10" }
        press(screen.done)
        val packet = sent().single()
        assertTrue(packet.startsWith("3A 02 "))

        fire { GameRulesScreen.open(gui) }
        screen = top() as GameRulesScreen
        sent()
        fire { receive(gui, mapOf(minecraft("keep_inventory") to "false", minecraft("pvp") to "true")) }
        press(row(screen, "keep_inventory") as ButtonElement)
        press(row(screen, "keep_inventory") as ButtonElement)
        press(screen.cancel)
        assertTrue(top() is WorldOptionsScreen)

        fire { GameRulesScreen.open(gui) }
        screen = top() as GameRulesScreen
        sent()
        fire { receive(gui, mapOf(minecraft("pvp") to "true")) }
        press(row(screen, "pvp") as ButtonElement)
        fire { screen.onEscape() }
        var confirm = top() as ConfirmScreen
        assertEquals(confirm.title.message, t("editGamerule.inGame.discardChanges.title"))
        press(confirm.noButton)
        assertTrue(top() === screen)
        assertEquals(label(row(screen, "pvp") as ButtonElement), t("options.off"))
        fire { screen.onEscape() }
        confirm = top() as ConfirmScreen
        press(confirm.yesButton)
        assertTrue(top() is WorldOptionsScreen)
        assertEquals(sent(), emptyList<String>())
    }

    fun `game rules invalid boxes`() = run {
        val screen = rules()
        fire { receive(gui, mapOf(minecraft("random_tick_speed") to "3")) }
        val box = row(screen, "random_tick_speed") as TextBoxElement
        fire { box.value = "abc" }
        assertTrue(screen.done.disabled)
        assertEquals(box.textColor, 0xFFFF0000.toInt())
        fire { screen.search.value = "a" }
        fire { screen.search.value = "" }
        val rebuilt = row(screen, "random_tick_speed") as TextBoxElement
        assertEquals(rebuilt.value, "3")
        fire { rebuilt.value = "4" }
        assertEquals(rebuilt.textColor, 0xFFE0E0E0.toInt())
        assertTrue(screen.done.disabled)

        fire { screen.close() }
        fire { GameRulesScreen.open(gui) }
        val other = top() as GameRulesScreen
        sent()
        fire { receive(gui, mapOf(minecraft("random_tick_speed") to "-5")) }
        fire { (row(other, "random_tick_speed") as TextBoxElement).value = "7" }
        assertFalse(other.done.disabled)
        press(other.done)
        assertEquals(sent(), emptyList<String>())
    }

    fun `pause menu bug and feedback links`() = run {
        fire { gui.gui.push(PauseMenu(gui)) }
        val pause = top() as PauseMenu
        for ((sprite, url) in listOf("pause_menu/bug" to "https://github.com/360900/LibreBlock/issues", "pause_menu/feedback" to "https://github.com/360900/LibreBlock/issues/new")) {
            val icon = pause.buttons.filterIsInstance<IconButtonElement>().single { it.sprite == sprite }
            assertFalse(icon.disabled)
            press(icon)
            val dialog = top() as URLConfirmationDialog
            assertEquals(dialog.url.toString(), url)
            fire { dialog.close() }
            assertTrue(top() === pause)
        }
    }

    private class FakeHost(
        @Volatile var hostDefault: Gamemodes = Gamemodes.SURVIVAL,
        override val allowCommands: Boolean = false,
        override val published: Boolean = false,
        override val publishedPort: Int? = null,
        override val commandAccess: Boolean = false,
        @Volatile override var forcedGameMode: Boolean = true,
    ) : WorldHost {
        var onRefresh: () -> Unit = {}
        override fun refresh() = onRefresh()
        val calls = CopyOnWriteArrayList<String>()
        val scopes = CopyOnWriteArrayList<HostOptionsSpec.Scope>()
        var onDifficulty: () -> Unit = {}
        override val hostName = "Player"
        val failedReads = AtomicInteger()
        override val defaultGameMode: Gamemodes get() {
            if (failedReads.getAndUpdate { maxOf(it - 1, 0) } > 0) throw IllegalStateException("host unreachable")
            return hostDefault
        }
        override fun setDifficulty(difficulty: Difficulties) { calls += "difficulty ${difficulty.name.lowercase()}"; onDifficulty() }
        override fun setAllowCommands(allow: Boolean) { calls += "allow commands $allow" }
        override fun setForcedGameMode(forced: Boolean): Boolean { calls += "forced game mode $forced"; return true }
        override fun setDefaultGameMode(mode: Gamemodes) { calls += "default ${mode.name.lowercase()}" }
        override fun setPersonalGameMode(mode: Gamemodes) { calls += "personal ${mode.name.lowercase()}" }
        override fun setCommandAccess(access: Boolean) { calls += "command access $access" }
    }

    private fun hosted(host: FakeHost, personal: Gamemodes = Gamemodes.SURVIVAL, level: Int = if (host.allowCommands) 4 else 0): WorldOptionsScreen {
        session.player.testGamemode(personal)
        session.player.permissionLevel = level
        fire { gui.gui.push(PauseMenu(gui)) }
        fire { gui.gui.push(WorldOptionsScreen(gui, host) { _, scope -> host.scopes += scope }) }
        return top() as WorldOptionsScreen
    }

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 10.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out" }
            Thread.sleep(20)
        }
    }

    private fun systemToasts(toasts: ToastsElement): List<ToastsElement.SystemToast> {
        val result = java.util.concurrent.atomic.AtomicReference<List<ToastsElement.SystemToast>>()
        check(context.rendering.runOnRenderThread {
            val visible = ToastsElement::class.java.getDeclaredField("visible").apply { isAccessible = true }.get(toasts) as List<*>
            val queue = ToastsElement::class.java.getDeclaredField("queue").apply { isAccessible = true }.get(toasts) as List<*>
            result.set(
                (visible.map { entry -> entry!!::class.java.getDeclaredField("toast").apply { isAccessible = true }.get(entry)!! } + queue.filterNotNull())
                    .filterIsInstance<ToastsElement.SystemToast>()
            )
        })
        return result.get()
    }

    private fun mode(key: String, mode: String) = "${t(key)}: ${t("selectWorld.gameMode.$mode")}"
    private fun onOff(key: String, on: Boolean) = "${t(key)}: ${t(if (on) "options.on" else "options.off")}"
    private fun tip(button: TipButton) = button.tooltipNarration?.invoke()

    fun `hosted world options layout`() = run {
        val screen = hosted(FakeHost(allowCommands = true))
        assertEquals(pos(screen, screen.widgets.first()).y, 41.0f)
        assertEquals(pos(screen, screen.defaultMode!!), Vec2f(59, 62))
        assertEquals(screen.defaultMode!!.size, Vec2f(308, 20))
        assertEquals(pos(screen, screen.personal!!), Vec2f(59, 86))
        assertEquals(pos(screen, screen.allow!!), Vec2f(59, 110))
        assertEquals(pos(screen, screen.difficulty), Vec2f(217, 110))
        assertEquals(pos(screen, screen.lock), Vec2f(347, 110))
        assertEquals(pos(screen, screen.gameRules), Vec2f(59, 134))
        val header = screen.widgets[7]
        assertEquals(pos(screen, header).y, 178.0f)
        assertEquals(header.size.y, 17.0f)
        assertEquals(pos(screen, screen.lan!!), Vec2f(59, 199))
        assertEquals(pos(screen, screen.port!!), Vec2f(217, 199))
        assertEquals(screen.port!!.size, Vec2f(150, 20))
        assertEquals(pos(screen, screen.access!!), Vec2f(59, 223))
        assertEquals(pos(screen, screen.force!!), Vec2f(217, 223))
        assertEquals(pos(screen, screen.apply), Vec2f(59, 214))
        assertEquals(pos(screen, screen.cancel), Vec2f(217, 214))

        fire { screen.onScroll(Vec2f(200, 100), Vec2f(0, -10)) }
        assertEquals(screen.scroll, 44.0)
        fire { screen.layout(427, 240) }
        assertEquals(pos(screen, screen.force!!), Vec2f(217, 179))
        assertEquals(pos(screen, screen.widgets.first()).y, -3.0f)
        assertEquals(pos(screen, screen.defaultMode!!), Vec2f(59, 18))
    }

    fun `hosted world options labels and rules`() = run {
        val host = FakeHost(hostDefault = Gamemodes.CREATIVE, allowCommands = true)
        val screen = hosted(host)
        assertEquals(label(screen.defaultMode!!), mode("options.worldOptions.game_mode", "creative"))
        assertEquals(label(screen.personal!!), mode("options.worldOptions.personal_game_mode", "survival"))
        assertEquals(label(screen.allow!!), onOff("selectWorld.allowCommands", true))
        assertEquals(label(screen.lan!!), onOff("menu.multiplayerOptions.lan", false))
        assertEquals(label(screen.access!!), onOff("options.worldOptions.guest.command_access", false))
        assertEquals(label(screen.force!!), onOff("options.worldOptions.guest.force_game_mode", true))
        assertTrue(screen.access!!.disabled)
        assertTrue(screen.force!!.disabled)
        assertEquals(tip(screen.force!!), t("options.worldOptions.guest.force_game_mode.off.scope.tooltip"))
        val narration = Recorder()
        fire {
            screen.defaultMode!!.narrate(narration, true)
            screen.lan!!.narrate(narration, true)
        }
        val gameMode = t("options.worldOptions.game_mode")
        val lan = t("menu.multiplayerOptions.lan")
        assertEquals(narration.parts, listOf(
            "TITLE gui.narrate.button(options.generic_value($gameMode, ${t("selectWorld.gameMode.creative")}))",
            "HINT ${tip(screen.defaultMode!!)}",
            "USAGE narration.cycle_button.usage.focused(options.generic_value($gameMode, ${t("selectWorld.gameMode.adventure")}))",
            "TITLE gui.narrate.button(options.generic_value($lan, ${t("options.off")}))",
            "HINT ${tip(screen.lan!!)}",
            "USAGE narration.cycle_button.usage.focused(options.generic_value($lan, ${t("options.on")}))",
        ))
        assertFalse(screen.port!!.active)
        assertEquals(screen.port!!.placeholder, t("lanServer.port"))
        assertFalse(screen.difficulty.disabled)
        assertFalse(screen.gameRules.disabled)
        assertTrue(screen.apply.disabled)

        press(screen.defaultMode!!)
        repeat(3) { press(screen.personal!!) }
        assertEquals(label(screen.personal!!), mode("options.worldOptions.personal_game_mode", "spectator"))
        press(screen.allow!!)
        assertEquals(label(screen.defaultMode!!), mode("options.worldOptions.game_mode", "creative"))
        assertEquals(label(screen.personal!!), mode("options.worldOptions.personal_game_mode", "creative"))
        assertTrue(screen.defaultMode!!.disabled)
        assertEquals(tip(screen.personal!!), t("options.worldOptions.game_mode.disabled.operator.tooltip"))
        assertFalse(screen.gameRules.disabled)
        press(screen.allow!!)
        assertFalse(screen.defaultMode!!.disabled)
        assertFalse(screen.personal!!.disabled)
        press(screen.apply)
        await { host.calls.isNotEmpty() }
        assertEquals(host.calls, listOf("personal creative"))
        assertTrue(top() is PauseMenu)
        assertTrue(host.scopes.isEmpty())
    }

    fun `hosted world options apply order and publishing`() = run {
        val host = FakeHost()
        val screen = hosted(host)
        assertTrue(screen.defaultMode!!.disabled)
        assertTrue(screen.gameRules.disabled)
        press(screen.allow!!)
        assertFalse(screen.defaultMode!!.disabled)
        assertTrue(screen.gameRules.disabled)
        press(screen.lan!!)
        assertTrue(screen.port!!.active)
        fire { screen.port!!.value = "80" }
        assertTrue(screen.apply.disabled)
        assertEquals(screen.port!!.textColor, HostOptionsSpec.INVALID_COLOR)
        fire { screen.port!!.value = "" }
        assertFalse(screen.apply.disabled)
        assertEquals(screen.port!!.textColor, HostOptionsSpec.VALID_COLOR)
        val hint = screen.port!!.placeholder.toInt()
        press(screen.access!!)
        assertEquals(label(screen.force!!), onOff("options.worldOptions.guest.force_game_mode", false))
        repeat(2) { press(screen.defaultMode!!) }
        press(screen.personal!!)
        press(screen.apply)
        await { host.scopes.isNotEmpty() }
        assertEquals(host.calls, listOf("allow commands true", "forced game mode false", "default adventure", "personal creative", "command access true"))
        assertEquals(host.scopes.single(), HostOptionsSpec.Scope(false, hint))
        assertTrue(top() is PauseMenu)
    }

    fun `guest command access tooltip explains why forced game mode is disabled`() = run {
        val screen = hosted(FakeHost(allowCommands = true, published = true, publishedPort = 51234))
        assertFalse(screen.force!!.disabled)
        press(screen.access!!)
        assertTrue(screen.force!!.disabled)
        assertEquals(tip(screen.force!!), "Turn off guest command access to force a game mode.")
    }

    fun `hosted world options on a published world`() = run {
        val host = FakeHost(published = true, publishedPort = 51234)
        var screen = hosted(host)
        assertEquals(screen.port!!.value, "51234")
        assertEquals(label(screen.lan!!), onOff("menu.multiplayerOptions.lan", true))
        assertFalse(screen.force!!.disabled)
        press(screen.lan!!)
        assertEquals(screen.port!!.value, "")
        assertFalse(screen.apply.disabled)
        press(screen.lan!!)
        assertEquals(screen.port!!.value, "51234")
        assertTrue(screen.apply.disabled)
        press(screen.lock)
        press(screen.apply)
        val popup = top() as PopupScreen
        press(popup.buttons[1])
        assertTrue(top() === screen)
        assertTrue(screen.lock.locked)
        assertEquals(screen.port!!.value, "51234")
        fire { screen.close() }

        screen = hosted(host)
        press(screen.lan!!)
        press(screen.apply)
        await { host.scopes.isNotEmpty() }
        assertEquals(host.scopes.single(), HostOptionsSpec.Scope(true, null))
        assertEquals(host.calls, emptyList<String>())
    }

    fun `hosted world options take the host values read after opening and after a scope change`() = run {
        val host = FakeHost(allowCommands = true, published = true, publishedPort = 51234)
        host.onRefresh = { host.forcedGameMode = false }
        val screen = hosted(host)
        await { label(screen.force!!) == onOff("options.worldOptions.guest.force_game_mode", false) }
        assertTrue(screen.apply.disabled)
        host.onRefresh = { host.forcedGameMode = true }
        press(screen.lan!!)
        press(screen.lan!!)
        await { label(screen.force!!) == onOff("options.worldOptions.guest.force_game_mode", true) }
        assertFalse(screen.apply.disabled)
        press(screen.apply)
        await { host.calls.isNotEmpty() }
        assertEquals(host.calls, listOf("forced game mode true"))
    }

    /** Spec ui/lan-host statement 10: the host player changes the difficulty without operator level, so the host sets it instead of a packet the server would ignore. */
    fun `hosted world options hand the difficulty to the host`() = run {
        val host = FakeHost(allowCommands = false)
        val screen = hosted(host, level = 0)
        assertFalse(screen.difficulty.disabled)
        sent()
        press(screen.difficulty)
        press(screen.apply)
        await { host.calls.isNotEmpty() }
        assertEquals(host.calls, listOf("difficulty hard"))
        assertEquals(sent(), emptyList<String>())
        assertTrue(top() is PauseMenu)
    }

    fun `hosted world options send the lock after the host sets the difficulty`() = run {
        val host = FakeHost(allowCommands = true)
        val screen = hosted(host)
        sent()
        host.onDifficulty = { host.calls += "sent ${sent()}" }
        press(screen.difficulty)
        press(screen.lock)
        press(screen.apply)
        press((top() as PopupScreen).buttons[0])
        val lock = mutableListOf<String>()
        await { lock.addAll(sent()); lock.isNotEmpty() }
        assertEquals(host.calls, listOf("difficulty hard", "sent []"))
        assertEquals(lock, listOf("1D 01"))
    }

    fun `low disk warning shows and replaces one system toast`() = run {
        val packet = LowDiskSpaceWarningS2CP(PlayInByteBuffer(ByteArray(0), session))
        packet.handle(session)
        val toasts = gui.hud!![ToastsElement]!!.layout
        await { toasts.shown + toasts.waiting == 1 }
        val toast = systemToasts(toasts).single()
        assertEquals(toast.title.message, t("chunk.toast.lowDiskSpace"))
        assertEquals(toast.message!!.message, t("chunk.toast.lowDiskSpace.description"))
        packet.handle(session)
        frames()
        await { toasts.shown + toasts.waiting == 1 }
        assertEquals(systemToasts(toasts).single().title.message, t("chunk.toast.lowDiskSpace"))
    }

    private class FakeRuntime(private val root: java.nio.file.Path, private vararg val options: String, private val created: (ServerHandle) -> Unit) : SingleplayerRuntime {
        override fun resolve(gameVersion: String) = RuntimeManifest(
            gameVersion = gameVersion,
            java = 25,
            server = RuntimeAsset("server.jar", "https://example.org/server.jar"),
            fabric = RuntimeManifest.Fabric("0.20.1", "net.fabricmc.loader.impl.launch.knot.KnotServer"),
        )

        override fun install(manifest: RuntimeManifest, progress: (OwnText) -> Unit): InstalledRuntime {
            val directory = Files.createDirectories(root.resolve("runtime"))
            return InstalledRuntime(manifest, Files.writeString(directory.resolve("server.jar"), "server"), Files.createDirectories(directory.resolve("unpacked")), emptyList(), emptyList())
        }

        override fun server(directory: java.nio.file.Path, config: ServerConfig, runtime: InstalledRuntime): ServerHandle {
            val command = listOf(FabricServer.java().toString(), "-cp", System.getProperty("java.class.path"), FakeServer::class.java.name, *options)
            return FabricServer(directory, config, runtime, command = command, readyTimeout = 30.seconds).also(created)
        }
    }

    fun `a rule set in the rules screen wins over a chosen one that is still pending`() = run {
        val previousPath = ProfileOptions.path
        val previousSaving = ProfileOptions.saving
        val configRoot = Files.createTempDirectory("libreblock-pending-rules-config")
        val dataRoot = Files.createTempDirectory("libreblock-pending-rules-data")
        ProfileOptions.path = configRoot
        ProfileOptions.saving = false
        val store = WorldStore(dataRoot, SingleplayerProfileManager()).also { it.load() }
        val world = store.create(SingleplayerWorld(name = "Pending rules", creation = CreationSettings(gameRules = mapOf("minecraft:keep_inventory" to true, "minecraft:pvp" to false))))
        lateinit var server: ServerHandle
        fun manager(vararg options: String) = SingleplayerManager(store, FakeRuntime(dataRoot, "--management", "--level", *options) { server = it }, accepted = { true }, javaVersion = 25, gameVersion = "26.4")
        var manager = manager("--rules-unsaved")
        try {
            manager.start(world, "Player")
            assertEquals(world.creation?.gameRules?.keys, setOf("minecraft:keep_inventory", "minecraft:pvp"))
            SingleplayerSessions.attach(session, manager)
            val screen = rules()
            fire { receive(gui, mapOf(minecraft("keep_inventory") to "true", minecraft("pvp") to "false")) }
            press(row(screen, "keep_inventory") as ButtonElement)
            press(screen.done)
            assertEquals(sent().size, 1)
            assertEquals(store.get(world.id)!!.creation?.gameRules, mapOf<String, Any>("minecraft:pvp" to false))
            manager.stop()

            manager = manager()
            manager.start(world, "Player")
            await { server.logTail.any { "gamerules/update" in it && "minecraft:pvp" in it } }
            assertFalse(server.logTail.any { "gamerules/update" in it && "minecraft:keep_inventory" in it })
        } finally {
            manager.stop()
            SingleplayerSessions.detach(session)
            ProfileOptions.path = previousPath
            ProfileOptions.saving = previousSaving
            configRoot.toFile().deleteRecursively()
            dataRoot.toFile().deleteRecursively()
        }
    }

    /** Host notices for chunk load and save failures are system toasts with red titles. */
    fun `host chunk failures show red system toasts and replace each other`() = run {
        val previousPath = ProfileOptions.path
        val previousSaving = ProfileOptions.saving
        val configRoot = Files.createTempDirectory("libreblock-host-notices-config")
        val dataRoot = Files.createTempDirectory("libreblock-host-notices-data")
        ProfileOptions.path = configRoot
        ProfileOptions.saving = false
        val store = WorldStore(dataRoot, SingleplayerProfileManager()).also { it.load() }
        val world = store.create(SingleplayerWorld(name = "Host notices"))
        lateinit var server: ServerHandle
        val runtime = FakeRuntime(dataRoot, "--management", "--level", "--stop-failure") { server = it }
        val manager = SingleplayerManager(store, runtime, accepted = { true }, javaVersion = 25, gameVersion = "26.4")
        try {
            manager.start(world, "Player")
            val toasts = gui.hud!![ToastsElement]!!.layout
            val lowDisk = LowDiskSpaceWarningS2CP(PlayInByteBuffer(ByteArray(0), session))
            lowDisk.handle(session)
            lowDisk.handle(session)
            await { systemToasts(toasts).singleOrNull()?.title?.message == t("chunk.toast.lowDiskSpace") }

            server.console("emit [19:13:07] [Server thread/ERROR]: Failed to load chunk 3,-7")
            val loadTitle = t("chunk.toast.loadFailure", "[3, -7]")
            await { systemToasts(toasts).any { it.title.message == loadTitle } }
            val loaded = systemToasts(toasts).single { it.title.message == loadTitle }
            assertEquals(loaded.message!!.message, t("chunk.toast.checkLog"))
            assertTrue(TextVisit.styledPieces(loaded.title).all { it.color == ChatColors.RED })

            server.console("emit [19:16:48] [IO-Worker-1/ERROR]: Failed to save chunk 0,12")
            val saveTitle = t("chunk.toast.saveFailure", "[0, 12]")
            await { systemToasts(toasts).any { it.title.message == saveTitle } }
            val current = systemToasts(toasts)
            assertEquals(current.size, 2)
            assertEquals(current.map { it.title.message }.toSet(), setOf(t("chunk.toast.lowDiskSpace"), saveTitle))

            manager.stop()
            val finalTitle = t("chunk.toast.saveFailure", "[9, -4]")
            await { systemToasts(toasts).any { it.title.message == finalTitle } }
            val final = systemToasts(toasts).single { it.title.message == finalTitle }
            assertEquals(final.message!!.message, t("chunk.toast.checkLog"))
            assertEquals(systemToasts(toasts).map { it.title.message }.toSet(), setOf(t("chunk.toast.lowDiskSpace"), finalTitle))
        } finally {
            manager.stop()
            ProfileOptions.path = previousPath
            ProfileOptions.saving = previousSaving
            configRoot.toFile().deleteRecursively()
            dataRoot.toFile().deleteRecursively()
        }
    }

    fun `publishing to LAN starts one key preparation`() = run {
        val manager = SingleplayerManager::class.java.allocate(); var fetches = 0
        session.player.keyManagement.manager = org.libreblock.data.entities.entities.player.local.ProfileKeyManager({ fetches++; null }, null, { java.time.Instant.now() }, Runnable::run)
        fire { HostedWorld.changeScope(gui, manager, HostOptionsSpec.Scope(false, org.libreblock.singleplayer.LanHost.freePort())) }
        assertEquals(fetches, 1)
    }

    fun `unpublishing keeps social state and a port change restarts it`() = run {
        val manager = SingleplayerManager::class.java.allocate()
        val id = session.player.uuid
        session.social.seen[id] = "Player"
        fire { HostedWorld.changeScope(gui, manager, HostOptionsSpec.Scope(true, null)) }
        assertEquals(session.social.seen[id], "Player")
        fire { HostedWorld.changeScope(gui, manager, HostOptionsSpec.Scope(true, 12345)) }
        assertNull(session.social.seen[id])
    }

    fun `a host default game mode change reaches the open world options`() = run {
        val host = FakeHost(allowCommands = true, hostDefault = Gamemodes.CREATIVE)
        val screen = hosted(host)
        press(screen.allow!!)
        assertTrue(screen.defaultMode!!.disabled)
        assertEquals(tip(screen.defaultMode!!), t("options.worldOptions.game_mode.disabled.operator.tooltip"))
        host.hostDefault = Gamemodes.ADVENTURE
        await { label(screen.defaultMode!!) == mode("options.worldOptions.game_mode", "adventure") }
        assertTrue(screen.defaultMode!!.disabled)
        assertEquals(tip(screen.defaultMode!!), t("options.worldOptions.game_mode.tooltip"))
        press(screen.allow!!)
        press(screen.allow!!)
        assertEquals(tip(screen.defaultMode!!), t("options.worldOptions.game_mode.disabled.operator.tooltip"))
    }

    fun `a failed host read does not stop the default game mode polling`() = run {
        val host = FakeHost(allowCommands = true, hostDefault = Gamemodes.CREATIVE)
        val screen = hosted(host)
        host.failedReads.set(2)
        await { host.failedReads.get() == 0 }
        host.hostDefault = Gamemodes.ADVENTURE
        await { label(screen.defaultMode!!) == mode("options.worldOptions.game_mode", "adventure") }
    }

    fun `hosted world options host notices`() = run {
        val host = FakeHost(allowCommands = false)
        val screen = hosted(host, level = 0)
        fire { WorldOptionsScreen.personalGameModeChanged(gui, Gamemodes.CREATIVE) }
        assertEquals(label(screen.personal!!), mode("options.worldOptions.personal_game_mode", "creative"))
        assertTrue(screen.personal!!.disabled)
        assertEquals(tip(screen.personal!!), t("options.worldOptions.personal_game_mode.tooltip"))
        assertTrue(screen.apply.disabled)
        fire { EntityEventHandler.handle(session, session.player, 26) }
        assertTrue(top() === screen)
        assertFalse(screen.gameRules.disabled)
        assertFalse(screen.personal!!.disabled)
        fire { EntityEventHandler.handle(session, session.player, 24) }
        assertTrue(top() === screen)
        assertTrue(screen.gameRules.disabled)
        assertTrue(screen.apply.disabled)
    }

    fun `pause menu on a hosted world`() = run {
        val manager = SingleplayerManager::class.java.allocate()
        SingleplayerSessions.attach(session, manager)
        fire { gui.gui.push(PauseMenu(gui)) }
        var pause = top() as PauseMenu
        var players = pause.buttons.filterIsInstance<IconButtonElement>().single { it.sprite == "pause_menu/other_players" }
        assertTrue(players.disabled)
        assertEquals(players.tooltip!!.message, t("menu.other_players.no_players"))
        assertEquals(label(pause.buttons.last() as ButtonElement), t("menu.returnToMenu"))
        assertTrue(SingleplayerSessions.pausable(session))
        assertFalse(ScreenSpec.pauseShowsMenu(SingleplayerSessions.pausable(session), true))
        fire { pause.close() }

        manager::published.forceSet(true)
        fire { gui.gui.push(PauseMenu(gui)) }
        pause = top() as PauseMenu
        players = pause.buttons.filterIsInstance<IconButtonElement>().single { it.sprite == "pause_menu/other_players" }
        assertFalse(players.disabled)
        val narration = Recorder()
        fire { players.narrate(narration, true) }
        assertEquals(narration.parts.first(), "TITLE gui.narrate.button(menu.other_players)")
        assertTrue(SingleplayerSessions.multiplayer(session))
        assertTrue(ScreenSpec.pauseShowsMenu(SingleplayerSessions.pausable(session), true))
    }

    private fun receive(gui: GUIRenderer, values: Map<ResourceLocation, String>) {
        (gui.gui.screens.firstOrNull() as? GameRulesScreen)?.receive(values)
    }
}
