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
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.frame.LostFocusPause
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.PlayerInventoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ControlsSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.KeyBindsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.container.ContainerClickC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP.Actions
import org.libreblock.util.MonotonicClock
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture

/** Focus loss, dragging a carried stack and repeated keys, with the events the window library sends. */
@Test(groups = ["rendering"])
class FocusDragRepeatTest {

    private class Harness(val context: RenderContext, val renderer: GUIRenderer, val session: PlaySession) {
        val gui get() = renderer.gui
        val window get() = context.window as DummyWindow
        val controls get() = context.environment.profiles.controls
        val interactions get() = session.camera.interactions
        val forward get() = libreblock("move_forward") in context.input.bindings
        private val held = LinkedHashSet<KeyCodes>()

        fun <T> run(action: () -> T): T {
            val result = arrayOfNulls<Any>(1)
            context.rendering.runOnRenderThread { result[0] = action() }
            DialogFlowHarness.awaitFrames(context)
            @Suppress("UNCHECKED_CAST")
            return result[0] as T
        }

        fun fire(code: KeyCodes, change: KeyChangeTypes) {
            if (change == KeyChangeTypes.RELEASE) held -= code else held += code
            context.events.fire(KeyInputEvent(context, code, change))
        }

        fun press(code: KeyCodes) = run { fire(code, KeyChangeTypes.PRESS) }
        fun repeat(code: KeyCodes) = run { fire(code, KeyChangeTypes.REPEAT) }
        fun release(code: KeyCodes) = run { fire(code, KeyChangeTypes.RELEASE) }

        /** The window library reports everything held as released, after the focus loss. */
        fun loseFocus() = run {
            window.focused = false
            for (code in held.toList()) fire(code, KeyChangeTypes.RELEASE)
        }

        fun focus() = run { window.focused = true }

        fun tick() = run { interactions.tick() }

        fun awaitPause() {
            val end = MonotonicClock.millis + LostFocusPause.DELAY * 2
            while (MonotonicClock.millis <= end) DialogFlowHarness.awaitFrames(context, 1)
        }

        fun sent(): List<C2SPacket> = generateSequence { (session.connection as TestNetwork).take() as C2SPacket? }.toList()
        fun actions() = sent().filterIsInstance<PlayerActionC2SP>().map { it.action }

        fun item(name: String, count: Int = 1) = ItemStack(session.registries.item[minecraft(name)]!!, count = count)

        fun chest(carried: Int): ContainerScreen<*> {
            run {
                val chest = ContainerTestUtil.createChest(session, 5)
                chest.floating = item("stone", carried)
                session.player.items.openFromServer(chest)
            }
            sent()
            return gui.screens.single() as ContainerScreen<*>
        }

        fun move(position: Vec2f) = context.events.fire(MouseMoveEvent(context, position = position * renderer.guiScale, delta = Vec2f(1.0f, 0.0f)))
        fun point(screen: ContainerScreen<*>, index: Int, shift: Float = 0.0f) = run { move(position(screen, index, shift)) }
        fun position(screen: ContainerScreen<*>, index: Int, shift: Float = 0.0f): Vec2f {
            val slot = screen.container.slots.first { it.index == index }
            return Vec2f(screen.left + slot.x + 8.0f + shift, screen.top + slot.y + 8.0f)
        }

        fun outside() = run { move(Vec2f(1.0f, 1.0f)) }

        fun left(screen: ContainerScreen<*>, index: Int) {
            point(screen, index)
            press(KeyCodes.MOUSE_BUTTON_LEFT)
        }
    }

    private fun play(pause: Boolean = false, test: Harness.() -> Unit) = DialogFlowHarness.withPlay { context, gui, session ->
        val harness = Harness(context, gui, session)
        harness.run {
            context.environment.profiles.controls.pauseOnLostFocus = pause
            harness.window.focused = true
            session.world.loaded = true
        }
        harness.test()
    }

    private fun Container.counts(vararg slots: Int) = slots.map { this[it]?.count ?: 0 }

    fun `a movement key is up from the tick after the focus loss and stays up`() = play {
        press(KeyCodes.KEY_W)
        assertTrue(forward)
        assertTrue(session.player.pressed!!.forward)
        val pressed = run {
            window.focused = false
            fire(KeyCodes.KEY_W, KeyChangeTypes.RELEASE)
            context.input.sample() // before the ticks of the frame
            session.player.pressed!!.forward
        }
        assertFalse(pressed)
        focus()
        assertFalse(forward)
        assertFalse(session.player.pressed!!.forward)
        assertEquals(gui.screens, emptyList<Any>())
        repeat(KeyCodes.KEY_W) // the library reports a key that is still held
        assertTrue(forward)
        release(KeyCodes.KEY_W)
    }

    fun `a movement key held over the pause screen is read when it closes`() = play(pause = true) {
        press(KeyCodes.KEY_W)
        loseFocus()
        awaitPause()
        val pause = gui.screens.single() as PauseMenu
        focus()
        press(KeyCodes.KEY_W)
        assertFalse(forward)
        assertSame(gui.screens.single(), pause)
        run { gui.pop() }
        assertEquals(gui.screens, emptyList<Any>())
        assertTrue(forward)
    }

    private fun Harness.drawBow() {
        press(KeyCodes.MOUSE_BUTTON_RIGHT)
        run {
            session.player.items.inventory.setHotbarSlot(value = item("bow"))
            interactions.use.startUsing(Hands.MAIN, session.player.items.inventory[Hands.MAIN])
        }
        assertTrue(interactions.useDown)
        sent()
    }

    fun `a bow drawn in hold mode fires at the focus loss`() = play(pause = true) {
        drawBow()
        loseFocus()
        tick()
        assertEquals(actions(), listOf(Actions.RELEASE_ITEM))
        assertNull(session.player.using)
        awaitPause()
        assertTrue(gui.screens.single() is PauseMenu)
        assertEquals(actions(), emptyList<Actions>())
    }

    fun `a bow drawn in toggle mode is cancelled by the pause`() = play(pause = true) {
        controls.toggle.use = true
        drawBow()
        val before = run {
            window.focused = false
            fire(KeyCodes.MOUSE_BUTTON_RIGHT, KeyChangeTypes.RELEASE)
            interactions.tick()
            Pair(interactions.useDown, actions())
        }
        assertEquals(before, Pair(true, emptyList<Actions>()))
        awaitPause()
        assertTrue(gui.screens.single() is PauseMenu)
        assertEquals(actions(), listOf(Actions.CANCEL_ITEM_USE))
        focus()
        run { gui.pop() }
        assertFalse(interactions.useDown)
    }

    fun `a toggled sneak outlasts a short focus loss`() = play(pause = true) {
        controls.toggle.sneak = true
        press(KeyCodes.KEY_LEFT_SHIFT)
        release(KeyCodes.KEY_LEFT_SHIFT)
        run {
            assertTrue(libreblock("move_sneak") in context.input.bindings)
            window.focused = false
        }
        assertTrue(session.player.pressed!!.sneak)
        focus()
        assertTrue(libreblock("move_sneak") in context.input.bindings)
        assertEquals(gui.screens, emptyList<Any>())
    }

    fun `a drag is committed by the focus loss wherever the pointer is`() = play {
        val screen = chest(5)
        left(screen, 0)
        point(screen, 1)
        point(screen, 2)
        point(screen, 3)
        outside()
        loseFocus()
        assertEquals(screen.container.counts(0, 1, 2, 3), listOf(0, 1, 1, 1))
        assertEquals(screen.container.floating?.count, 2)
    }

    fun `the pressed slot joins only when the pointer still is over it`() = play {
        val screen = chest(64)
        left(screen, 0)
        point(screen, 3)
        assertEquals(screen.input.dragSlots.map { it.index }, listOf(3))
        release(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.container.counts(0, 3), listOf(0, 64))
        assertNull(screen.container.floating)
    }

    fun `a motion inside the pressed slot collects it`() = play {
        val screen = chest(64)
        left(screen, 0)
        point(screen, 0, 2.0f)
        point(screen, 3)
        release(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.container.counts(0, 3), listOf(32, 32))
    }

    fun `one frame collects the slot under its last position only`() = play {
        val screen = chest(64)
        left(screen, 0)
        run { for (index in 0..5) move(position(screen, index)) }
        assertEquals(screen.input.dragSlots.map { it.index }, listOf(5))
        run { gui.pop() }
    }

    fun `a full slot of the same item counts in the division`() = play {
        val screen = chest(10)
        run { screen.container.setItem(1, item("stone", 64)) }
        left(screen, 0)
        point(screen, 0, 2.0f)
        point(screen, 1)
        point(screen, 2)
        release(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.container.counts(0, 1, 2), listOf(3, 64, 3))
        assertEquals(screen.container.floating?.count, 4)
    }

    fun `three items reach the first three of five slots`() = play {
        val screen = chest(3)
        left(screen, 0)
        point(screen, 0, 2.0f)
        for (index in 1..4) point(screen, index)
        release(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.container.counts(0, 1, 2, 3, 4), listOf(1, 1, 1, 0, 0))
        assertNull(screen.container.floating)
    }

    fun `a collected slot leaves when the server fills it with something else`() = play {
        val screen = chest(9)
        left(screen, 0)
        point(screen, 0, 2.0f)
        point(screen, 1)
        point(screen, 2)
        assertEquals(screen.input.carriedCount(), 0)
        run { screen.container.setItem(1, item("dirt")) }
        assertEquals(screen.input.dragSlots.map { it.index }, listOf(0, 2))
        assertEquals(screen.input.dragSlots.map { screen.input.preview(it) }, listOf(4, 4))
        assertEquals(screen.input.carriedCount(), 1)
        release(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.container.counts(0, 1, 2), listOf(4, 1, 4))
    }

    fun `another button cancels the drag and collects nothing more`() = play {
        val screen = chest(10)
        left(screen, 0)
        point(screen, 1)
        press(KeyCodes.MOUSE_BUTTON_RIGHT)
        release(KeyCodes.MOUSE_BUTTON_RIGHT)
        point(screen, 2)
        release(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(sent().filterIsInstance<ContainerClickC2SP>(), emptyList<Any>())
        assertEquals(screen.container.floating?.count, 10)
    }

    fun `an unfocused window collects no slots`() = play {
        val screen = chest(10)
        left(screen, 0)
        run { window.focused = false }
        point(screen, 1)
        assertTrue(screen.input.dragSlots.isEmpty())
        focus()
        release(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.container.counts(0, 1), listOf(0, 10))
    }

    /** A paste of the open screen whose text is on its way. */
    private fun Harness.paste(inserted: (String) -> Unit = {}): CompletableFuture<String?> {
        val request = CompletableFuture<String?>()
        run { context.input.pendingPaste.start(request, inserted) }
        return request
    }

    /** Whether forward is down once the server closed the open menu, before the next tick. */
    private fun Harness.closeByServer(): Boolean = run {
        session.player.items.closeFromServer(session.player.items.opened!!.id)
        context.queue.work()
        assertEquals(gui.screens, emptyList<Any>())
        assertFalse(context.input.pendingPaste.waiting)
        forward
    }

    private fun Harness.answer(request: CompletableFuture<String?>) = run { request.complete("text") }

    fun `a movement key let go during a paste is up when the server closes the screen`() = play {
        press(KeyCodes.KEY_W)
        assertTrue(forward)
        chest(1)
        assertFalse(forward)
        paste()
        release(KeyCodes.KEY_W)
        assertTrue(context.input.pendingPaste.waiting)
        assertFalse(closeByServer())
        assertFalse(session.player.pressed!!.forward)
    }

    fun `a movement key pressed during a paste is down when the server closes the screen`() = play {
        chest(1)
        paste()
        press(KeyCodes.KEY_W)
        press(KeyCodes.KEY_S)
        release(KeyCodes.KEY_S)
        assertTrue(closeByServer())
        assertFalse(libreblock("move_backwards") in context.input.bindings)
        assertTrue(session.player.pressed!!.forward)
        release(KeyCodes.KEY_W)
        assertFalse(forward)
    }

    fun `a movement key let go during a paste stays up when the screen closes after it`() = play {
        press(KeyCodes.KEY_W)
        chest(1)
        val request = paste()
        repeat(KeyCodes.KEY_W)
        loseFocus()
        answer(request)
        focus()
        assertFalse(closeByServer())
        assertFalse(session.player.pressed!!.forward)
    }

    fun `what waited for a paste acts before the ticks of its frame`() = play {
        chest(1)
        val request = paste()
        press(KeyCodes.KEY_ENTER)
        run {
            request.complete("text")
            context.input.sample()
            assertFalse(context.input.pendingPaste.waiting)
            assertTrue(context.input.isKeyDown(KeyCodes.KEY_ENTER))
        }
    }

    fun `a drag during a paste collects one slot per frame and is committed by the focus loss`() = play {
        val screen = chest(10)
        val request = paste()
        left(screen, 0)
        point(screen, 1)
        run { for (index in 2..4) move(position(screen, index)) }
        loseFocus()
        assertEquals(screen.container.counts(0, 1, 2, 3, 4), listOf(0, 0, 0, 0, 0))
        answer(request)
        assertEquals(screen.container.counts(0, 1, 2, 3, 4), listOf(0, 5, 0, 0, 5))
        assertNull(screen.container.floating)
    }

    fun `motion of an unfocused window during a paste collects no slot`() = play {
        val screen = chest(10)
        val request = paste()
        left(screen, 0)
        run { window.focused = false }
        point(screen, 1)
        focus()
        answer(request)
        assertTrue(screen.input.dragSlots.isEmpty())
        release(KeyCodes.MOUSE_BUTTON_LEFT)
        assertEquals(screen.container.counts(0, 1), listOf(0, 10))
    }

    fun `a repeated escape leaves the paste out and closes the screen`() = play {
        chest(1)
        val inserted = ArrayList<String>()
        val request = paste { inserted += it }
        repeat(KeyCodes.KEY_ESCAPE)
        assertEquals(gui.screens, emptyList<Any>())
        answer(request)
        assertEquals(inserted, emptyList<String>())
    }

    fun `without a screen no paste holds the keys of the player`() = play {
        paste()
        press(KeyCodes.KEY_W)
        assertTrue(forward)
        release(KeyCodes.KEY_W)
        assertFalse(forward)
    }

    private fun Harness.held(count: Int) {
        run { session.player.items.inventory.setHotbarSlot(value = item("stone", count)) }
        sent()
    }

    private val Harness.heldCount get() = session.player.items.inventory[Hands.MAIN]?.count ?: 0

    fun `every repeat of the drop key drops one item in the next tick`() = play {
        press(KeyCodes.KEY_Q)
        tick()
        held(10)
        repeat(3) { repeat(KeyCodes.KEY_Q) }
        tick()
        assertEquals(heldCount, 7)
        assertEquals(actions(), List(3) { Actions.DROP_ITEM })
    }

    fun `with control the first drop empties the slot and all are sent`() = play {
        press(KeyCodes.KEY_Q)
        tick()
        held(10)
        press(KeyCodes.KEY_LEFT_CONTROL)
        repeat(3) { repeat(KeyCodes.KEY_Q) }
        tick()
        assertEquals(heldCount, 0)
        assertEquals(actions(), List(3) { Actions.DROP_ITEM_STACK })
    }

    fun `a held inventory key opens and closes by turns`() = play {
        press(KeyCodes.KEY_E)
        tick()
        assertTrue(gui.screens.single() is PlayerInventoryScreen)
        repeat(KeyCodes.KEY_E)
        tick()
        assertEquals(gui.screens, emptyList<Any>())
        repeat(KeyCodes.KEY_E)
        tick()
        assertTrue(gui.screens.single() is PlayerInventoryScreen)
    }

    fun `a binding on the screenshot key acts on its repeats only`() = play {
        run { controls.bindings[libreblock("drop_item")] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_F2)) }
        held(10)
        press(KeyCodes.KEY_F2)
        tick()
        assertEquals(heldCount, 10)
        assertEquals(actions(), emptyList<Actions>())
        for (drops in 1..2) {
            repeat(KeyCodes.KEY_F2)
            tick()
            assertEquals(heldCount, 10 - drops)
            assertEquals(actions(), listOf(Actions.DROP_ITEM))
        }
    }

    fun `a held escape closes one screen per repeat and then pauses`() = play {
        run {
            gui.push(ControlsSettingsMenu(renderer))
            gui.push(KeyBindsScreen(renderer))
        }
        press(KeyCodes.KEY_ESCAPE)
        assertTrue(gui.screens.first() is ControlsSettingsMenu)
        repeat(KeyCodes.KEY_ESCAPE)
        assertEquals(gui.screens, emptyList<Any>())
        repeat(KeyCodes.KEY_ESCAPE)
        assertTrue(gui.screens.single() is PauseMenu)
    }

    fun `a held escape closes a container on a repeat`() = play {
        chest(1)
        repeat(KeyCodes.KEY_ESCAPE)
        assertEquals(gui.screens, emptyList<Any>())
    }

    fun `the repeats of a captured key act on the key binds screen`() = play {
        run { gui.push(KeyBindsScreen(renderer)) }
        val binds = gui.screens.first() as KeyBindsScreen
        val jump = binds.rows.filterIsInstance<KeyBindsScreen.Row.Key>().first { it.entry.id == "key.jump" }
        try {
            run { binds.focus(jump.change) }
            press(KeyCodes.KEY_ENTER)
            assertSame(binds.selected, jump)
            release(KeyCodes.KEY_ENTER)
            press(KeyCodes.KEY_ENTER)
            assertNull(binds.selected)
            assertEquals(binds.key("key.jump"), "key.keyboard.enter")
            repeat(KeyCodes.KEY_ENTER)
            assertSame(binds.selected, jump)
            repeat(KeyCodes.KEY_ENTER)
            assertNull(binds.selected)

            run { binds.focus(jump.change) }
            release(KeyCodes.KEY_ENTER)
            press(KeyCodes.KEY_ENTER)
            press(KeyCodes.KEY_ESCAPE)
            assertEquals(binds.key("key.jump"), "key.keyboard.unknown")
            assertSame(gui.screens.first(), binds)
            repeat(KeyCodes.KEY_ESCAPE)
            assertEquals(gui.screens, emptyList<Any>())
        } finally {
            run { binds.set("key.jump", "key.keyboard.space") }
        }
    }
}
