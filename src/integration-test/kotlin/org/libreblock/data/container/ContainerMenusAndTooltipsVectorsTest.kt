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

package org.libreblock.data.container

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Rarities
import org.libreblock.data.Trade
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.*
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.horse.Donkey
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.horse.SkeletonHorse
import org.libreblock.data.entities.entities.animal.water.Nautilus
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.gui.screen.container.*
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.chat.CommandC2SP
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.recipes.book.ClientRecipeBook
import org.libreblock.recipes.book.RecipeBookCategories
import org.libreblock.recipes.book.RecipeBookEntry
import org.libreblock.recipes.book.RecipeBookTypes
import org.libreblock.recipes.book.RecipeBookWidget
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import org.testng.Assert.*
import org.testng.annotations.Test

/** Integration tests encoding menu layouts, icons, mount slots, Tab order, tooltips, recipe book and lectern vectors. */
@Test(groups = ["container"])
class ContainerMenusAndTooltipsVectorsTest {

    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY): ItemStack {
        val item = registries.item[minecraft(name)]!!
        return ItemStack(item, count = count, components = components)
    }

    fun `all 26 menu factories and slot layouts`() {
        val s = createSession()
        val expected = listOf(
            "generic_9x1" to 45, "generic_9x2" to 54, "generic_9x3" to 63, "generic_9x4" to 72, "generic_9x5" to 81, "generic_9x6" to 90,
            "generic_3x3" to 45, "crafter_3x3" to 46, "jukebox" to 63, "anvil" to 39, "beacon" to 37,
            "blast_furnace" to 39, "brewing_stand" to 41, "crafting" to 46, "enchantment" to 38, "furnace" to 39,
            "grindstone" to 39, "hopper" to 41, "lectern" to 1, "loom" to 40, "merchant" to 39,
            "shulker_box" to 63, "smithing" to 40, "smoker" to 39, "cartography_table" to 39, "stonecutter" to 38,
        )
        for ((name, slotCount) in expected) {
            val type = ContainerTestUtil.menuType(name)
            val factory = type.factory
            assertNotNull(factory, "Missing factory for $name")
            val menu = factory!!.build(s, type, null, 0, 1)
            assertEquals(menu.slots.size, slotCount, "Slot count mismatch for $name")
        }
        // Vector 721 & 645: player inventory slots, icons and holderless result
        val inv = s.player.items.inventory
        assertEquals(inv.slots.size, 46)
        assertFalse(inv.slots[0].mayPlace(s.item("stone")))
        assertTrue(inv.slots[0].holderless)
        assertEquals(inv.slots[5].icon, "container/slot/helmet")
        assertEquals(inv.slots[6].icon, "container/slot/chestplate")
        assertEquals(inv.slots[7].icon, "container/slot/leggings")
        assertEquals(inv.slots[8].icon, "container/slot/boots")
        assertEquals(inv.slots[45].icon, "container/slot/shield")
        // Vectors 646, 647: brewing & enchanting icons
        val brewing = BrewingStandMenu(s, ContainerTestUtil.menuType("brewing_stand"), null, 1)
        for (i in 0..2) assertEquals(brewing.slots[i].icon, "container/slot/potion")
        assertNull(brewing.slots[3].icon)
        assertEquals(brewing.slots[4].icon, "container/slot/brewing_fuel")
        val ench = EnchantmentMenu(s, ContainerTestUtil.menuType("enchantment"), null, 1)
        assertNull(ench.slots[0].icon)
        assertEquals(ench.slots[1].icon, "container/slot/lapis_lazuli")
        // Vectors 648, 841: creative inventory tab wrapped slots keep icons and holder
        val creative = ContainerTestUtil.createCreative(s)
        creative.selectTab(CreativeTabs.INVENTORY)
        assertEquals(creative.slots[0].x, 54)
        assertEquals(creative.slots[0].y, 6)
        assertEquals(creative.slots[0].icon, "container/slot/helmet")
        val offhandWrapped = creative.slots[40]
        assertEquals(offhandWrapped.x, 35)
        assertEquals(offhandWrapped.y, 20)
        assertEquals(offhandWrapped.icon, "container/slot/shield")
        assertFalse(offhandWrapped.holderless)
        // Vectors 808, 839, 840: holderless result slots & crafter hoverHighlight=false
        val craft = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        assertTrue(craft.slots[0].holderless)
        assertFalse(craft.slots[37].holderless)
        val crafter = CrafterMenu(s, ContainerTestUtil.menuType("crafter_3x3"), null, 1)
        assertTrue(crafter.slots[45].holderless)
        assertFalse(crafter.slots[45].hoverHighlight)
    }

    fun `mount slot layouts active states icons and Tab order vectors 637 to 643 and 791 to 802`() {
        val s = createSession()
        val horseType = s.registries.entityType[minecraft("horse")]!!
        val skeletonType = s.registries.entityType[minecraft("skeleton_horse")]!!
        val donkeyType = s.registries.entityType[minecraft("donkey")]!!
        val llamaType = s.registries.entityType[minecraft("llama")]!!
        val nautilusType = EntityType(minecraft("nautilus"), null, 0.875f, 0.95f, factory = Nautilus)
        // Register vanilla entity tags on session
        val saddleTag = Tag<RegistryItem>(setOf(horseType, skeletonType, donkeyType, nautilusType))
        val armorTag = Tag<RegistryItem>(setOf(horseType))
        s.tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(HorseMenu.CAN_EQUIP_SADDLE to saddleTag, HorseMenu.CAN_WEAR_HORSE_ARMOR to armorTag))))

        // Vector 637: horse with columns=5
        val horse = Horse(s, horseType, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val horseMenu = HorseMenu(s, 2, 5, horse)
        assertEquals(horseMenu.slots[2].x, 80); assertEquals(horseMenu.slots[2].y, 18)
        assertEquals(horseMenu.slots[6].x, 152); assertEquals(horseMenu.slots[6].y, 18)
        assertEquals(horseMenu.slots[7].x, 80); assertEquals(horseMenu.slots[7].y, 36)
        assertEquals(horseMenu.slots[16].x, 152); assertEquals(horseMenu.slots[16].y, 54)
        assertEquals(horseMenu.playerStart, 17)
        // Vector 641: horse both active, saddle + horse_armor
        assertTrue(horseMenu.slots[0].active)
        assertTrue(horseMenu.slots[1].active)
        assertEquals(horseMenu.slots[0].icon, "container/slot/saddle")
        assertEquals(horseMenu.slots[1].icon, "container/slot/horse_armor")

        // Vector 638, 640, 797: llama -> slot 0 inactive, slot 1 active with llama_armor, Tab focuses slot 1
        val llama = Llama(s, llamaType, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val llamaMenu = HorseMenu(s, 2, 0, llama)
        assertFalse(llamaMenu.slots[0].active)
        assertTrue(llamaMenu.slots[1].active)
        assertEquals(llamaMenu.slots[1].icon, "container/slot/llama_armor")
        val llamaTab = TabOrder().apply { addSlots(llamaMenu) }
        assertSame(llamaTab.step(), llamaMenu.slots[1])

        // Vector 642: skeleton horse -> slot 0 active, slot 1 inactive
        val skel = SkeletonHorse(s, skeletonType, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val skelMenu = HorseMenu(s, 2, 0, skel)
        assertTrue(skelMenu.slots[0].active)
        assertFalse(skelMenu.slots[1].active)

        // Vector 798: untamed donkey -> both equipment slots inactive, Tab skips to inventory slot 2
        val donkey = Donkey(s, donkeyType, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val donkeyMenu = HorseMenu(s, 2, 0, donkey)
        assertFalse(donkeyMenu.slots[0].active)
        assertFalse(donkeyMenu.slots[1].active)
        val donkeyTab = TabOrder().apply { addSlots(donkeyMenu) }
        assertSame(donkeyTab.step(), donkeyMenu.slots[2])

        // Vector 643: tamed adult nautilus -> both active with nautilus_armor_inventory
        val nautilus = Nautilus(s, nautilusType, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val nautMenu = NautilusMenu(s, 2, 0, nautilus)
        assertEquals(nautMenu.slots[0].icon, "container/slot/saddle")
        assertEquals(nautMenu.slots[1].icon, "container/slot/nautilus_armor_inventory")

        // Vectors 794, 795, 796: Brewing stand Tab order: fuel 4, ingredient 3, bottle 0, inv 5, hotbar 32, wrap to 4
        val brewing = BrewingStandMenu(s, ContainerTestUtil.menuType("brewing_stand"), null, 1)
        val bTab = TabOrder().apply { addSlots(brewing) }
        assertSame(bTab.step(), brewing.slots[4])
        assertSame(bTab.step(), brewing.slots[3])
        assertSame(bTab.step(), brewing.slots[0])
        assertSame(bTab.step(), brewing.slots[5])
        assertSame(bTab.step(), brewing.slots[32])
        assertSame(bTab.step(), brewing.slots[4])
        // Shift+Tab from hotbar 32 -> inv 5
        bTab.focus(brewing.slots[32])
        assertSame(bTab.step(backward = true), brewing.slots[5])
        // Shift+Tab from bottle 0 -> ingredient 3
        bTab.focus(brewing.slots[0])
        assertSame(bTab.step(backward = true), brewing.slots[3])

        // Vectors 791, 792, 793: Beacon Tab order
        val beacon = BeaconMenu(s, ContainerTestUtil.menuType("beacon"), null, 1)
        beacon.setData(0, 1)
        val bState = BeaconState(beacon)
        val beaconTab = TabOrder().apply {
            add("speed", 3) { if (bState.isActive(0)) "speed" else null }
            add("haste", 3) { if (bState.isActive(0)) "haste" else null }
            add("resistance", 3) { if (bState.isActive(1)) "resistance" else null }
            add("jump_boost", 3) { if (bState.isActive(1)) "jump_boost" else null }
            add("strength", 3) { if (bState.isActive(2)) "strength" else null }
            add("regeneration", 3) { if (bState.isActive(3)) "regeneration" else null }
            add("upgrade", 3) { if (bState.upgradeVisible && bState.isActive(3)) "upgrade" else null }
            add("confirm", 7) { if (bState.confirmActive) "confirm" else null }
            add("cancel", 7) { "cancel" }
            addSlots(beacon)
        }
        assertEquals(beaconTab.step(), "speed")
        assertEquals(beaconTab.step(), "haste")
        assertSame(beaconTab.step(), beacon.slots[0])
        assertEquals(beaconTab.step(), "cancel")
        assertSame(beaconTab.step(), beacon.slots[1])
        assertSame(beaconTab.step(), beacon.slots[28])
        assertEquals(beaconTab.step(), "speed")
        // Shift+Tab from slot 1 -> cancel
        beaconTab.focus(beacon.slots[1])
        assertEquals(beaconTab.step(backward = true), "cancel")

        // Vector 799: Enchanting costs 0 -> slot 0, slot 2, slot 29
        val ench = EnchantmentMenu(s, ContainerTestUtil.menuType("enchantment"), null, 1)
        val enchTab = TabOrder().apply {
            add("options", 7) { (0 until 3).firstOrNull { ench.active(it) } }
            addSlots(ench)
        }
        assertSame(enchTab.step(), ench.slots[0])
        assertSame(enchTab.step(), ench.slots[2])
        assertSame(enchTab.step(), ench.slots[29])

        // Vector 800: Merchant with 3 offers -> trade 0 then payment 0
        val merch = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 1)
        merch.update(List(3) { Trade(s.item("emerald"), s.item("bread"), null, true, 0, 12, 1, 0, 0f, 0) }, 1, 0, true, true)
        val mTab = TabOrder().apply {
            add("trades", 3) { if (merch.offers.isNotEmpty()) "trade0" else null }
            addSlots(merch)
        }
        assertEquals(mTab.step(), "trade0")
        assertSame(mTab.step(), merch.slots[0])

        // Vectors 801, 802: Player inventory book hidden -> armour 5, grid 1, result 0, toggle, inv 9
        val inv = s.player.items.inventory
        val pTab = TabOrder().apply {
            add("toggle", 9) { "toggle" }
            addSlots(inv)
        }
        assertSame(pTab.focusFirst(), inv.slots[5])
        assertSame(pTab.step(), inv.slots[1])
        assertSame(pTab.step(), inv.slots[0])
        assertEquals(pTab.step(), "toggle")
        assertSame(pTab.step(), inv.slots[9])
    }

    fun `tooltip rarity container attributes bundle advanced and enchant clue vectors 719 to 742`() {
        val s = createSession()
        // Vectors 725-728: effective rarity
        val stoneEnch = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.ENCHANTMENTS to mapOf(0 to 1))))
        assertEquals(ContainerTooltips.effectiveRarity(s, stoneEnch), Rarities.RARE)
        val rareEnch = s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.RARITY to 2, ItemRules.ENCHANTMENTS to mapOf(0 to 1))))
        assertEquals(ContainerTooltips.effectiveRarity(s, rareEnch), Rarities.EPIC)
        val epicEnch = s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.RARITY to 3, ItemRules.ENCHANTMENTS to mapOf(0 to 1))))
        assertEquals(ContainerTooltips.effectiveRarity(s, epicEnch), Rarities.EPIC)
        val uncommonStored = s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.RARITY to 1, ItemRules.STORED_ENCHANTMENTS to mapOf(0 to 1))))
        assertEquals(ContainerTooltips.effectiveRarity(s, uncommonStored), Rarities.UNCOMMON)

        // Vector 724: container component with 6 stacks -> 5 item lines + 1 more_items line
        val sixStacks = List(6) { s.item("stone", 1) }
        val box = s.item("shulker_box", 1, ItemComponents(added = mapOf(ContainerTooltips.CONTAINER to sixStacks)))
        val boxLines = ContainerTooltips.buildLines(s, box)
        assertEquals(boxLines.size, 1 + 5 + 1) // title + 5 items + 1 more_items

        // Vectors 729, 730: attribute modifier group order & hidden omitted
        val attrs = listOf(
            mapOf("slot" to "head", "amount" to 2.0, "type" to "minecraft:armor"),
            mapOf("slot" to "mainhand", "amount" to 5.0, "type" to "minecraft:attack_damage"),
        )
        val sword = s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.ATTRIBUTE_MODIFIERS to attrs)))
        val attrLines = ContainerTooltips.buildLines(s, sword).map { it.message }
        val mainIdx = attrLines.indexOfFirst { it.contains("mainhand") || it.contains("Main Hand") }
        val headIdx = attrLines.indexOfFirst { it.contains("head") || it.contains("Head") }
        assertTrue(mainIdx > 0 && headIdx > mainIdx, "Expected mainhand before head: $attrLines")
        val hiddenAttr = s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.ATTRIBUTE_MODIFIERS to listOf(mapOf("slot" to "hand", "amount" to 1.0, "display" to mapOf("type" to "hidden"))))))
        assertEquals(ContainerTooltips.buildLines(s, hiddenAttr).size, 1)

        // Vectors 731, 732, 733: bundle previews
        val bundle13 = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to List(13) { s.item("stone", 1) })))
        val p13 = ContainerTooltips.bundlePreview(s, bundle13)!!
        assertEquals(p13.rows, 3)
        assertEquals(p13.shown, 8)
        assertEquals(p13.hidden, 5)
        val bundleFull = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to listOf(s.item("stone", 64)))))
        val pFull = ContainerTooltips.bundlePreview(s, bundleFull)!!
        assertTrue(pFull.full)
        assertEquals(pFull.fillWidth, 94)
        val bundleEmpty = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to emptyList<ItemStack>())))
        assertTrue(ContainerTooltips.bundlePreview(s, bundleEmpty)!!.empty)

        // Vectors 734, 735, 736: advanced tooltips on/off + durability
        val damaged = s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.MAX_DAMAGE to 250, ContainerTooltips.DAMAGE to 10)))
        val language = s.language
        s.language = ARGUMENTS
        val advLines = ContainerTooltips.buildLines(s, damaged, advanced = true).map { it.message }
        s.language = language
        assertTrue(advLines.any { it.contains("240") && it.contains("250") })
        assertTrue(advLines.any { it == "minecraft:stone" })
        val regIdx = advLines.indexOf("minecraft:stone")
        assertTrue(advLines[regIdx - 1].contains("240"))
        assertEquals(ContainerTooltips.buildLines(s, damaged, advanced = false).size, 1)
        // item/client-behavior 38.1 and 49.1: unbreakable or undamaged stacks have no durability line, damage is clamped to the maximum
        assertEquals(ContainerTooltips.durability(s, damaged), Pair(10, 250))
        assertEquals(ContainerTooltips.durability(s, s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.MAX_DAMAGE to 250, ContainerTooltips.DAMAGE to 10, ContainerTooltips.UNBREAKABLE to Unit)))), null)
        assertEquals(ContainerTooltips.durability(s, s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.MAX_DAMAGE to 250, ContainerTooltips.DAMAGE to 0)))), null)
        assertEquals(ContainerTooltips.durability(s, s.item("stone", 1, ItemComponents(added = mapOf(ItemRules.MAX_DAMAGE to 250, ContainerTooltips.DAMAGE to 300)))), Pair(250, 250))
        // item/client-behavior edge case "Dyed color alpha bits": the advanced colour line formats the raw integer
        s.language = ARGUMENTS
        val dyedLines = ContainerTooltips.buildLines(s, s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.DYED_COLOR to 0x1A2B3C))), advanced = true).map { it.message }
        val alphaLines = ContainerTooltips.buildLines(s, s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.DYED_COLOR to 0x7F1A2B3C))), advanced = true).map { it.message }
        s.language = language
        assertTrue(dyedLines.any { "#1A2B3C" in it }, "$dyedLines")
        assertTrue(alphaLines.any { "#7F1A2B3C" in it }, "$alphaLines")

        // Vector 742: custom tooltip_style sprites
        val styled = s.item("stone", 1, ItemComponents(added = mapOf(ContainerTooltips.TOOLTIP_STYLE to "minecraft:custom")))
        assertEquals(ContainerTooltips.styleSprites(s, styled), Pair("tooltip/custom_background", "tooltip/custom_frame"))

        // Vectors 719, 720: enchantment clue tooltips
        val enchMenu = EnchantmentMenu(s, ContainerTestUtil.menuType("enchantment"), null, 1)
        enchMenu.setData(0, 5)
        enchMenu.setItem(1, s.item("lapis_lazuli", 3))
        s.player.experienceCondition = s.player.experienceCondition.copy(level = 5)
        assertTrue(EnchantmentScreen.optionTooltip(enchMenu, 0).isEmpty())
        enchMenu.setData(4, 0) // clue id 0
        enchMenu.setData(7, 2) // level clue 2
        val clueLines = EnchantmentScreen.optionTooltip(enchMenu, 0)
        assertEquals(clueLines.size, 4) // clue, blank, lapis, level
    }

    fun `recipe book grouping and lectern vectors 722 723 835 836 850 to 859`() {
        // Vectors 722, 723: recipe book grouping
        val book = ClientRecipeBook()
        val display = ShapelessRecipeDisplay(emptyList(), EmptySlotDisplay, EmptySlotDisplay)
        fun entry(id: Int, group: Int?) = Pair(RecipeBookEntry(id, display, group, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, null), 0)
        book.add(listOf(entry(1, null), entry(2, null)), replace = true)
        assertEquals(book.all.size, 2)
        book.add(listOf(entry(1, 3), entry(2, 3)), replace = true)
        assertEquals(book.all.size, 1)
        assertEquals(book.all.single().entries.size, 2)
        // Vectors 835, 836: filter tooltip keys
        assertEquals(RecipeBookWidget.filterTooltip(RecipeBookTypes.FURNACE, true), "gui.recipebook.toggleRecipes.smeltable")
        assertEquals(RecipeBookWidget.filterTooltip(RecipeBookTypes.CRAFTING, false), "gui.recipebook.toggleRecipes.all")

        // Vectors 850-859: Lectern state
        val s = createSession()
        val lectern = LecternMenu(s, ContainerTestUtil.menuType("lectern"), null, 5)
        val state = LecternState(lectern)
        // Vector 850: empty slot -> indicator (1, 1), both buttons hidden
        assertEquals(state.indicatorArgs(), Pair(1, 1))
        assertFalse(state.backVisible)
        assertFalse(state.forwardVisible)
        // Vector 851: PageUp/PageDown send button 1 & 2 even with no book
        state.pressBack()
        assertNotNull(s.test().take() as ContainerButtonC2SP)
        state.pressForward()
        assertNotNull(s.test().take() as ContainerButtonC2SP)
        // Vector 852: 3-page written book, data 0 becomes 5 -> shown page 2, indicator (3,3), back visible, forward hidden
        val book3 = s.item("written_book", 1, ItemComponents(added = mapOf(LecternState.WRITTEN_BOOK_CONTENT to mapOf("pages" to listOf("p1", "p2", "p3")))))
        lectern.setItem(0, book3)
        lectern.setData(0, 5)
        state.poll()
        assertEquals(state.shownPage, 2)
        assertEquals(state.indicatorArgs(), Pair(3, 3))
        assertTrue(state.backVisible)
        assertFalse(state.forwardVisible)
        // Vector 856: data 0 = 5, change-page 3 -> target 2 != 5 -> sends button 102
        assertTrue(state.handleChangePage(3))
        val p102 = s.test().take() as ContainerButtonC2SP
        assertNotNull(p102)
        // Vectors 854, 855, 857: data 0 = 0, change-page 2 -> 101; data 0 = 1, change-page 2 -> nothing; data 0 = 0, change-page 9 -> 108
        lectern.setData(0, 0)
        state.poll()
        assertTrue(state.handleChangePage(2))
        s.test().take()
        assertTrue(state.handleChangePage(9))
        s.test().take()
        lectern.setData(0, 1)
        state.poll()
        assertFalse(state.handleChangePage(2))
        s.assertNoPacket()
        // Vector 858: run-command "/say hi" closes container then sends command "say hi"
        s.player.items.opened = lectern
        state.handleRunCommand("/say hi")
        assertTrue(s.test().take() is CloseContainerC2SP)
        val cmd = s.test().take() as CommandC2SP
        assertEquals(cmd.command, "say hi")
        // Vector 859: 5-page book at page 4 replaced by 2-page book -> shown page clamped to 1
        val book5 = s.item("written_book", 1, ItemComponents(added = mapOf(LecternState.WRITTEN_BOOK_CONTENT to mapOf("pages" to listOf("1", "2", "3", "4", "5")))))
        val book2 = s.item("written_book", 1, ItemComponents(added = mapOf(LecternState.WRITTEN_BOOK_CONTENT to mapOf("pages" to listOf("1", "2")))))
        lectern.setItem(0, book5)
        lectern.setData(0, 4)
        state.poll()
        assertEquals(state.shownPage, 4)
        lectern.setItem(0, book2)
        state.poll()
        assertEquals(state.shownPage, 1)
        assertEquals(state.indicatorArgs(), Pair(2, 2))
        assertFalse(state.forwardVisible)
    }

    private companion object {
        /** Renders a key as its path followed by its arguments. */
        val ARGUMENTS = object : Translator {
            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = key?.let { TextComponent(it.path + data.joinToString(",", "(", ")")) }
        }
    }
}
