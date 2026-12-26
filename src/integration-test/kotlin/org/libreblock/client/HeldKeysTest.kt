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

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.entities.block.redstone.command.CommandBlockEditor
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementsScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.PlayerInventoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.CommandBlockScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Keys that stay down: the window sends one press, then repeats, then one release. */
@Test(groups = ["rendering"])
class HeldKeysTest {

    private class Fixture(val client: Client, val play: PlaySession) {
        val context get() = client.context
        val renderer get() = context.renderer[GUIRenderer]!!
        val top get() = renderer.gui.screens.firstOrNull()

        fun run(action: (GUIRenderer) -> Unit) = context.rendering.runOnRenderThread { action(renderer) }
        fun key(code: KeyCodes, change: KeyChangeTypes) = run { context.events.fire(KeyInputEvent(context, code, change)) }

        /** Runs [action] before anything ticks. */
        fun frame(action: () -> Unit) {
            var result: Result<Unit>? = null
            run { result = runCatching(action) }
            result!!.getOrThrow()
        }

        /** Opens the screens whose keys were pressed, as the next tick does. */
        fun tick() = run {
            play.camera.interactions.earlyScreenKeys()
            play.camera.interactions.lateScreenKeys()
        }

        fun await(what: String, condition: () -> Boolean) {
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (!condition()) {
                check(!timeout.hasPassedNow()) { "Timed out: $what, open: ${renderer.gui.screens}" }
                Thread.sleep(10)
            }
        }

        /** The key opens [screen] at the press and closes and opens it by turns with every repeat. */
        fun togglesWhileHeld(code: KeyCodes, screen: KClass<*>) {
            key(code, KeyChangeTypes.PRESS)
            for (turn in 1..2) {
                await("$screen opens, turn $turn") { tick(); screen.isInstance(top) }
                key(code, KeyChangeTypes.REPEAT)
                tick()
                assertNull(top, "turn $turn")
                key(code, KeyChangeTypes.REPEAT)
            }
            await("$screen opens again") { tick(); screen.isInstance(top) }
            key(code, KeyChangeTypes.RELEASE)
            assertTrue(screen.isInstance(top))
            run { it.gui.clear() }
        }
    }

    private fun play(test: Fixture.() -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        var session: PlaySession? = null
        try {
            client.start(audio = false, assets = false)
            val play = createSession().also { session = it }
            play::assets.forceSet(AssetsLoader.create(play.profiles.resources, play.version))
            play.assets.load()
            play::error.forceSet(DataObserver(null))
            play.state = PlaySessionStates.LOADING
            client.connect({ play }, starter = {})
            play.state = PlaySessionStates.PLAYING
            Fixture(client, play).apply { await("play") { client.state == ClientStates.PLAYING && context.session === play && renderer.gui.screens.isEmpty() } }.test()
        } finally {
            client.stop()
            session?.assets?.unload()
        }
    }

    fun `a held screen key opens and closes its screen by turns`() = play {
        togglesWhileHeld(KeyCodes.KEY_E, PlayerInventoryScreen::class)
        togglesWhileHeld(KeyCodes.KEY_L, AdvancementsScreen::class)
        togglesWhileHeld(KeyCodes.KEY_P, SocialInteractionsScreen::class)
    }

    fun `held Control and Tab step through the social tabs`() = play {
        run { SocialInteractionsScreen.open(it, false) }
        fun tab() = (SocialInteractionsScreen::class.java.getDeclaredField("tab").apply { isAccessible = true }.get(top) as Enum<*>).ordinal
        key(KeyCodes.KEY_LEFT_CONTROL, KeyChangeTypes.PRESS)
        key(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(tab(), 1)
        key(KeyCodes.KEY_TAB, KeyChangeTypes.REPEAT)
        assertEquals(tab(), 2)
        key(KeyCodes.KEY_TAB, KeyChangeTypes.REPEAT)
        assertEquals(tab(), 0)
    }

    fun `held Escape closes one screen per repeat and then pauses`() = play {
        run {
            it.gui.push(AdvancementsScreen(it))
            it.gui.push(PlayerInventoryScreen(it, play.player.items.inventory))
        }
        key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        assertTrue(top is AdvancementsScreen, "$top")
        key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.REPEAT)
        assertNull(top)
        key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.REPEAT)
        assertTrue(top is PauseMenu, "$top")
        key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.REPEAT)
        assertNull(top)
        run { it.gui.push(PlayerInventoryScreen(it, play.player.items.inventory)) }
        key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.REPEAT)
        assertNull(top)
    }

    fun `a command block takes held keys, its suggestions only the first Escape`() = play {
        play.commandDispatcher = CommandDispatcher(CommandNode26.Root().apply { addChild(CommandNode26.Literal("give", executable = true)) })
        val state = play.registries.block[minecraft("command_block")]?.states?.default ?: TestBlocks.TestBlock(minecraft("command_block")).states.default
        val entity = CommandBlockEntity(play, BlockPosition(0, 0, 0), state)
        frame { // the block is not in the world, so the next tick closes the screen
            run { it.gui.push(CommandBlockScreen(it, entity, CommandBlockEditor(play, entity))) }
            val screen = top as CommandBlockScreen
            assertNotNull(screen.suggestionNarration())
            key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
            assertTrue(top === screen, "$top")
            assertNull(screen.suggestionNarration())
            key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.REPEAT)
            assertNull(top)
            key(KeyCodes.KEY_ESCAPE, KeyChangeTypes.RELEASE)

            run { it.gui.push(CommandBlockScreen(it, entity, CommandBlockEditor(play, entity))) }
            val again = top as CommandBlockScreen
            for (change in listOf(KeyChangeTypes.PRESS, KeyChangeTypes.RELEASE)) key(KeyCodes.KEY_ESCAPE, change)
            assertTrue(top === again)
            for (change in listOf(KeyChangeTypes.PRESS, KeyChangeTypes.RELEASE)) key(KeyCodes.KEY_ESCAPE, change)
            assertNull(top)
        }
    }
}
