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

package org.libreblock.data.container.creative

import org.libreblock.config.SettingsNotices
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.test.FailingDisk
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.SkipException
import org.testng.annotations.Test
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions

/** ui/creative-inventory: saved hotbars (rules 40 to 46). */
@Test(groups = ["creative"])
class SavedHotbarsTest {
    private val session by lazy { CreativeTestUtil.session() }
    private val registries get() = session.registries

    private fun file(): Path = Files.createTempDirectory("hotbars").resolve("hotbar.nbt")

    private fun write(path: Path, root: Map<String, Any>) {
        val buffer = OutByteBuffer()
        buffer.writeNBT(root, false, true)
        Files.write(path, buffer.toArray())
    }

    @Suppress("UNCHECKED_CAST")
    private fun read(path: Path) = InByteBuffer(Files.readAllBytes(path)).readNBTTag(false, true) as Map<String, Any>

    private val stone = mapOf("id" to "minecraft:stone", "count" to 1)

    fun `missing file gives nine empty hotbars`() {
        val hotbars = SavedHotbars(file())
        for (index in 0 until 9) assertTrue(hotbars.isEmpty(index))
    }

    fun `placeholder for an empty hotbar`() {
        val entries = session.player.items.creative.hotbarEntries(SavedHotbars(file()), "C", (1..9).map { it.toString() })
        assertEquals(entries.size, 81)
        assertEquals(entries.subList(18, 27).mapIndexedNotNull { index, stack -> stack?.let { index + 18 } }, listOf(20))
        val paper = entries[20]!!
        assertEquals(paper.id, "paper")
        assertTrue(CreativeInventory.CREATIVE_SLOT_LOCK in paper.components.added)
        assertEquals(CreativeTooltip.name(paper, session).message, "Save hotbar with C + 3")
        assertEquals(ContainerTooltips.hoverName(session, paper).message, "Save hotbar with C + 3")
    }

    fun `saved message`() {
        assertEquals(CreativeTooltip.translate(session, CreativeInventory.HOTBAR_SAVED, "X", "1").message, "Item hotbar saved (restore with X + 1)")
    }

    fun `a list whose size is not 9 gives an empty hotbar`() {
        val path = file()
        val empty = emptyMap<String, Any>()
        write(path, mapOf("DataVersion" to 5136, "3" to listOf(stone) + List(8) { empty }, "4" to listOf(stone) + List(7) { empty }))
        val hotbars = SavedHotbars(path)
        assertTrue(hotbars.isEmpty(4))
        assertFalse(hotbars.isEmpty(3))
        assertEquals(hotbars.get(3, registries).first()!!.id, "stone")
        assertTrue(hotbars.isEmpty(0))
    }

    fun `a saved enchantment level of zero is outside the data form`() {
        val path = file()
        fun book(level: Int) = mapOf("id" to "minecraft:enchanted_book", "count" to 1, "components" to mapOf("minecraft:stored_enchantments" to mapOf("minecraft:sharpness" to level)))
        write(path, mapOf("DataVersion" to 5136, "0" to listOf(stone, book(0), book(1), mapOf("id" to "minecraft:dirt", "count" to 3)) + List(5) { emptyMap<String, Any>() }))
        val stacks = SavedHotbars(path).get(0, registries)
        assertEquals(stacks[0]!!.id, "stone")
        assertNull(stacks[1])
        assertEquals(stacks[2]!!.id, "enchanted_book")
        assertEquals(stacks[3]!!.count, 3)
    }

    fun `count defaults to 1 and a stack that fails to parse is empty`() {
        val path = file()
        val empty = emptyMap<String, Any>()
        write(path, mapOf("DataVersion" to 5136, "0" to listOf(mapOf("id" to "minecraft:stone"), mapOf("id" to "minecraft:unknown_item", "count" to 1), mapOf("id" to "minecraft:stone", "count" to 2, "components" to mapOf("minecraft:unknown" to 1))) + List(6) { empty }))
        val stacks = SavedHotbars(path).get(0, registries)
        assertEquals(stacks[0]!!.count, 1)
        assertNull(stacks[1])
        assertNull(stacks[2])
    }

    fun `a save replaces the file in one step`() {
        val path = file()
        write(path, mapOf("DataVersion" to 5136, "0" to listOf(stone) + List(8) { emptyMap<String, Any>() }))
        val before = Files.readAllBytes(path)
        val earlier = Files.createLink(path.resolveSibling("earlier"), path) // sees every write into the old file
        SavedHotbars(path).set(1, List(9) { null }, registries)
        assertEquals(Files.readAllBytes(earlier), before)
        assertFalse(Files.isSameFile(earlier, path))
    }

    fun `save writes the data version, count and components`() {
        val path = file()
        val hotbars = SavedHotbars(path)
        val contents = CreativeContents(CreativeTestUtil.parameters(registries = registries))
        val potion = contents[CreativeTabs.FOOD_AND_DRINKS].items.first { it.id == "potion" }
        val book = contents[CreativeTabs.INGREDIENTS].items.first { it.id == "enchanted_book" }
        val banner = contents[CreativeTabs.FUNCTIONAL_BLOCKS].items.first { it.components[minecraft("banner_patterns")] != null }
        val stew = contents[CreativeTabs.FOOD_AND_DRINKS].items.first { it.id == "suspicious_stew" }
        val stacks: List<ItemStack?> = listOf(registries.stack("stone").copy(count = 64), potion, book, banner, stew, null, null, null, null)
        hotbars.set(2, stacks, registries)

        val root = read(path)
        assertEquals(root["DataVersion"], 5136)
        @Suppress("UNCHECKED_CAST")
        val saved = root["2"] as List<Map<String, Any>>
        assertEquals(saved[0], mapOf("id" to "minecraft:stone", "count" to 64))
        assertEquals(saved[1]["components"], mapOf("minecraft:potion_contents" to mapOf("potion" to "minecraft:water")))
        assertEquals(saved[5], emptyMap<String, Any>())
        assertEquals((root["0"] as List<*>).size, 9)

        assertEquals(SavedHotbars(path).get(2, registries), stacks)
    }

    fun `the first save after an upgrade or a failed load keeps the old file`() {
        for (old in listOf(null, 5000, 5136)) {
            val path = file()
            if (old == null) Files.write(path, byteArrayOf(1, 2, 3)) else write(path, mapOf("DataVersion" to old, "0" to List(9) { stone }))
            val before = Files.readAllBytes(path)
            val backup = path.resolveSibling("${path.fileName}.bak")
            val hotbars = SavedHotbars(path)
            hotbars.set(1, listOf(registries.stack("dirt")), registries)
            hotbars.set(2, listOf(registries.stack("dirt")), registries)
            if (old == 5136) assertFalse(Files.exists(backup)) else assertEquals(Files.readAllBytes(backup), before, "$old")
        }
    }

    fun `save and load the player hotbar`() {
        val hotbars = SavedHotbars(file())
        val creative = session.player.items.creative
        val inventory = session.player.items.inventory
        inventory.setHotbarSlot(0, registries.stack("stone"))
        creative.saveHotbar(0, hotbars)
        assertFalse(hotbars.isEmpty(0))
        inventory.setHotbarSlot(0, null)
        inventory.setHotbarSlot(1, registries.stack("dirt"))
        creative.loadHotbar(0, hotbars)
        assertEquals(inventory.getHotbarSlot(0)!!.id, "stone")
        assertNull(inventory.getHotbarSlot(1))
    }

    /** Measured: a 26.3 server throws out who sends it a freezing potion, wherever it is in. */
    fun `a saved stack the server lacks is neither shown, loaded nor sent`() {
        fun potion(name: String) = mapOf("id" to "minecraft:potion", "count" to 1, "components" to mapOf("minecraft:potion_contents" to mapOf("potion" to "minecraft:$name")))
        val box = mapOf("id" to "minecraft:shulker_box", "count" to 1, "components" to mapOf("minecraft:container" to listOf(mapOf("slot" to 0, "item" to potion("freezing")))))
        val stew = mapOf("id" to "minecraft:suspicious_stew", "count" to 1, "components" to mapOf("minecraft:suspicious_stew_effects" to listOf(mapOf("id" to "minecraft:freezing"))))
        val brew = potion("water") + ("components" to mapOf("minecraft:potion_contents" to mapOf("custom_effects" to listOf(mapOf("id" to "minecraft:freezing", "duration" to 20)))))
        val path = file()
        fun food(effect: Map<String, Any>) = mapOf("id" to "minecraft:apple", "count" to 1, "components" to mapOf("minecraft:consumable" to mapOf("on_consume_effects" to listOf(effect))))
        fun applies(name: String) = food(mapOf("type" to "minecraft:apply_effects", "effects" to listOf(mapOf("id" to "minecraft:$name", "duration" to 20))))
        val removes = food(mapOf("type" to "minecraft:remove_effects", "effects" to listOf("minecraft:freezing")))
        val totem = mapOf("id" to "minecraft:totem_of_undying", "count" to 1, "components" to mapOf("minecraft:death_protection" to mapOf("death_effects" to listOf(mapOf("type" to "minecraft:remove_effects", "effects" to "minecraft:freezing")))))
        val rows = listOf(
            listOf(potion("freezing"), stone, potion("long_freezing"), potion("water"), box, stew, brew),
            listOf(applies("freezing"), applies("speed"), removes, totem, stone, stone, stone),
        )
        write(path, mapOf("DataVersion" to 5136) + rows.withIndex().associate { (index, row) -> "$index" to row + List(2) { emptyMap<String, Any>() } })
        val all = listOf("0 potion", "1 stone", "2 potion", "3 potion", "4 shulker_box", "5 suspicious_stew", "6 potion")
        val stones = listOf("4 stone", "5 stone", "6 stone")
        for ((protocol, row, expected) in listOf(
            Triple(777, 0, listOf("1 stone", "3 potion")), Triple(778, 0, all),
            Triple(777, 1, listOf("1 apple") + stones), Triple(778, 1, listOf("0 apple", "1 apple", "2 apple", "3 totem_of_undying") + stones),
        )) {
            val session = CreativeTestUtil.session()
            val network = session.connection as TestNetwork
            network.serverProtocol = protocol
            val hotbars = SavedHotbars(path)
            val creative = session.player.items.creative
            fun List<ItemStack?>.names() = withIndex().filter { it.value != null }.map { "${it.index} ${it.value!!.id}" }
            assertEquals(creative.hotbarEntries(hotbars, "C", List(9) { "$it" }).drop(row * 9).take(9).names(), expected, "shown, $protocol")

            val saved = hotbars.get(row, session.registries)
            assertEquals(saved.filterNotNull().size, 7)
            while (network.take() != null) Unit
            assertEquals(saved.indices.filter { saved[it] != null && creative.sync.send(36, saved[it]) }, expected.map { it.first().digitToInt() }, "sent, $protocol")
            while (network.take() != null) Unit
            creative.loadHotbar(row, hotbars)
            assertEquals(List(9) { session.player.items.inventory.getHotbarSlot(it) }.names(), expected, "loaded, $protocol")
            val sent = generateSequence { network.take() }.filterIsInstance<ItemStackCreateC2SP>().filter { it.item != null }.map { "${it.slot - 36} ${it.item!!.id}" }.toList()
            assertEquals(sent, expected, "sent by loading, $protocol")
        }
    }

    /** Measured on 1.20.6: only the menu of a server lacks them, one that was given is moved like any other. */
    fun `what the server takes with its experiment off is still loaded and sent`() {
        fun saved(id: String, vararg components: Pair<String, Any>) = mapOf("id" to "minecraft:$id", "count" to 1, "components" to mapOf(*components))
        val path = file()
        val row = listOf(saved("bundle"), saved("potion", "minecraft:potion_contents" to mapOf("potion" to "minecraft:oozing")), saved("mace"))
        write(path, mapOf("DataVersion" to 5136, "0" to row + List(6) { emptyMap<String, Any>() }))
        val session = CreativeTestUtil.session()
        (session.connection as TestNetwork).serverProtocol = 766
        session.player.items.creative.loadHotbar(0, SavedHotbars(path))
        assertEquals(List(9) { session.player.items.inventory.getHotbarSlot(it)?.id }.filterNotNull(), listOf("bundle", "potion"))
    }

    fun `a stack with a hover event of an unregistered id is empty, the others load`() {
        val path = file()
        fun named(hover: Map<String, Any>) = stone + ("components" to mapOf("minecraft:custom_name" to mapOf("text" to "a", "hover_event" to hover)))
        fun item(vararg fields: Pair<String, Any>) = mapOf("action" to "show_item", "id" to "minecraft:stone", *fields)
        val stacks = listOf(
            named(item()),
            named(item("id" to "minecraft:nope")),
            named(mapOf("action" to "show_entity", "id" to "minecraft:nope", "uuid" to "00000000-0000-0000-0000-000000000001")),
            named(item("components" to mapOf("minecraft:nope" to emptyMap<String, Any>()))),
            named(item("components" to mapOf("!minecraft:nope" to emptyMap<String, Any>()))),
            stone,
        )
        write(path, mapOf("DataVersion" to 5136, "0" to stacks + List(3) { emptyMap<String, Any>() }))
        assertEquals(SavedHotbars(path).get(0, registries).map { it != null }, listOf(true, false, false, false, false, true, false, false, false))
    }

    /** The notices [action] gives, also those an earlier test gave. */
    private fun notices(action: () -> Unit): List<SettingsNotices.Notice> {
        for (name in listOf("known", "waiting")) (SettingsNotices::class.java.getDeclaredField(name).apply { isAccessible = true }.get(SettingsNotices) as MutableCollection<*>).clear()
        val shown = ArrayList<SettingsNotices.Notice>()
        SettingsNotices.attach { shown += it }
        try {
            action()
        } finally {
            SettingsNotices.attach(null)
        }
        return shown
    }

    fun `the player is told about damaged hotbars and every damaged file is kept`() {
        val path = file()
        val damages = listOf(byteArrayOf(1, 2, 3), byteArrayOf(10, 0, 0, 9))
        for (damaged in damages) {
            Files.write(path, damaged)
            val shown = notices { SavedHotbars(path).apply { isEmpty(0); set(1, listOf(registries.stack("dirt")), registries) } }
            assertEquals(shown.map { it.key }, listOf(SettingsNotices.BROKEN))
        }
        val files = Files.list(path.parent).use { it.toList() }
        for (damaged in damages) assertTrue(files.any { Files.readAllBytes(it).contentEquals(damaged) })
    }

    fun `a hotbar that is left out is kept with the file`() {
        val path = file()
        write(path, mapOf("DataVersion" to 5136, "4" to List(8) { stone }))
        val before = Files.readAllBytes(path)
        val shown = notices { SavedHotbars(path).set(1, listOf(registries.stack("dirt")), registries) }
        assertEquals(Files.readAllBytes(path.resolveSibling("hotbar.nbt.bak")), before)
        assertEquals(shown.map { it.detail }, listOf("hotbar.nbt.bak"))
    }

    fun `hotbars of old versions are all kept`() {
        val path = file()
        for (name in listOf("minecraft:stone", "minecraft:dirt")) {
            write(path, mapOf("DataVersion" to 3600, "0" to List(9) { mapOf("id" to name, "Count" to 1.toByte()) }))
            assertEquals(notices { SavedHotbars(path).isEmpty(0) }.size, 1)
        }
        assertEquals(FailingDisk.names(path.parent).size, 2)
    }

    fun `two clients keep each other's hotbars`() {
        val path = file()
        val first = SavedHotbars(path).apply { isEmpty(0) }
        val second = SavedHotbars(path).apply { isEmpty(0) }
        first.set(1, listOf(registries.stack("dirt")), registries)
        second.set(2, listOf(registries.stack("stone")), registries)
        val loaded = SavedHotbars(path)
        assertFalse(loaded.isEmpty(1))
        assertFalse(loaded.isEmpty(2))
    }

    fun `hotbars that can not be read or written stay as they are`() {
        val path = file()
        write(path, mapOf("DataVersion" to 5136, "0" to List(9) { stone }))
        val before = Files.readAllBytes(path)
        for (permissions in listOf("---------", "r--r--r--")) {
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString(permissions))
            if (Files.isWritable(path)) throw SkipException("File permissions are not enforced")
            val shown = notices { SavedHotbars(path).set(1, listOf(registries.stack("dirt")), registries) }
            assertEquals(shown.size, 1, permissions)
            Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
            assertEquals(Files.readAllBytes(path), before, permissions)
        }
    }

    fun `damaged hotbars are reported at the first start only`() {
        val path = file()
        Files.write(path, byteArrayOf(1, 2, 3))
        assertEquals(notices { SavedHotbars(path).isEmpty(0) }.map { it.detail }, listOf("hotbar.nbt.bak"))
        assertEquals(notices { SavedHotbars(path).isEmpty(0) }, emptyList<Any>())

        write(path, mapOf("DataVersion" to 5136, "3" to List(9) { stone }, "4" to List(8) { stone }))
        assertEquals(notices { assertFalse(SavedHotbars(path).isEmpty(3)) }.map { it.detail }, listOf("hotbar.nbt.bak.1"))
        assertEquals(notices { assertFalse(SavedHotbars(path).isEmpty(3)) }, emptyList<Any>())
    }

    fun `hotbars the disk can not read any more are not replaced`() {
        val path = file()
        val here = SavedHotbars(path).apply { set(1, listOf(registries.stack("dirt")), registries) }
        SavedHotbars(path).set(2, listOf(registries.stack("dirt")), registries)
        val saved = Files.readAllBytes(path)
        val previous = Files.getPosixFilePermissions(path)
        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("-w-------"))
        try {
            if (Files.isReadable(path)) throw SkipException("File permissions are not enforced")
            assertEquals(notices { assertFalse(here.set(3, listOf(registries.stack("stone")), registries)) }.map { it.key }, listOf(SettingsNotices.UNREADABLE))
        } finally {
            Files.setPosixFilePermissions(path, previous)
        }
        assertEquals(Files.readAllBytes(path), saved)
        assertTrue(here.set(4, listOf(registries.stack("stone")), registries))
        val loaded = SavedHotbars(path)
        assertEquals((0 until 9).filter { !loaded.isEmpty(it) }, listOf(1, 2, 4))
    }
}
