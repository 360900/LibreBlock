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

package org.libreblock.data.registries.registries.synced

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.container.creative.CreativeTooltip
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.EnchantmentMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.TextComponent.Companion.flag
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.DataProvider
import org.testng.annotations.Test

/** Synchronized text components (data/synced-registries 5.13 and 5.14) in tooltips, clues and creative search. */
@Test(groups = ["registries"])
class SyncedDescriptionsTest {
    private fun enchantment(description: Any, maxLevel: Int = 3) = CreativeTestUtil.session().apply {
        val id = ResourceLocation.of("lb:signal")
        val cost = mapOf("base" to 1, "per_level_above_first" to 1)
        val data = mapOf(
            "description" to description, "supported_items" to emptyList<String>(), "max_level" to maxLevel, "weight" to 1,
            "min_cost" to cost, "max_cost" to cost, "anvil_cost" to 1, "slots" to listOf("any"),
        )
        registries.enchantment.clear()
        registries.enchantment.add(id, 0, data, registries.version, registries)
        registries.putSynced(minecraft("enchantment"), listOf(id to data))
    }

    private fun tooltip(description: Any): List<TextComponent> {
        val session = enchantment(description)
        val components = ItemComponents(mapOf(minecraft("enchantments") to mapOf(0 to 2)))
        val stack = ItemStack(session.registries.item[minecraft("book")]!!, components = components)
        return TextLayout.pieces(ContainerTooltips.buildLines(session, stack)[1])
    }

    @DataProvider
    fun colors(): Array<Array<Any>> = arrayOf(
        arrayOf("#A", 0x00000A), arrayOf("#+a", 0x00000A), arrayOf("#+FF0000", 0xFF0000),
        arrayOf("#-0", 0x000000), arrayOf("#00FFFFFF", 0xFFFFFF),
    )

    /** protocol/item-components, Text components 6: signed base-16 RGB, including negative zero. */
    @Test(dataProvider = "colors")
    fun `hex colours apply to the description space and translated level`(color: String, rgb: Int) {
        val pieces = tooltip(mapOf("text" to "X", "color" to color))
        assertEquals(pieces.map { it.message }, listOf("X", " ", "II"))
        assertEquals(pieces.map { it.color }.toSet(), setOf(RGBColor(rgb).rgba()))
    }

    /** ui/creative-inventory 30, 32 and 33: the generated search books have a localized stored-enchantment line. */
    fun `creative search indexes the generated books with short hex colour`() {
        val session = enchantment(mapOf("text" to "X", "color" to "#A"))
        val creative = session.player.items.creative
        creative.update(false)
        val books = creative.search.search("x ii")
        assertEquals(books.map { it.id }, listOf("enchanted_book", "enchanted_book"))
        assertEquals(books.map { it.components[minecraft("stored_enchantments")] }, listOf(mapOf(0 to 2), mapOf(0 to 3)))
        val line = CreativeTooltip.base(books.first(), session)[1]
        assertEquals(line.message, "X II")
        assertEquals(TextLayout.pieces(line).map { it.color }.toSet(), setOf(RGBAColor(0, 0, 10)))
    }

    /** protocol/item-components, Text components 2 and 5: keep the first component's own siblings before the appended level. */
    fun `nested component lists keep the first root and its extra`() {
        val root = mapOf("text" to "X", "color" to "aqua", "extra" to listOf(mapOf("text" to "!", "color" to "red")))
        val pieces = tooltip(listOf(listOf(root)))
        assertEquals(pieces.joinToString("") { it.message }, "X! II")
        assertEquals(pieces, listOf(
            TextComponent("X", ChatColors.AQUA), TextComponent("!", ChatColors.RED),
            TextComponent(" ", ChatColors.AQUA), TextComponent("II", ChatColors.AQUA),
        ))
    }

    /** data/nbt-text-components 5, 10 and 16: each argument and sibling inherits independently from the root. */
    fun `translated fallback arguments and siblings do not restyle the level`() {
        val root = mapOf(
            "translate" to "lb.missing", "fallback" to "X%s", "color" to "aqua", "bold" to 1.toByte(),
            "with" to listOf(mapOf("text" to "Y", "color" to "gold", "bold" to 0.toByte())),
            "extra" to listOf(mapOf("text" to "!", "color" to "red", "italic" to 1.toByte())),
        )
        assertEquals(tooltip(root), listOf(
            TextComponent("X", ChatColors.AQUA).bold(), TextComponent("Y", ChatColors.GOLD).apply { cleared = FormattingCodes.BOLD.flag },
            TextComponent("!", ChatColors.RED).bold().italic(),
            TextComponent(" ", ChatColors.AQUA).bold(), TextComponent("II", ChatColors.AQUA).bold(),
        ))
    }

    /** inventory/containers, Enchantment table: the clue takes the full name at the supplied level. */
    fun `clue uses the synchronized name and omits only level one of one`() {
        val session = enchantment(mapOf("text" to "Signal", "color" to "aqua"), maxLevel = 1)
        session.player.testEntryGamemode(Gamemodes.CREATIVE)
        val menu = EnchantmentMenu(session, ContainerTestUtil.menuType("enchantment"), null, 1)
        menu.setData(0, 5)
        menu.setData(4, 0)
        for ((level, name) in listOf(1 to "Signal", 2 to "Signal II")) {
            menu.setData(7, level)
            val clue = EnchantmentScreen.optionTooltip(menu, 0).single()
            assertEquals(clue.message, session.language.forceTranslate(minecraft("container.enchant.clue"), name).message)
            assertEquals(clue.getTextAt(0).color, ChatColors.WHITE)
            assertEquals(TextLayout.pieces(clue).filter { it.color == ChatColors.AQUA }.joinToString("") { it.message }, name)
        }
    }

    /** protocol/item-components, Text components 1: a string node is literal even when its contents are valid JSON. */
    fun `song text stays literal in the tooltip and creative index`() {
        val session = CreativeTestUtil.session()
        val literal = """["Echo","Vale"]"""
        val song = mapOf("description" to literal, "sound_event" to "minecraft:music_disc.cat", "length_in_seconds" to 1.0f, "comparator_output" to 1)
        val registries = session.registries
        registries.jukeboxSong.add(minecraft("cat"), 0, song, registries.version, registries)
        registries.putSynced(minecraft("jukebox_song"), listOf(minecraft("cat") to song))
        val creative = session.player.items.creative
        creative.update(false)
        val line = CreativeTooltip.base(registries.stack("music_disc_cat"), session)[1]
        assertEquals(line.message, literal)
        assertEquals(TextLayout.pieces(line), listOf(TextComponent(literal, ChatColors.GRAY)))
        assertEquals(creative.search.search(literal).map { it.id }, listOf("music_disc_cat"))
        assertTrue(creative.search.search("echovale").isEmpty())
        assertEquals(registries.jukeboxSong.getOrNull(0)!!.description.message, literal)
    }
}
