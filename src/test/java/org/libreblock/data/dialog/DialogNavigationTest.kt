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
package org.libreblock.data.dialog

import org.junit.jupiter.api.Test
import org.libreblock.data.dialog.DialogNavigation.Kind
import org.libreblock.data.dialog.DialogNavigation.Target
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Screen transitions of spec ui/dialogs on a stack of named screens: `D…` dialogs, `wait…` waiting screens, `warning…` warning screens. */
class DialogNavigationTest {

    private class Stack(vararg screens: String) : DialogNavigation.Stack<String> {
        override val screens = screens.toMutableList()
        private var waiting = 0

        override fun kind(screen: String) = when {
            screen.startsWith("D") -> Kind.DIALOG
            screen.startsWith("wait") -> Kind.WAITING
            screen.startsWith("warning") -> Kind.WARNING
            else -> Kind.OTHER
        }

        override fun push(screen: String) = screens.add(0, screen)
        override fun insert(index: Int, screen: String) = screens.add(minOf(index, screens.size), screen)
        override fun remove(screen: String) {
            screens.remove(screen)
        }

        fun waiting() = "wait${waiting++}"
    }

    @Test
    fun `opening keeps the non-dialog previous screen`() {
        val stack = Stack("pause")
        DialogNavigation.open(stack, "D1")
        assertEquals(listOf("D1", "pause"), stack.screens)
        DialogNavigation.open(stack, "D2")
        assertEquals(listOf("D2", "pause"), stack.screens)
        val world = Stack()
        DialogNavigation.open(world, "D1")
        assertEquals(listOf("D1"), world.screens)
    }

    @Test
    fun `clear on the warning screen updates its return screen`() {
        val stack = Stack("pause")
        DialogNavigation.open(stack, "D1")
        stack.push("warning")
        DialogNavigation.clear(stack)
        assertEquals(listOf("warning", "pause"), stack.screens)
        stack.remove("warning")
        assertEquals(listOf("pause"), stack.screens)
    }

    @Test
    fun `show dialog on the warning screen replaces its return dialog`() {
        val stack = Stack("pause")
        DialogNavigation.open(stack, "D1")
        stack.push("warning")
        DialogNavigation.open(stack, "D2")
        assertEquals(listOf("warning", "D2", "pause"), stack.screens)
        val cleared = Stack("warning", "pause")
        DialogNavigation.open(cleared, "D3")
        assertEquals(listOf("warning", "D3", "pause"), cleared.screens)
    }

    @Test
    fun `clear leaves the waiting screen open and a new dialog replaces it`() {
        val stack = Stack("pause")
        DialogNavigation.open(stack, "D1")
        DialogNavigation.switch(stack, "D1", DialogNavigation.target(DialogAfterAction.WAIT_FOR_RESPONSE), stack::waiting)
        assertEquals(listOf("wait0", "pause"), stack.screens)
        DialogNavigation.clear(stack)
        assertEquals(listOf("wait0", "pause"), stack.screens)
        DialogNavigation.open(stack, "D2")
        assertEquals(listOf("D2", "pause"), stack.screens)
    }

    @Test
    fun `clear closes the active dialog only`() {
        val stack = Stack("pause")
        DialogNavigation.open(stack, "D1")
        DialogNavigation.clear(stack)
        assertEquals(listOf("pause"), stack.screens)
        DialogNavigation.clear(stack)
        assertEquals(listOf("pause"), stack.screens)
        val confirm = Stack("confirm", "D1")
        DialogNavigation.clear(confirm)
        assertEquals(listOf("confirm", "D1"), confirm.screens)
    }

    @Test
    fun `after actions`() {
        assertEquals(Target.CURRENT, DialogNavigation.target(DialogAfterAction.NONE))
        val none = Stack("confirm", "D1", "pause")
        DialogNavigation.switch(none, "D1", Target.CURRENT, none::waiting)
        assertEquals(listOf("D1", "pause"), none.screens)
        val close = Stack("D1", "pause")
        DialogNavigation.switch(close, "D1", Target.PREVIOUS, close::waiting)
        assertEquals(listOf("pause"), close.screens)
        val inWorld = Stack("D1")
        assertTrue(DialogNavigation.targetIsNone(inWorld, "D1", Target.PREVIOUS))
        assertFalse(DialogNavigation.targetIsNone(close, "D1", Target.PREVIOUS))
        DialogNavigation.switch(inWorld, "D1", Target.PREVIOUS, inWorld::waiting)
        assertEquals(emptyList(), inWorld.screens)
    }

    @Test
    fun `show dialog actions keep the original previous screen`() {
        val stack = Stack("D1", "pause")
        DialogNavigation.replace(stack, "D1", "D2")
        assertEquals(listOf("D2", "pause"), stack.screens)
        val world = Stack("D1")
        DialogNavigation.replace(world, "D1", "D2")
        assertEquals(listOf("D2"), world.screens)
    }
}
