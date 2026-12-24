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

package org.libreblock.data.tutorial

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.tutorial.Tutorial.Steps
import org.libreblock.data.tutorial.Tutorial.Toasts
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** other/gaps-6 test vectors, Part 5. */
class TutorialTest {
    private class FakeToast(val kind: Toasts) : Tutorial.Toast {
        override var progress = 0.0f
        var hidden = false
        override fun hide() {
            hidden = true
        }
    }

    private class Host(var survival0: Boolean = true) : Tutorial.Host {
        val inventory = HashSet<String>()
        val shown = ArrayList<FakeToast>()
        override val survival get() = survival0
        override val hasPlayer get() = true
        override fun inventoryHas(itemTag: ResourceLocation) = inventory.any { itemIn(it, itemTag) }
        override fun mined(blockTag: ResourceLocation) = false
        override fun crafted(itemTag: ResourceLocation) = false
        override fun blockIn(block: Any, tag: ResourceLocation) = itemIn(block, tag)
        override fun itemIn(item: Any, tag: ResourceLocation) = when (tag) {
            Tutorial.LOGS -> item in setOf("oak_log", "birch_log")
            Tutorial.PLANKS -> item == "oak_planks"
            Tutorial.COMPLETES_FIND_TREE -> item in setOf("oak_log", "birch_log", "oak_leaves", "nether_wart_block")
            else -> false
        }

        override fun show(toast: Toasts) = FakeToast(toast).also { shown += it }
    }

    private val saved = ArrayList<String>()

    private fun tutorial(step: String, host: Host = Host()) = Tutorial({ step }) { saved += it }.apply { this.host = host; tick() }

    private val Tutorial.id get() = when (step) {
        is Tutorial.Movement -> Steps.MOVEMENT
        is Tutorial.FindTree -> Steps.FIND_TREE
        is Tutorial.PunchTree -> Steps.PUNCH_TREE
        is Tutorial.OpenInventory -> Steps.OPEN_INVENTORY
        is Tutorial.CraftPlanks -> Steps.CRAFT_PLANKS
        else -> Steps.NONE
    }

    @Test
    fun `a disconnect releases the toast, which the step still takes for shown`() {
        val host = Host()
        val tutorial = tutorial("punch_tree", host)
        repeat(Tutorial.PUNCH_TREE_DELAY) { tutorial.tick() }
        val toast = host.shown.single()

        tutorial.detach()
        assertNull(tutorial.host)
        val step = tutorial.step as Tutorial.PunchTree
        assertNotSame<Tutorial.Toast?>(toast, step.toast(Toasts.PUNCH_TREE))
        assertTrue(step.shown(Toasts.PUNCH_TREE))

        val next = Host()
        tutorial.host = next
        repeat(Tutorial.PUNCH_TREE_DELAY) { tutorial.tick() }
        tutorial.breaking("oak_log", 0.0f)
        assertTrue(next.shown.isEmpty())
        assertEquals(0, step.resets)
        assertEquals(step, tutorial.step)
    }

    @Test
    fun `saved steps`() {
        assertEquals(Steps.MOVEMENT, Steps.of("movement"))
        assertEquals(Steps.NONE, Steps.of("unknown"))
        assertEquals(Steps.PUNCH_TREE, tutorial("punch_tree").id)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun `movement done before its toast, then the look toast`() {
        val host = Host()
        val tutorial = tutorial("movement", host)
        val step = tutorial.step as Tutorial.Movement
        repeat(41) { tutorial.input(true); tutorial.tick() }
        assertEquals(41, step.moveDone)
        assertTrue(host.shown.isEmpty())
        repeat(58) { tutorial.input(true); tutorial.tick() }
        assertTrue(host.shown.isEmpty())
        tutorial.input(true); tutorial.tick()
        assertEquals(100, step.waiting)
        assertEquals(listOf(Toasts.LOOK), host.shown.map { it.kind })

        repeat(20) { tutorial.mouse(0.02, 0.0); tutorial.tick() }
        assertEquals(0.5f, host.shown.single().progress)
        tutorial.mouse(0.005, -0.005); tutorial.tick()
        assertEquals(20, step.looked)
    }

    @Test
    fun `no input shows the move toast at tick 100`() {
        val host = Host()
        val tutorial = tutorial("movement", host)
        repeat(99) { tutorial.tick() }
        assertTrue(host.shown.isEmpty())
        tutorial.tick()
        assertEquals(listOf(Toasts.MOVE), host.shown.map { it.kind })
    }

    @Test
    fun `both done in creative ends the tutorial`() {
        val host = Host(survival0 = false)
        val tutorial = tutorial("movement", host)
        repeat(41) { tutorial.input(true); tutorial.mouse(1.0, 1.0); tutorial.tick() }
        assertEquals(Steps.NONE, tutorial.id)
        assertEquals(listOf("none"), saved)
    }

    @Test
    fun `both done in survival moves on and hides the toasts`() {
        val host = Host()
        val tutorial = tutorial("movement", host)
        repeat(99) { tutorial.tick() }
        repeat(41) { tutorial.input(true); tutorial.mouse(1.0, 1.0); tutorial.tick() }
        assertEquals(Steps.FIND_TREE, tutorial.id)
        assertTrue(host.shown.single().hidden)
    }

    @Test
    fun `find tree with leaves in the inventory`() {
        val host = Host().apply { inventory += "oak_leaves" }
        val tutorial = tutorial("find_tree", host)
        tutorial.tick()
        assertEquals(Steps.CRAFT_PLANKS, tutorial.id)
        assertTrue(host.shown.isEmpty())
    }

    @Test
    fun `find tree events and its toast`() {
        val host = Host()
        val tutorial = tutorial("find_tree", host)
        repeat(Tutorial.FIND_TREE_DELAY - 1) { tutorial.tick() }
        assertTrue(host.shown.isEmpty())
        tutorial.tick()
        assertEquals(listOf(Toasts.FIND_TREE), host.shown.map { it.kind })
        tutorial.look("stone")
        assertEquals(Steps.FIND_TREE, tutorial.id)
        tutorial.look("nether_wart_block")
        assertEquals(Steps.PUNCH_TREE, tutorial.id)
        assertTrue(host.shown.single().hidden)
    }

    @Test
    fun `punch tree resets and progress`() {
        val host = Host()
        val tutorial = tutorial("punch_tree", host)
        tutorial.tick()
        repeat(2) { tutorial.breaking("oak_log", 0.0f); tutorial.breaking("oak_log", -1.0f) }
        assertEquals(4, (tutorial.step as Tutorial.PunchTree).resets)
        assertTrue(host.shown.isEmpty())
        tutorial.tick()
        val toast = host.shown.single()
        assertEquals(Toasts.PUNCH_TREE, toast.kind)
        tutorial.breaking("oak_log", 0.4f)
        assertEquals(0.4f, toast.progress)
        tutorial.breaking("stone", 0.5f)
        assertEquals(0.0f, toast.progress)
        tutorial.breaking("oak_log", 1.0f)
        assertEquals(Steps.OPEN_INVENTORY, tutorial.id)
        tutorial.openInventory()
        assertEquals(Steps.CRAFT_PLANKS, tutorial.id)
        tutorial.item("oak_planks")
        assertEquals(Steps.NONE, tutorial.id)
        assertEquals(listOf("open_inventory", "craft_planks", "none"), saved)
    }

    @Test
    fun `an instant break reports only 0`() {
        val tutorial = tutorial("punch_tree")
        tutorial.breaking("oak_log", 0.0f)
        assertEquals(Steps.PUNCH_TREE, tutorial.id)
    }

    @Test
    fun `adventure ends a step`() {
        val tutorial = tutorial("open_inventory", Host(survival0 = false))
        tutorial.tick()
        assertEquals(Steps.NONE, tutorial.id)
        assertNull((tutorial.host as Host).shown.firstOrNull())
    }

    @Test
    fun `untimed progress smoothing and the bar`() {
        val progress = ToastSpec.Tutorial.Progress()
        progress.progress = 0.5f
        assertTrue(progress.update(50))
        assertEquals(0.25f, progress.smoothed)
        assertEquals(41, ToastSpec.Tutorial.barEnd(progress.smoothed))
        assertEquals(0xFF005500.toInt(), ToastSpec.Tutorial.barColor(progress.progress, progress.smoothed))
        progress.progress = 0.0f
        progress.update(1000)
        assertEquals(0.0f, progress.smoothed)
        assertEquals(ToastSpec.Tutorial.BEHIND, ToastSpec.Tutorial.barColor(0.1f, 0.2f))
    }

    @Test
    fun `toast sizes`() {
        assertEquals(32, ToastSpec.Tutorial.height(2))
        assertEquals(1, ToastSpec.slotsNeeded(ToastSpec.Tutorial.height(2)))
        assertEquals(43, ToastSpec.Tutorial.height(3))
        assertEquals(2, ToastSpec.slotsNeeded(ToastSpec.Tutorial.height(3)))
        assertEquals(32, ToastSpec.Tutorial.height(1))
        assertEquals(12, ToastSpec.Tutorial.textTop(1))
        assertEquals(7, ToastSpec.Tutorial.textTop(2))
    }

    @Test
    fun `timed first server toast`() {
        val duration = ToastSpec.tutorialDuration(1.5)
        assertEquals(12000L, duration)
        val progress = ToastSpec.Tutorial.Progress(duration)
        assertTrue(progress.update(6000))
        assertEquals(0.5f, progress.progress)
        assertEquals(0.5f, progress.smoothed)
        assertFalse(progress.update(12001))
    }

    @Test
    fun `a replaced step adds no toasts`() {
        val host = Host()
        val tutorial = tutorial("open_inventory", host)
        val old = tutorial.step!!
        tutorial.set(Steps.NONE)
        assertTrue(old.stopped)
        repeat(Tutorial.OPEN_INVENTORY_DELAY + 1) { old.tick(host) }
        assertTrue(host.shown.isEmpty())
    }
}
