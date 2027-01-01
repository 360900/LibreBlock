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

package org.libreblock.data.registries.item.behavior

import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.language.LanguageUtil.applyDeprecations
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.block.BlockItem
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.test.BundledLanguages
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ItemTooltipGeneratorTest {

    private class TestItem(id: String, defaults: Map<String, Any?> = emptyMap(), itemName: Boolean = true) : Item(minecraft(id)) {
        init {
            this.defaults = if (itemName) {
                mapOf("minecraft:item_name" to mapOf("translate" to "item.minecraft.$id")) + defaults
            } else {
                defaults
            }
        }
    }

    private class TestBlockItem(id: String) : BlockItem<Block>(minecraft(id)) {
        override val _block: Identified get() = object : Identified {
            override val identifier = this@TestBlockItem.identifier
        }
        override val translationKey: ResourceLocation get() = minecraft("block.minecraft.${identifier.path}")
    }

    private fun firstText(c: ChatComponent): TextComponent = when (c) {
        is TextComponent -> c
        is BaseComponent -> firstText(c.parts.first())
        else -> error("Unexpected component $c")
    }

    private fun colorOf(c: ChatComponent): RGBAColor? = firstText(c).color
    private fun isItalic(c: ChatComponent): Boolean = FormattingCodes.ITALIC in firstText(c).formatting
    private fun isBold(c: ChatComponent): Boolean = FormattingCodes.BOLD in firstText(c).formatting

    @Test
    fun `every text of a tooltip is in the game's language file`() {
        val source = File("src/main/java/org/libreblock/data/registries/item/behavior/ItemTooltipGenerator.kt").readText()
        val keys = Regex("translate\\(\"([^\"$]+)\"").findAll(source).map { it.groupValues[1] }.toSet()
        assertTrue(keys.size > 20)
        assertEquals(emptySet(), keys - BundledLanguages.texts { it in keys }.getValue("en_us").keys)
    }

    @Test
    fun `nested projectile keeps its name but hides its details`() {
        val fragment = ItemStack(TestItem("disc_fragment_5"))
        val hidden = fragment.copy(components = ItemComponents(
            added = mapOf(minecraft("tooltip_display") to mapOf("hide_tooltip" to true)),
        ))
        val crossbow = ItemStack(TestItem("crossbow"), components = ItemComponents(
            added = mapOf(minecraft("charged_projectiles") to listOf(hidden, hidden, fragment)),
        ))

        val lines = ItemTooltipGenerator.generate(crossbow, ItemTooltipGenerator.TooltipContext(creative = true)).map { it.message }
        assertEquals(listOf(
            "item.minecraft.crossbow",
            "item.minecraft.crossbow.projectile.multiple(2, item.minecraft.disc_fragment_5)",
            "item.minecraft.crossbow.projectile.single([item.minecraft.disc_fragment_5])",
            "  item.minecraft.disc_fragment_5.desc",
        ), lines)
    }

    @Test
    fun `test vector written book title not italic author and generation`() {
        val book = TestItem("written_book")
        val stack = ItemStack(
            book,
            components = ItemComponents(
                added = mapOf(
                    minecraft("written_book_content") to mapOf(
                        "title" to mapOf("raw" to "Diary", "filtered" to null),
                        "author" to "Alex",
                        "generation" to 1,
                        "pages" to emptyList<Any>(),
                        "resolved" to true,
                    ),
                ),
            ),
        )
        val lines = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext())
        assertEquals(3, lines.size)
        assertEquals("Diary", lines[0].message)
        assertEquals(ChatColors.WHITE, colorOf(lines[0]))
        assertFalse(isItalic(lines[0]))

        assertEquals("book.byAuthor(Alex)", lines[1].message)
        assertEquals(ChatColors.GRAY, colorOf(lines[1]))

        assertEquals("book.generation.1", lines[2].message)
        assertEquals(ChatColors.GRAY, colorOf(lines[2]))
    }

    @Test
    fun `written book title and author use the unicode blank test`() {
        val book = TestItem("written_book")
        fun stack(title: String) = ItemStack(
            book,
            components = ItemComponents(
                added = mapOf(
                    minecraft("written_book_content") to mapOf(
                        "title" to mapOf("raw" to title),
                        "author" to title,
                        "generation" to 0,
                        "pages" to emptyList<Any>(),
                    ),
                ),
            ),
        )
        assertEquals(ItemTooltipGenerator.hoverName(stack("\u00A0"), ItemTooltipGenerator.TooltipContext()).message, "item.minecraft.written_book")
        assertEquals(ItemTooltipGenerator.hoverName(stack("\u3000"), ItemTooltipGenerator.TooltipContext()).message, "item.minecraft.written_book")
        assertTrue(ItemTooltipGenerator.generate(stack("\u00A0"), ItemTooltipGenerator.TooltipContext()).none { it.message.startsWith("book.byAuthor") })
        assertEquals(ItemTooltipGenerator.hoverName(stack("\u0085"), ItemTooltipGenerator.TooltipContext()).message, "\u0085")
        assertEquals("book.byAuthor(\u0085)", ItemTooltipGenerator.generate(stack("\u0085"), ItemTooltipGenerator.TooltipContext())[1].message)
        assertEquals(ItemTooltipGenerator.hoverName(stack("\u2028"), ItemTooltipGenerator.TooltipContext()).message, "item.minecraft.written_book")
    }

    @Test
    fun `test vector diamond sword with custom name sharpness and player vs null player`() {
        val sword = TestItem(
            "diamond_sword",
            defaults = mapOf(
                "minecraft:attribute_modifiers" to listOf(
                    mapOf("attribute" to "minecraft:attack_damage", "id" to "minecraft:base_attack_damage", "amount" to 6.0, "operation" to "add_value", "slot" to "mainhand"),
                    mapOf("attribute" to "minecraft:attack_speed", "id" to "minecraft:base_attack_speed", "amount" to -2.4, "operation" to "add_value", "slot" to "mainhand"),
                ),
            ),
        )
        val stack = ItemStack(
            sword,
            components = ItemComponents(
                added = mapOf(
                    minecraft("custom_name") to "Edge",
                    minecraft("enchantments") to mapOf("minecraft:sharpness" to 1),
                ),
            ),
        )

        // Non-null player (base damage 1.0, base speed 4.0)
        val withPlayer = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(hasPlayer = true))
        assertEquals(6, withPlayer.size)
        assertEquals("Edge", withPlayer[0].message)
        assertEquals(ChatColors.AQUA, colorOf(withPlayer[0]))
        assertTrue(isItalic(withPlayer[0]))

        assertEquals("enchantment.minecraft.sharpness enchantment.level.1", withPlayer[1].message)
        assertEquals(ChatColors.GRAY, colorOf(withPlayer[1]))

        assertEquals("", withPlayer[2].message)
        assertEquals("item.modifiers.mainhand", withPlayer[3].message)
        assertEquals(ChatColors.GRAY, colorOf(withPlayer[3]))

        assertEquals(" attribute.modifier.equals.0(7, attribute.name.attack_damage)", withPlayer[4].message)
        assertEquals(ChatColors.DARK_GREEN, (withPlayer[4] as BaseComponent).parts[1].let(::colorOf))

        assertEquals(" attribute.modifier.equals.0(1.6, attribute.name.attack_speed)", withPlayer[5].message)
        assertEquals(ChatColors.DARK_GREEN, (withPlayer[5] as BaseComponent).parts[1].let(::colorOf))

        // Null player -> plus.0 6 (blue) and take.0 2.4 (red), no equals.0
        val noPlayer = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(hasPlayer = false))
        assertEquals(6, noPlayer.size)
        assertEquals("attribute.modifier.plus.0(6, attribute.name.attack_damage)", noPlayer[4].message)
        assertEquals(ChatColors.BLUE, colorOf(noPlayer[4]))
        assertEquals("attribute.modifier.take.0(2.4, attribute.name.attack_speed)", noPlayer[5].message)
        assertEquals(ChatColors.RED, colorOf(noPlayer[5]))
    }

    @Test
    fun `test vector potion custom speed II with duration scale 0_5`() {
        val potion = TestItem("potion")
        val stack = ItemStack(
            potion,
            components = ItemComponents(
                added = mapOf(
                    minecraft("potion_contents") to mapOf(
                        "custom_name" to "swiftness",
                        "custom_effects" to listOf(
                            mapOf("id" to "minecraft:speed", "amplifier" to 1, "duration" to 3600),
                        ),
                    ),
                    minecraft("potion_duration_scale") to 0.5f,
                ),
            ),
        )
        val lines = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(tickRate = 20.0f))
        assertEquals(5, lines.size)
        assertEquals("item.minecraft.potion.effect.swiftness", lines[0].message)
        assertEquals(ChatColors.WHITE, colorOf(lines[0]))

        assertEquals("potion.withDuration(potion.withAmplifier(effect.minecraft.speed, potion.potency.1), 01:30)", lines[1].message)
        assertEquals(ChatColors.BLUE, colorOf(lines[1]))

        assertEquals("", lines[2].message)
        assertEquals("potion.whenDrank", lines[3].message)
        assertEquals(ChatColors.DARK_PURPLE, colorOf(lines[3]))

        assertEquals("attribute.modifier.plus.2(40, attribute.name.movement_speed)", lines[4].message)
        assertEquals(ChatColors.BLUE, colorOf(lines[4]))
    }

    @Test
    fun `test vector tropical fish bucket predefined vs non-predefined`() {
        val bucket = TestItem("tropical_fish_bucket")
        val predefined = ItemStack(
            bucket,
            components = ItemComponents(
                added = mapOf(
                    minecraft("tropical_fish/pattern") to "kob",
                    minecraft("tropical_fish/base_color") to "orange",
                    minecraft("tropical_fish/pattern_color") to "white",
                ),
            ),
        )
        val linesPre = ItemTooltipGenerator.generate(predefined, ItemTooltipGenerator.TooltipContext())
        assertEquals(2, linesPre.size)
        assertEquals("entity.minecraft.tropical_fish.predefined.5", linesPre[1].message)
        assertEquals(ChatColors.GRAY, colorOf(linesPre[1]))
        assertTrue(isItalic(linesPre[1]))

        val custom = ItemStack(
            bucket,
            components = ItemComponents(
                added = mapOf(
                    minecraft("tropical_fish/pattern") to "kob",
                    minecraft("tropical_fish/base_color") to "orange",
                    minecraft("tropical_fish/pattern_color") to "blue",
                ),
            ),
        )
        val linesCustom = ItemTooltipGenerator.generate(custom, ItemTooltipGenerator.TooltipContext())
        assertEquals(3, linesCustom.size)
        assertEquals("entity.minecraft.tropical_fish.type.kob", linesCustom[1].message)
        assertEquals(ChatColors.GRAY, colorOf(linesCustom[1]))
        assertTrue(isItalic(linesCustom[1]))
        assertEquals("color.minecraft.orange, color.minecraft.blue", linesCustom[2].message)
        assertEquals(ChatColors.GRAY, colorOf(linesCustom[2]))
        assertTrue(isItalic(linesCustom[2]))
    }

    @Test
    fun `test vector beehive honey_level 5 vs 6`() {
        val hive = TestItem("beehive")
        val five = ItemStack(hive, components = ItemComponents(added = mapOf(minecraft("block_state") to mapOf("honey_level" to "5"))))
        val six = ItemStack(hive, components = ItemComponents(added = mapOf(minecraft("block_state") to mapOf("honey_level" to "6"))))

        val lines5 = ItemTooltipGenerator.generate(five, ItemTooltipGenerator.TooltipContext())
        assertEquals(2, lines5.size)
        assertEquals("container.beehive.honey(5, 5)", lines5[1].message)
        assertEquals(ChatColors.GRAY, colorOf(lines5[1]))

        val lines6 = ItemTooltipGenerator.generate(six, ItemTooltipGenerator.TooltipContext())
        assertEquals(1, lines6.size)
    }

    @Test
    fun `test vector leather helmet dyed color normal advanced and alpha edge case`() {
        val helmet = TestItem("leather_helmet")
        val stack = ItemStack(helmet, components = ItemComponents(added = mapOf(minecraft("dyed_color") to 0x1A2B3C)))

        val normal = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(advanced = false))
        assertEquals("item.dyed", normal[1].message)
        assertEquals(ChatColors.GRAY, colorOf(normal[1]))
        assertTrue(isItalic(normal[1]))

        val adv = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(advanced = true))
        assertEquals("item.color(#1A2B3C)", adv[1].message)
        assertEquals(ChatColors.GRAY, colorOf(adv[1]))
        assertFalse(isItalic(adv[1]))

        // Edge case: nonzero alpha byte produces 8 hex digits without masking
        val withAlpha = ItemStack(helmet, components = ItemComponents(added = mapOf(minecraft("dyed_color") to 0xFF1A2B3C.toInt())))
        val advAlpha = ItemTooltipGenerator.generate(withAlpha, ItemTooltipGenerator.TooltipContext(advanced = true))
        assertEquals("item.color(#FF1A2B3C)", advAlpha[1].message)
    }

    @Test
    fun `test vector decorated pot ordering front left back`() {
        val pot = TestItem("decorated_pot")
        val brick = TestItem("brick")
        val archer = TestItem("archer_pottery_sherd")
        val armsUp = TestItem("arms_up_pottery_sherd")
        val lookup = mapOf(
            "minecraft:brick" to brick,
            "minecraft:archer_pottery_sherd" to archer,
            "minecraft:arms_up_pottery_sherd" to armsUp,
        )
        val stack = ItemStack(
            pot,
            components = ItemComponents(
                added = mapOf(
                    minecraft("pot_decorations") to mapOf(
                        "back" to "minecraft:brick",
                        "left" to "minecraft:archer_pottery_sherd",
                        "right" to null,
                        "front" to "minecraft:arms_up_pottery_sherd",
                    ),
                ),
            ),
        )
        val lines = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(itemLookup = { lookup[it.toString()] }))
        assertEquals(5, lines.size)
        assertEquals("", lines[1].message)
        assertEquals("item.minecraft.arms_up_pottery_sherd", lines[2].message)
        assertEquals(ChatColors.GRAY, colorOf(lines[2]))
        assertEquals("item.minecraft.archer_pottery_sherd", lines[3].message)
        assertEquals("item.minecraft.brick", lines[4].message)
    }

    @Test
    fun `test vector spawner without block_entity_data`() {
        val spawner = TestItem("spawner")
        val lines = ItemTooltipGenerator.generate(ItemStack(spawner), ItemTooltipGenerator.TooltipContext())
        assertEquals(4, lines.size)
        assertEquals("", lines[1].message)
        assertEquals("block.minecraft.spawner.desc1", lines[2].message)
        assertEquals(ChatColors.GRAY, colorOf(lines[2]))

        val desc2Line = lines[3] as BaseComponent
        assertEquals(" ", desc2Line.parts[0].message)
        assertNull(colorOf(desc2Line.parts[0]))
        assertEquals("block.minecraft.spawner.desc2", desc2Line.parts[1].message)
        assertEquals(ChatColors.BLUE, colorOf(desc2Line.parts[1]))
    }

    @Test
    fun `test vectors hide_tooltip empty vs command_block OP warning`() {
        val stone = TestItem("stone")
        val hiddenStone = ItemStack(
            stone,
            components = ItemComponents(added = mapOf(minecraft("tooltip_display") to mapOf("hide_tooltip" to true))),
        )
        val stoneLines = ItemTooltipGenerator.generate(hiddenStone, ItemTooltipGenerator.TooltipContext(creative = false, gamemasterPermission = false))
        assertTrue(stoneLines.isEmpty())

        val cmdBlock = TestBlockItem("command_block")
        val hiddenCmd = ItemStack(
            cmdBlock,
            components = ItemComponents(
                added = mapOf(
                    minecraft("tooltip_display") to mapOf("hide_tooltip" to true),
                    minecraft("block_entity_data") to mapOf("id" to "minecraft:command_block"),
                ),
            ),
        )
        val opLines = ItemTooltipGenerator.generate(hiddenCmd, ItemTooltipGenerator.TooltipContext(creative = false, gamemasterPermission = true))
        assertEquals(3, opLines.size)
        assertEquals("item.op_block_warning.line1", opLines[0].message)
        assertEquals(ChatColors.RED, colorOf(opLines[0]))
        assertTrue(isBold(opLines[0]))
        assertEquals("item.op_block_warning.line2", opLines[1].message)
        assertEquals(ChatColors.RED, colorOf(opLines[1]))
        assertFalse(isBold(opLines[1]))
        assertEquals("item.op_block_warning.line3", opLines[2].message)
        assertEquals(ChatColors.RED, colorOf(opLines[2]))
    }

    @Test
    fun `op warning covers any block item naming an op restricted block entity`() {
        val data = mapOf(minecraft("block_entity_data") to mapOf("id" to "minecraft:command_block"))
        val chest = ItemStack(TestBlockItem("chest"), components = ItemComponents(added = data))
        val lines = ItemTooltipGenerator.generate(chest, ItemTooltipGenerator.TooltipContext(gamemasterPermission = true))
        assertEquals(listOf("item.op_block_warning.line1", "item.op_block_warning.line2", "item.op_block_warning.line3"), lines.takeLast(3).map { it.message })

        val stick = ItemStack(TestItem("stick"), components = ItemComponents(added = data))
        assertTrue(ItemTooltipGenerator.generate(stick, ItemTooltipGenerator.TooltipContext(gamemasterPermission = true)).none { it.message.contains("item.op_warning") })
    }

    @Test
    fun `edge cases empty vs glowing sign text and stored enchantments rarity`() {
        val sign = TestItem("oak_sign")
        val emptySign = ItemStack(
            sign,
            components = ItemComponents(
                added = mapOf(
                    minecraft("sign_text_front") to mapOf(
                        "messages" to listOf("", "", "", ""),
                        "filtered_messages" to null,
                        "color" to "black",
                        "has_glowing_text" to false,
                    ),
                ),
            ),
        )
        assertEquals(1, ItemTooltipGenerator.generate(emptySign, ItemTooltipGenerator.TooltipContext()).size)

        val glowingBlankSign = ItemStack(
            sign,
            components = ItemComponents(
                added = mapOf(
                    minecraft("sign_text_front") to mapOf(
                        "messages" to listOf("", "", "", ""),
                        "filtered_messages" to null,
                        "color" to "black",
                        "has_glowing_text" to true,
                    ),
                ),
            ),
        )
        val glowingLines = ItemTooltipGenerator.generate(glowingBlankSign, ItemTooltipGenerator.TooltipContext())
        assertEquals(6, glowingLines.size) // name + sign.front_text + 4 indented blank lines
        assertEquals("sign.front_text", glowingLines[1].message)
        assertEquals("  ", glowingLines[2].message)

        // stored_enchantments does NOT upgrade rarity
        val enchBook = TestItem("enchanted_book")
        val storedStack = ItemStack(
            enchBook,
            components = ItemComponents(added = mapOf(minecraft("stored_enchantments") to mapOf("minecraft:sharpness" to 1))),
        )
        val storedLines = ItemTooltipGenerator.generate(storedStack, ItemTooltipGenerator.TooltipContext())
        assertEquals(ChatColors.WHITE, colorOf(storedLines[0]))
    }


    @Test
    fun `level 0 enchantments are listed only when not in the tooltip order`() {
        val book = ItemStack(
            TestItem("enchanted_book"),
            components = ItemComponents(added = mapOf(minecraft("stored_enchantments") to mapOf("minecraft:sharpness" to 0, "minecraft:unbreaking" to 0, "minecraft:efficiency" to 2))),
        )
        val lines = ItemTooltipGenerator.generate(book, ItemTooltipGenerator.TooltipContext(tooltipOrder = listOf(minecraft("sharpness"), minecraft("efficiency"))))
        assertEquals(listOf("enchantment.minecraft.efficiency enchantment.level.2", "enchantment.minecraft.unbreaking enchantment.level.0"), lines.drop(1).map { it.message })
    }

    @Test
    fun `base name defaults to item name or empty text and container count argument order`() {
        val unnamed = TestItem("stone", itemName = false)
        assertEquals("", ItemTooltipGenerator.hoverName(ItemStack(unnamed), ItemTooltipGenerator.TooltipContext()).message)
        val named = TestItem("stone")
        assertEquals("item.minecraft.stone", ItemTooltipGenerator.hoverName(ItemStack(named), ItemTooltipGenerator.TooltipContext()).message)
        val custom = ItemStack(
            TestItem("shulker_box"),
            components = ItemComponents(
                added = mapOf(
                    minecraft("container") to listOf(ItemStack(unnamed, 7, components = ItemComponents(added = mapOf(minecraft("custom_name") to "Rock")))),
                ),
            ),
        )
        val lines = ItemTooltipGenerator.generate(custom, ItemTooltipGenerator.TooltipContext())
        assertEquals("item.minecraft.shulker_box", lines[0].message)
        assertEquals("container.shulkerBox.itemCount(7, Rock)", lines[1].message)
    }

    @Test
    fun `empty can_break and can_place_on emit header and nested projectile drops operator permission`() {
        val stone = TestItem("stone")
        val stack = ItemStack(
            stone,
            components = ItemComponents(
                added = mapOf(
                    minecraft("can_break") to emptyList<Any>(),
                    minecraft("can_place_on") to emptyList<Any>(),
                ),
            ),
        )
        assertEquals(listOf("item.minecraft.stone", "", "item.canBreak", "", "item.canPlace"), ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext()).map { it.message })

        val commandBlock = TestItem("command_block")
        val projectile = ItemStack(commandBlock, components = ItemComponents(added = mapOf(minecraft("block_entity_data") to mapOf("id" to "minecraft:command_block"))))
        val crossbow = ItemStack(
            TestItem("crossbow"),
            components = ItemComponents(added = mapOf(minecraft("charged_projectiles") to listOf(projectile))),
        )
        val lines = ItemTooltipGenerator.generate(crossbow, ItemTooltipGenerator.TooltipContext(gamemasterPermission = true))
        assertTrue(lines.none { it.message.contains("item.op_warning") })
    }

    @Test
    fun `custom name and lore keep their own italic and colour over the wrapping style`() {
        val stack = ItemStack(
            TestItem("stone"),
            components = ItemComponents(
                added = mapOf(
                    minecraft("custom_name") to mapOf("text" to "Fancy", "color" to "gold", "italic" to false),
                    minecraft("rarity") to "epic",
                    minecraft("lore") to listOf(mapOf("text" to "Plain", "italic" to false), "Styled", mapOf("text" to "Red", "color" to "red")),
                ),
            ),
        )
        val lines = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext())
        assertEquals(listOf("Fancy", "Plain", "Styled", "Red"), lines.map { it.message })
        assertEquals(ChatColors.GOLD, colorOf(lines[0]))
        assertFalse(isItalic(lines[0]))
        assertEquals(ChatColors.DARK_PURPLE, colorOf(lines[1]))
        assertFalse(isItalic(lines[1]))
        assertEquals(ChatColors.DARK_PURPLE, colorOf(lines[2]))
        assertTrue(isItalic(lines[2]))
        assertEquals(ChatColors.RED, colorOf(lines[3]))
        assertTrue(isItalic(lines[3]))

        val plainName = ItemStack(TestItem("stone"), components = ItemComponents(added = mapOf(minecraft("custom_name") to mapOf("text" to "Named"), minecraft("rarity") to "epic")))
        val name = ItemTooltipGenerator.generate(plainName, ItemTooltipGenerator.TooltipContext())[0]
        assertEquals(ChatColors.LIGHT_PURPLE, colorOf(name))
        assertTrue(isItalic(name))
    }

    private fun banner(layers: List<Map<String, Any?>>, translations: Map<String, String>? = null, id: String = "white_banner"): List<ChatComponent> {
        val stack = ItemStack(TestItem(id), components = ItemComponents(added = mapOf(minecraft("banner_patterns") to layers)))
        val translator = translations?.let { LanguageFile("en_us", "minecraft", it.toMutableMap()) }
        return ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(translator = translator)).drop(1)
    }

    private fun layer(key: String, color: Int) = mapOf("pattern" to mapOf("asset_id" to "minecraft:creeper", "translation_key" to key), "color" to color)

    @Test
    fun `banner layers are gray lines named by pattern and colour`() {
        val creeper = mapOf("pattern" to "minecraft:creeper", "color" to 14)
        for (id in listOf("white_banner", "shield")) {
            val line = banner(listOf(creeper), id = id).single()
            assertEquals("block.minecraft.banner.creeper.red", line.message)
            assertEquals(ChatColors.GRAY, colorOf(line))
        }
        val names = banner(List(8) { layer("layer$it", 0) }).map { it.message }
        assertEquals(List(6) { "layer$it.white" }, names)
    }

    @Test
    fun `a banner pattern key without translation is shown with its colour`() {
        for (translations in listOf(emptyMap(), mapOf("mod.star" to "Star"))) {
            val line = banner(listOf(layer("mod.star", 3)), translations).single()
            assertEquals("mod.star.light_blue", line.message)
            assertEquals(ChatColors.GRAY, colorOf(line))
        }
        assertEquals("Star!", banner(listOf(layer("mod.star", 3)), mapOf("mod.star.light_blue" to "Star!")).single().message)
        assertEquals(".red", banner(listOf(layer("", 14)), emptyMap()).single().message)
        assertEquals("My Pattern: Star.red", banner(listOf(layer("My Pattern: Star", 14)), emptyMap()).single().message)
    }

    @Test
    fun `the coloured shield name replaces the item name but not the custom name`() {
        val name = minecraft("item_name") to TextComponent("A")
        fun shield(vararg components: Pair<ResourceLocation, Any?>) = ItemTooltipGenerator.generate(ItemStack(TestItem("shield"), components = ItemComponents(added = mapOf(*components))), ItemTooltipGenerator.TooltipContext()).first().message
        assertEquals("item.minecraft.shield.red", shield(minecraft("base_color") to 14, name))
        assertEquals("B", shield(minecraft("base_color") to 14, name, minecraft("custom_name") to TextComponent("B")))
        assertEquals("item.minecraft.shield", shield())
    }

    @Test
    fun `banner pattern items have only their name`() {
        val item = TestItem("creeper_banner_pattern", mapOf("minecraft:rarity" to "uncommon"))
        val stack = ItemStack(item, components = ItemComponents(added = mapOf(minecraft("provides_banner_patterns") to "#minecraft:pattern_item/creeper")))
        val translations = mutableMapOf(
            "item.minecraft.creeper_banner_pattern" to "Banner Pattern",
            "item.minecraft.creeper_banner_pattern.desc" to "Creeper Charge",
            "item.minecraft.creeper_banner_pattern.new" to "Creeper Charge Banner Pattern",
        )
        translations.applyDeprecations("""{"removed":["item.minecraft.creeper_banner_pattern.desc"],"renamed":{"item.minecraft.creeper_banner_pattern.new":"item.minecraft.creeper_banner_pattern"}}""".toByteArray())
        val line = ItemTooltipGenerator.generate(stack, ItemTooltipGenerator.TooltipContext(translator = LanguageFile("en_us", "minecraft", translations))).single()
        assertEquals("Creeper Charge Banner Pattern", line.message)
        assertEquals(ChatColors.YELLOW, colorOf(line))
    }

}
