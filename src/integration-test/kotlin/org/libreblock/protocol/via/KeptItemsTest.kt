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

package org.libreblock.protocol.via

import com.viaversion.nbt.tag.CompoundTag
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.SavedHotbars
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.via.OldTable.Companion.item
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.file.Files
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

/** What is noted beside an item because the translation would change it. */
@Test(groups = ["container", "network"])
class KeptItemsTest {
    private val note = ViaTranslation.NOTE + "own"
    private val items = listOf(
        "387 2 {pages:[\"{\\\"text\\\":\\\"hello\\\"}\",\"a\"],title:\"t\",author:\"x\"}",
        "425:2 1 {BlockEntityTag:{Base:5,Patterns:[{Pattern:\"bs\",Color:4}]}}", "358:5 1 {}",
    )

    fun `an item of another connection is not restored`() {
        val different = HashSet<String>()
        for (protocol in listOf(47, 340)) for (item in items) {
            val table = OldTable(protocol)
            val stack = table.arrive(item(item))!!
            assertEquals(table.own(stack), item(item), "$protocol")
            val other = OldTable(protocol).own(stack)!!
            assertFalse(other.tag()?.contains(note) ?: false, "$protocol $item")
            if (other != item(item)) different += item
        }
        assertEquals(different, items.toSet())
    }

    fun `a saved hotbar holds no note`() {
        for (protocol in listOf(47, 340)) for (item in items) {
            val table = OldTable(protocol)
            val stack = table.arrive(item(item))!!
            assertTrue(note in (stack.components.added[minecraft("custom_data")] as Map<*, *>), "$protocol $item")
            val saved = SavedHotbars.encode(stack, table.session.registries)
            assertFalse(note in saved.toString(), "$protocol $item: $saved")
            assertTrue("minecraft:" in saved["id"].toString())
        }
    }

    /** An earlier build wrote its own notes, and any client those a translation on the server's side had left. */
    fun `a hotbar saved before brings no note to any server`() {
        val session = CreativeTestUtil.session()
        val own = mapOf("VV|own" to mapOf("connection" to 5L), "VV|count" to 0, "VV|Protocol1_12_2To1_13" to 1)
        val path = Files.createTempDirectory("hotbars").resolve("hotbar.nbt")
        fun stack(vararg components: Pair<String, Any>) = mapOf("id" to "minecraft:chest", "count" to 1, "components" to mapOf(*components))
        val inside = mapOf("slot" to 3, "item" to stack("minecraft:custom_data" to own))
        val saved = listOf(stack("minecraft:custom_data" to own), stack("minecraft:custom_data" to own + ("mine" to 7)), stack("minecraft:container" to listOf(inside)))
        val root = mapOf("DataVersion" to SavedHotbars.VERSION, "0" to saved + List(6) { emptyMap<String, Any>() })
        Files.write(path, OutByteBuffer().apply { writeNBT(root, false, true) }.toArray())
        val loaded = SavedHotbars(path).get(0, session.registries)
        assertEquals(loaded[0]!!.components, ItemComponents.EMPTY)
        assertEquals((loaded[1]!!.components.added[minecraft("custom_data")] as Map<*, *>).keys, setOf("mine"))
        val sent = loaded.take(3).map { String(PlayOutByteBuffer(session).apply { writeItemStack(it) }.toArray(), Charsets.ISO_8859_1) }
        assertTrue("mine" in sent[1])
        for (bytes in sent) assertFalse(ViaTranslation.NOTE in bytes)
        assertTrue(sent[2].length > sent[0].length) // the item inside is there
    }

    /** The server sends all of them again after every click it refuses. */
    fun `the books of a large chest and the inventory are translated once`() {
        val table = OldTable(47)
        val kept = table.session.connection.translation!!.get(KeptItems.Connection::class.java)!!
        val books = List(90) { item("387 1 {pages:[\"{\\\"text\\\":\\\"$it\\\"}\"],title:\"t\",author:\"x\"}")!! }
        val notes = books.map(kept::note)
        for ((book, note) in books.zip(notes)) assertSame(kept.note(book), note)
    }

    /** A server can send tags of any size. */
    fun `notes of large items are forgotten sooner`() {
        val table = OldTable(47)
        val kept = table.session.connection.translation!!.get(KeptItems.Connection::class.java)!!
        val books = List(20) { item("387 1 {pages:[\"{\\\"text\\\":\\\"$it\\\"}\"],title:\"t\",author:\"x\",own:\"${"a".repeat(1 shl 20)}\"}")!! }
        val notes = books.map(kept::note)
        assertSame(kept.note(books.last()), notes.last())
        assertEquals(kept.note(books.first()), notes.first())
        assertNotSame(kept.note(books.first()), notes.first())
    }

    /** Later servers have no stacks without items, so such a note is none of theirs. */
    fun `only servers before 1_9 get a count back from a note`() {
        for ((protocol, count) in listOf(47 to 0, 107 to 1, 340 to 1)) {
            val named = item("1 1 {\"VV|count\":0,mine:1}")!!
            KeptItems.restore(named, OldTable(protocol).session.connection.translation)
            assertEquals(named, item("1 $count {mine:1}"), "$protocol")
        }
    }

    /** What changed since counts, the rest is the server's own again. */
    fun `a name or page changed since stays`() {
        val pages = "pages:[\"{\\\"text\\\":\\\"hello\\\"}\",\"a\"]"
        for (protocol in listOf(47, 316, 340)) {
            val table = OldTable(protocol)
            val user = table.session.connection.translation!!
            val translation = ItemTranslation.of(protocol)
            fun back(change: CompoundTag.() -> Unit): ViaItem {
                val kept = item("387 1 {$pages,title:\"t\",author:\"x\"}")!!.also { KeptItems.keep(it, user) }
                val back = translation.toServer(translation.toClient(kept))
                back.setTag(back.tag()!!.copy().apply(change))
                KeptItems.restore(back, user)
                return back
            }
            assertEquals(back { }, item("387 1 {$pages,title:\"t\",author:\"x\"}"), "$protocol")
            val named = back { put("display", CompoundTag().apply { putString("Name", "new") }) }
            assertEquals(named, item("387 1 {$pages,title:\"t\",author:\"x\",display:{Name:\"new\"}}"), "$protocol")
            val written = back { put("pages", item("387 1 {pages:[\"new\"]}")!!.tag()!!.getListTag("pages")) }
            assertEquals(written, item("387 1 {pages:[\"new\"],title:\"t\",author:\"x\"}"), "$protocol")
        }
    }

    /** The translation itself has not seen them before the first grid. */
    fun `a banner that arrives first needs no registries of an earlier item`() {
        for (protocol in listOf(109, 335)) assertEquals(OldTable(protocol).let { it.own(it.arrive(item(items[1]))) }, item(items[1]))
    }
}
