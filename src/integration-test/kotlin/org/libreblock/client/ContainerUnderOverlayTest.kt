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
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ChestScreen
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.gui.rendering.title.TitleSpec
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The pointer a container screen is drawn with below the reload overlay. */
@Test(groups = ["rendering"])
class ContainerUnderOverlayTest {
    @Volatile
    private var now = 1_000_000L

    private class Chest(val context: RenderContext, val gui: GUIRenderer, val screen: ChestScreen) {
        val done = AtomicBoolean(false)

        fun run(action: () -> Unit) {
            context.rendering.runOnRenderThread(action)
            DialogFlowHarness.awaitFrames(context, 3)
        }

        fun point(position: Vec2f) = run { context.events.fire(MouseMoveEvent(context, position = position * gui.guiScale.toFloat(), delta = Vec2f.EMPTY)) }

        /** The top left corner of the first slot's item, and a point inside it. */
        fun slot() = Vec2f((gui.scaledSize.x.toInt() - 176) / 2 + 8, (gui.scaledSize.y.toInt() - 168) / 2 + 18)
        fun inside() = slot() + Vec2f(6, 5)

        /** Where the count of the carried stack, the last text of the screen, is drawn. */
        fun count(): Vec2f {
            val recorder = RecordingGuiConsumer()
            run { screen.forceRender(Vec2f.EMPTY, recorder, null) }
            return recorder.chars.last().start
        }

        fun awaitFadeOut(overlay: ReloadOverlay) {
            done.set(true)
            val timeout = TimeSource.Monotonic.markNow() + 30.seconds
            while (overlay.state.fadeOutStart < 0) {
                check(!timeout.hasPassedNow()) { "The reload did not finish" }
                Thread.sleep(20)
            }
        }
    }

    private fun withChest(test: Chest.() -> Unit) = DialogFlowHarness.withPlay { context, gui, play ->
        val menu = ContainerTestUtil.createChest(play)
        play.player.items.opened = menu
        menu.floating = ItemStack(play.registries.item[minecraft("stone")]!!, 64)
        val chest = Chest(context, gui, ChestScreen(gui, menu))
        TitleSpec.clock = { now }
        try {
            chest.run { gui.gui.push(chest.screen) }
            chest.test()
        } finally {
            TitleSpec.clock = { System.nanoTime() / 1_000_000L }
        }
    }

    fun `the carried stack leaves for the corner while the overlay fades out`() = withChest {
        point(inside())
        val hovered = screen.hoveredSlot
        assertNotNull(hovered)
        val drawn = count()
        run { gui.showReload(true, { done.get() }) }
        val overlay = gui.overlay!!

        now = overlay.state.fadeInStart + 200L
        val moved = inside() + Vec2f(3, 2)
        point(moved)
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.FADE_IN)
        assertEquals(Vec2f(screen.mouseX.toFloat(), screen.mouseY.toFloat()), moved)
        assertEquals(count(), drawn + Vec2f(3, 2))
        assertSame(screen.hoveredSlot, hovered)

        now = overlay.state.fadeInStart + 700L
        run {}
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.COVERED)
        assertTrue(overlay.hidesScreen)

        now = overlay.state.fadeInStart + 1000L
        awaitFadeOut(overlay)
        now = overlay.state.fadeOutStart + 1500L
        run {}
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.FADE_OUT)
        assertEquals(count(), drawn - inside() - Vec2f(1, 1))
        assertNull(screen.hoveredSlot)
        point(inside())
        assertNull(screen.hoveredSlot)
        assertEquals(screen.mouseX, -1.0)

        now = overlay.state.fadeOutStart + 2000L
        run {}
        assertNull(gui.overlay)
        assertEquals(count(), drawn)
        assertSame(screen.hoveredSlot, hovered)
    }

    fun `a screen opened while the overlay fades out has no pointer before its end`() = withChest {
        point(inside())
        val drawn = count()
        val slot = screen.hoveredSlot!!.index
        run { gui.showReload(false, { done.get() }) }
        val overlay = gui.overlay!!
        awaitFadeOut(overlay)
        now = overlay.state.fadeOutStart + 1500L
        run {}
        val opened = Chest(context, gui, ChestScreen(gui, screen.container))
        run { gui.gui.push(opened.screen) }
        assertEquals(gui.shownPointer, GUIRenderer.NO_POINTER)
        assertNull(opened.screen.hoveredSlot)
        assertEquals(opened.count(), drawn - inside() - Vec2f(1, 1))
        now = overlay.state.fadeOutStart + 2000L
        run {}
        assertEquals(opened.screen.hoveredSlot?.index, slot)
        assertEquals(opened.count(), drawn)
    }

    fun `keyboard input keeps the carried stack at the focused slot`() = withChest {
        run { gui.widgetInput.setType(InputType.KEYBOARD_TAB); screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        assertTrue(screen.keyboardInput)
        val focused = screen.focusedSlot
        assertNotNull(focused)
        val drawn = count()
        run { gui.showReload(true, { done.get() }) }
        val overlay = gui.overlay!!
        assertEquals(count(), drawn)
        now = overlay.state.fadeInStart + 1000L
        awaitFadeOut(overlay)
        now = overlay.state.fadeOutStart + 1500L
        run {}
        assertEquals(gui.overlayPhase, ReloadOverlay.Phases.FADE_OUT)
        assertSame(screen.focusedSlot, focused)
        assertEquals(count(), drawn)
    }
}
