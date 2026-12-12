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

package org.libreblock.advancements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.advancement.tab.AdvancementOpenTabC2SP
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClientAdvancementsTest {
    private val sent: MutableList<PlayC2SPacket> = mutableListOf()
    private val advancements = ClientAdvancements { sent += it }

    private fun id(path: String) = ResourceLocation("minecraft", path)

    private fun display(background: Boolean = false, toast: Boolean = true, hidden: Boolean = false, frame: AdvancementFrames = AdvancementFrames.TASK) = AdvancementDisplay(
        ChatComponent.of("T"), ChatComponent.of("D"), ItemStackTemplate(1, 1, ItemComponents.EMPTY), frame, if (background) id("textures/b") else null, Vec2f.EMPTY, toast, hidden,
    )

    private fun advancement(parent: String?, display: AdvancementDisplay? = null, requirements: List<List<String>> = listOf(listOf("x")), x: Float = 0.0f, y: Float = 0.0f) =
        Advancement(parent?.let { id(it) }, display, emptySet(), requirements, Vec2f(x, y))

    private fun add(vararg entries: Pair<String, Advancement>, reset: Boolean = false, progress: Map<ResourceLocation, Map<String, Long?>> = emptyMap(), show: Boolean = true) {
        advancements.update(reset, entries.map { id(it.first) to it.second }, emptySet(), progress, show)
    }

    @Test
    fun `children before their root are inserted in a later pass`() {
        add("b" to advancement("a"), "a" to advancement(null))
        val a = advancements.tree[id("a")]!!
        val b = advancements.tree[id("b")]!!
        assertSame(a, b.parent)
        assertEquals(listOf(b), a.children)
        assertEquals(listOf(id("a"), id("b")), advancements.tree.nodes.keys.toList())
    }

    @Test
    fun `cycles are dropped`() {
        add("x" to advancement("y"), "y" to advancement("x"))
        assertTrue(advancements.tree.nodes.isEmpty())
    }

    @Test
    fun `removing a root removes its descendants but keeps progress`() {
        add("r" to advancement(null), "c" to advancement("r"), progress = mapOf(id("c") to mapOf("x" to null)))
        advancements.update(false, emptyList(), setOf(id("r")), emptyMap(), true)
        assertTrue(advancements.tree.nodes.isEmpty())
        assertTrue(id("c") in advancements.progress)
    }

    @Test
    fun `replaced entries keep their position in the tree`() {
        add("a" to advancement(null), "b" to advancement(null))
        add("a" to advancement(null, x = 2.0f, y = 3.0f))
        assertEquals(listOf(id("a"), id("b")), advancements.tree.nodes.keys.toList())
        assertEquals(2.0f, advancements.tree[id("a")]!!.x)
        assertEquals(3.0f, advancements.tree[id("a")]!!.y)
    }

    @Test
    fun `progress against three groups`() {
        val progress = AdvancementProgress.reconcile(listOf(listOf("a", "b"), listOf("c"), listOf("d")), mapOf("a" to 1000L))
        assertFalse(progress.done)
        assertEquals(1, progress.obtained)
        assertEquals(1.0f / 3.0f, progress.fraction)
        assertEquals(Pair(1, 3), progress.text)
        assertEquals(setOf("a", "b", "c", "d"), progress.criteria.keys)
    }

    @Test
    fun `progress of a single group`() {
        val progress = AdvancementProgress.reconcile(listOf(listOf("a", "b")), mapOf("b" to 500L))
        assertTrue(progress.done)
        assertEquals(1, progress.obtained)
        assertEquals(1.0f, progress.fraction)
        assertNull(progress.text)
    }

    @Test
    fun `empty requirements strip criteria`() {
        val progress = AdvancementProgress.reconcile(emptyList(), mapOf("a" to 1L))
        assertTrue(progress.criteria.isEmpty())
        assertFalse(progress.done)
        assertEquals(0.0f, progress.fraction)
        assertNull(progress.text)
    }

    @Test
    fun `empty inner group is never done`() {
        val progress = AdvancementProgress.reconcile(listOf(listOf("a"), emptyList()), mapOf("a" to 1L))
        assertFalse(progress.done)
        assertEquals(0.5f, progress.fraction)
    }

    @Test
    fun `completed advancements queue toasts`() {
        val toasts: MutableList<AdvancementNode> = mutableListOf()
        advancements.toasts = { toasts += it }
        val done = mapOf(id("a") to mapOf<String, Long?>("x" to 1L))
        add("a" to advancement(null, display()), reset = true, progress = done)
        assertTrue(toasts.isEmpty())
        add(progress = done)
        add(progress = done)
        assertEquals(2, toasts.size)
        add(progress = done, show = false)
        add(progress = mapOf(id("a") to mapOf("x" to null)))
        assertEquals(2, toasts.size)
        add("b" to advancement(null, display(toast = false)), progress = mapOf(id("b") to mapOf("x" to 1L)))
        assertEquals(2, toasts.size)
    }

    @Test
    fun `completions outside a reset are reported without display or toast`() {
        val completed: MutableList<ResourceLocation> = mutableListOf()
        advancements.completed = { completed += it.id }
        val done = mapOf(id("a") to mapOf<String, Long?>("x" to 1L))
        add("a" to advancement(null), reset = true, progress = done)
        add(progress = done, show = false)
        add(progress = mapOf(id("a") to mapOf("x" to null)))
        assertEquals(listOf(id("a")), completed)
    }

    @Test
    fun `reset clears tree and progress`() {
        add("a" to advancement(null), progress = mapOf(id("a") to mapOf("x" to 1L)))
        add(reset = true)
        assertTrue(advancements.tree.nodes.isEmpty())
        assertTrue(advancements.progress.isEmpty())
    }

    @Test
    fun `server tab selection does not notify the server`() {
        val selected: MutableList<AdvancementNode?> = mutableListOf()
        add("a" to advancement(null, display(background = true)))
        advancements.register(listener { selected += it })
        advancements.selectFromServer(id("a"))
        advancements.selectFromServer(id("a"))
        advancements.selectFromServer(id("unknown"))
        assertEquals(listOf(null, advancements.tree[id("a")], null), selected)
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `local tab selection always notifies the server`() {
        add("a" to advancement(null, display(background = true)))
        val a = advancements.tree[id("a")]!!
        advancements.select(a)
        advancements.select(a)
        advancements.select(null)
        assertEquals(listOf(id("a"), id("a")), sent.map { (it as AdvancementOpenTabC2SP).tab })
        assertNull(advancements.selected)
    }

    @Test
    fun `invalid tab bounds are a packet error`() {
        val error = runCatching { add("r" to advancement(null, display(background = true)), "c" to advancement("r", display(), x = -10.0f)) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)
    }

    private fun listener(selected: (AdvancementNode?) -> Unit) = object : ClientAdvancements.Listener {
        override fun onReset() = Unit
        override fun onRebuild() = Unit
        override fun onSelected(node: AdvancementNode?) = selected(node)
    }
}
