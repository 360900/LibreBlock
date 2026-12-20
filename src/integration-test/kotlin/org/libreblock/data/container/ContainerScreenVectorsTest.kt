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
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.Trade
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.*
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Donkey
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.horse.SkeletonHorse
import org.libreblock.data.entities.entities.animal.water.Nautilus
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.gui.screen.container.*
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.versions.Versions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.Random

/** Integration tests encoding the screen and widget vectors of spec inventory/containers through the screens' own draw plans, Tab stops and decisions. */
@Test(groups = ["container"])
class ContainerScreenVectorsTest {
    private val measure: (ChatComponent) -> Int = { it.message.length }

    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY): ItemStack {
        val item = registries.item[minecraft(name)]!!
        return ItemStack(item, count = count, components = components)
    }

    private fun PlaySession.takeHex(): String {
        val packet = test().take() as? PlayC2SPacket ?: throw AssertionError("Expected a PlayC2SPacket, got null")
        val type = DefaultPackets.C2S[ProtocolStates.PLAY]!![packet::class]
        val id = Versions["26.4"]!!.c2s[ProtocolStates.PLAY, type]
        val buf = PlayOutByteBuffer(this)
        buf.writeVarInt(id)
        packet.write(buf)
        return buf.toArray().joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
    }

    private fun sprite(path: String, x: Int, y: Int, width: Int, height: Int) = Draw.Sprite(path, x, y, width, height)

    private fun trade(input1: ItemStack?, output: ItemStack?, input2: ItemStack? = null, enabled: Boolean = true, xp: Int = 1, specialPrice: Int = 0) = Trade(input1, output, input2, enabled, 0, 12, xp, specialPrice, 0.0f, 0)

    private class Mounts(val session: PlaySession) {
        val horse = session.registries.entityType[minecraft("horse")]!!
        val skeleton = session.registries.entityType[minecraft("skeleton_horse")]!!
        val donkey = session.registries.entityType[minecraft("donkey")]!!
        val llama = session.registries.entityType[minecraft("llama")]!!
        val nautilus = EntityType(minecraft("nautilus"), null, 0.875f, 0.95f, factory = Nautilus)

        init {
            val saddle = Tag<RegistryItem>(setOf(horse, skeleton, donkey, nautilus))
            val armor = Tag<RegistryItem>(setOf(horse))
            session.tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(HorseMenu.CAN_EQUIP_SADDLE to saddle, HorseMenu.CAN_WEAR_HORSE_ARMOR to armor))))
        }

        fun <T : AbstractHorse> tame(horse: T): T = horse.apply { data[AbstractHorse.FLAGS_DATA] = 0x02.toByte() }
    }

    fun `mount frames icons and inactive saddle slot vectors 638 640 641 642 643`() {
        val s = createSession()
        val m = Mounts(s)
        val saddleFrame = sprite("container/slot", 7, 17, 18, 18)
        val bodyFrame = sprite("container/slot", 7, 35, 18, 18)

        // Vector 638: tamed adult llama, columns 0, carried stone 3
        val llama = HorseMenu(s, 2, 0, m.tame(Llama(s, m.llama, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)))
        llama.floating = s.item("stone", 3)
        assertEquals(HorseScreen.slotFrames(llama, 0, 0), listOf(bodyFrame))
        assertEquals(ContainerScreen.slotPlan(llama.slots[0], 0, 0, true, -1, llama.floating), emptyList<Draw>())
        assertEquals(ContainerScreen.slotPlan(llama.slots[1], 0, 0, false, -1, llama.floating), listOf(sprite("container/slot/llama_armor", 8, 36, 16, 16)))

        // Vector 640: a full Tab cycle (the horse screen's stops are its slot groups) never lands on slot 0; slot 0 has no tooltip
        val order = TabOrder().apply { addSlots(llama) }
        val forward = List(4) { order.step() }
        assertEquals(forward, listOf(llama.slots[1], llama.slots[2], llama.slots[29], llama.slots[1]))
        val backward = List(4) { order.step(backward = true) }
        assertEquals(backward, listOf(llama.slots[29], llama.slots[2], llama.slots[1], llama.slots[29]))
        assertNull(ContainerScreen.slotUnder(llama.slots, 0, 0, 8.0, 18.0))
        assertSame(ContainerScreen.slotUnder(llama.slots, 0, 0, 8.0, 36.0), llama.slots[1])
        assertNull(ContainerScreen.tooltipSlot(llama.slots[0], null))
        assertNull(ContainerScreen.tooltipSlot(null, llama.slots[0]))

        // Vector 641: tamed adult horse, both frames, saddle and horse armour icons
        val horse = HorseMenu(s, 2, 0, m.tame(Horse(s, m.horse, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)))
        assertEquals(HorseScreen.slotFrames(horse, 0, 0), listOf(saddleFrame, bodyFrame))
        assertEquals(ContainerScreen.slotPlan(horse.slots[0], 0, 0, false, -1, null), listOf(sprite("container/slot/saddle", 8, 18, 16, 16)))
        assertEquals(ContainerScreen.slotPlan(horse.slots[1], 0, 0, false, -1, null), listOf(sprite("container/slot/horse_armor", 8, 36, 16, 16)))

        // Vector 642: tamed adult skeleton horse and tamed adult donkey: saddle active, body inactive
        val skeleton = HorseMenu(s, 2, 0, m.tame(SkeletonHorse(s, m.skeleton, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)))
        val tamedDonkey = m.tame(Donkey(s, m.donkey, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY))
        assertTrue(tamedDonkey.isTame)
        val donkey = HorseMenu(s, 2, 0, tamedDonkey)
        for (menu in listOf(skeleton, donkey)) {
            assertEquals(HorseScreen.slotFrames(menu, 0, 0), listOf(saddleFrame))
            assertEquals(ContainerScreen.slotPlan(menu.slots[0], 0, 0, false, -1, null), listOf(sprite("container/slot/saddle", 8, 18, 16, 16)))
            assertEquals(ContainerScreen.slotPlan(menu.slots[1], 0, 0, true, -1, null), emptyList<Draw>())
        }

        // Vector 643: tamed adult nautilus, both frames, saddle and nautilus armour icons
        val nautilus = Nautilus(s, m.nautilus, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)
        val tamable = TamableAnimal::class.java.getDeclaredField("FLAGS_DATA").apply { isAccessible = true }.get(null) as EntityDataField
        nautilus.data[tamable] = 0x04.toByte()
        assertTrue(nautilus.isTamed)
        val naut = NautilusMenu(s, 2, 0, nautilus)
        assertEquals(HorseScreen.slotFrames(naut, 0, 0), listOf(saddleFrame, bodyFrame))
        assertEquals(ContainerScreen.slotPlan(naut.slots[0], 0, 0, false, -1, null), listOf(sprite("container/slot/saddle", 8, 18, 16, 16)))
        assertEquals(ContainerScreen.slotPlan(naut.slots[1], 0, 0, false, -1, null), listOf(sprite("container/slot/nautilus_armor_inventory", 8, 36, 16, 16)))
    }

    fun `slot draw plans vectors 644 645 808 809`() {
        val s = createSession()
        val inv = s.player.items.inventory
        // Vector 644: image at (100, 50), slot 5 empty and hovered
        val head = inv.slots[5]
        val highlight = ContainerScreen.slotHighlight(head, hovered = true, focused = false)
        assertTrue(highlight)
        assertEquals(ContainerScreen.slotPlan(head, 100, 50, highlight, -1, null), listOf(
            sprite("container/slot_highlight_back", 104, 54, 24, 24),
            sprite("container/slot/helmet", 108, 58, 16, 16),
            sprite("container/slot_highlight_front", 104, 54, 24, 24),
        ))
        // Vector 645: chest, legs, feet and offhand icons at the slot positions
        for ((index, icon) in listOf(6 to "chestplate", 7 to "leggings", 8 to "boots", 45 to "shield")) {
            val slot = inv.slots[index]
            assertEquals(ContainerScreen.slotPlan(slot, 0, 0, false, -1, null), listOf(sprite("container/slot/$icon", slot.x, slot.y, 16, 16)))
        }

        // Vector 808: crafter result, hovered: no highlight; keyboard-focused: both highlights
        val crafter = CrafterMenu(s, ContainerTestUtil.menuType("crafter_3x3"), null, 1)
        val result = crafter.slots[45]
        assertFalse(ContainerScreen.slotHighlight(result, hovered = true, focused = false))
        assertEquals(ContainerScreen.slotPlan(result, 0, 0, ContainerScreen.slotHighlight(result, true, false), -1, null), emptyList<Draw>())
        assertTrue(ContainerScreen.slotHighlight(result, hovered = false, focused = true))
        assertEquals(ContainerScreen.slotPlan(result, 0, 0, true, -1, null), listOf(
            sprite("container/slot_highlight_back", 130, 31, 24, 24),
            sprite("container/slot_highlight_front", 130, 31, 24, 24),
        ))

        // Vector 809: chest, carried stone 4, left drag over two empty slots
        val chest = ContainerTestUtil.createChest(s)
        val carried = s.item("stone", 4)
        chest.floating = carried
        val input = ContainerInput(chest)
        input.press(0, chest.slots[0], false, ContainerInput.Modifiers(), 0L)
        input.drag(chest.slots[0])
        input.drag(chest.slots[1])
        for (slot in chest.slots.take(2)) {
            val x = slot.x
            val y = slot.y
            assertEquals(input.preview(slot), 2)
            val hovered = ContainerScreen.slotPlan(slot, 0, 0, ContainerScreen.slotHighlight(slot, true, false), input.preview(slot), chest.floating)
            assertEquals(hovered, listOf(
                sprite("container/slot_highlight_back", x - 4, y - 4, 24, 24),
                Draw.Fill(x, y, x + 16, y + 16, 0x80FFFFFF.toInt()),
                Draw.Item(carried, x, y, count = 2, countColor = HudCanvas.WHITE, seed = x + y * 176),
                sprite("container/slot_highlight_front", x - 4, y - 4, 24, 24),
            ))
            assertEquals(ContainerScreen.slotPlan(slot, 0, 0, false, input.preview(slot), chest.floating), listOf(
                Draw.Fill(x, y, x + 16, y + 16, 0x80FFFFFF.toInt()),
                Draw.Item(carried, x, y, count = 2, countColor = HudCanvas.WHITE, seed = x + y * 176),
            ))
        }
    }

    fun `slot items use the slot seed, result slots draw without a holder and an icon wins over the drag preview`() {
        val s = createSession()
        val inv = s.player.items.inventory
        val stone = s.item("stone")
        inv.slots[0].stack = stone
        inv.slots[9].stack = stone
        assertEquals(ContainerScreen.slotPlan(inv.slots[0], 0, 0, false, -1, null), listOf(Draw.Item(stone, 154, 28, holderless = true, seed = 154 + 28 * 176)))
        assertEquals(ContainerScreen.slotPlan(inv.slots[9], 0, 0, false, -1, null), listOf(Draw.Item(stone, 8, 84, seed = 8 + 84 * 176)))
        val crafting = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        crafting.slots[0].stack = stone
        assertEquals(ContainerScreen.slotPlan(crafting.slots[0], 0, 0, false, -1, null), listOf(Draw.Item(stone, 124, 35, holderless = true, seed = 124 + 35 * 176)))
        val beacon = BeaconMenu(s, ContainerTestUtil.menuType("beacon"), null, 1)
        beacon.slots[0].stack = stone
        assertEquals(ContainerScreen.slotPlan(beacon.slots[0], 0, 0, false, -1, null, 230), listOf(Draw.Item(stone, 136, 110, seed = 136 + 110 * 230)))

        val helmet = s.item("iron_helmet")
        assertEquals(ContainerScreen.slotPlan(inv.slots[5], 0, 0, true, 1, helmet), listOf(
            sprite("container/slot_highlight_back", 4, 4, 24, 24),
            sprite("container/slot/helmet", 8, 8, 16, 16),
            sprite("container/slot_highlight_front", 4, 4, 24, 24),
        ))
    }

    fun `labels and headings vectors 710 711`() {
        // Vector 710: chest title and inventory label, 0xFF404040 without shadow
        val title = TextComponent("Chest")
        val inventory = TextComponent("Inventory")
        assertEquals(ChestScreen.LABELS.plan(title, inventory, 0, 0, 176, 168, measure), listOf(
            Draw.Text(title, 8, 6, 0xFF404040.toInt(), false),
            Draw.Text(inventory, 8, 168 - 94, 0xFF404040.toInt(), false),
        ))
        // Vector 711: the primary heading centred at x 62, y 10, 0xFFE0E0E0 with shadow
        val primary = TextComponent("P".repeat(40))
        val secondary = TextComponent("S".repeat(30))
        assertEquals(BeaconScreen.headings(primary, secondary, 0, 0, measure), listOf(
            Draw.Text(primary, 42, 10, 0xFFE0E0E0.toInt(), true),
            Draw.Text(secondary, 154, 10, 0xFFE0E0E0.toInt(), true),
        ))
    }

    fun `furnace and brewing widgets vectors 712 713 715 716 787`() {
        val s = createSession()
        // Vector 712
        val furnace = ContainerTestUtil.createFurnace(s)
        for ((i, v) in listOf(80, 160, 100, 200).withIndex()) furnace.setData(i, v)
        assertEquals(FurnaceScreen.progressPlan(furnace, 0, 0), listOf(
            Draw.Region("container/furnace/lit_progress", 14, 14, 0, 6, 56, 42, 14, 8),
            Draw.Region("container/furnace/burn_progress", 24, 16, 0, 0, 79, 34, 12, 16),
        ))
        // Vector 713: duration 0 means 200
        val furnace2 = ContainerTestUtil.createFurnace(s, 2)
        furnace2.setData(0, 100)
        assertEquals(FurnaceScreen.progressPlan(furnace2, 0, 0), listOf(Draw.Region("container/furnace/lit_progress", 14, 14, 0, 6, 56, 42, 14, 8)))
        // Vector 715
        val blast = FurnaceMenu(s, ContainerTestUtil.menuType("blast_furnace"), null, 3, FurnaceMenu.Kind.BLAST_FURNACE)
        for ((i, v) in listOf(1, 100, 200, 200).withIndex()) blast.setData(i, v)
        assertEquals(FurnaceScreen.progressPlan(blast, 0, 0), listOf(
            Draw.Region("container/blast_furnace/lit_progress", 14, 14, 0, 12, 56, 48, 14, 2),
            Draw.Region("container/blast_furnace/burn_progress", 24, 16, 0, 0, 79, 34, 24, 16),
        ))

        // Vector 716
        val brewing = BrewingStandMenu(s, ContainerTestUtil.menuType("brewing_stand"), null, 1)
        for ((i, v) in listOf(200, 3, 400, 5).withIndex()) brewing.setData(i, v)
        assertEquals(BrewingStandScreen.progressPlan(brewing, 0, 0), listOf(
            Draw.Region("container/brewing_stand/fuel_length", 18, 4, 0, 0, 60, 44, 11, 4),
            Draw.Region("container/brewing_stand/brew_progress", 9, 28, 0, 0, 97, 16, 9, 14),
            Draw.Region("container/brewing_stand/bubbles", 12, 29, 0, 9, 63, 23, 12, 20),
        ))
        // Vector 787: no progress sprite, bubble length 11 at y 32
        for ((i, v) in listOf(400, 0, 400, 20).withIndex()) brewing.setData(i, v)
        assertEquals(BrewingStandScreen.progressPlan(brewing, 0, 0), listOf(Draw.Region("container/brewing_stand/bubbles", 12, 29, 0, 18, 63, 32, 12, 11)))
    }

    fun `beacon buttons tooltips payment and Tab order vectors 717 788 789 790 791 792 793 829`() {
        val s = createSession()
        val speed = minecraft("speed")
        // Vector 717: level 1, no effect selected, no payment
        val beacon = BeaconMenu(s, ContainerTestUtil.menuType("beacon"), null, 1)
        beacon.setData(0, 1)
        val state = BeaconState(beacon)
        val buttons = state.buttons().associateBy { it.id }
        assertEquals(state.buttons().map { it.id }, listOf("speed", "haste", "resistance", "jump_boost", "strength", "regeneration", "upgrade", "confirm", "cancel"))
        assertTrue(buttons["speed"]!!.active)
        assertTrue(buttons["haste"]!!.active)
        for (id in listOf("resistance", "jump_boost", "strength", "regeneration", "upgrade")) assertFalse(buttons[id]!!.active, id)
        assertFalse(buttons["upgrade"]!!.visible)
        assertEquals(buttons["upgrade"]!!.plan(0, 0, false), emptyList<Draw>())
        assertFalse(buttons["confirm"]!!.active)

        // Vectors 791, 792: Tab eight times, then Shift+Tab from inventory slot 1
        val order = TabOrder().also { BeaconScreen.tabStops(it, state) }
        assertEquals(List(8) { order.step() }, listOf("speed", "haste", beacon.slots[0], "cancel", beacon.slots[1], beacon.slots[28], "speed", "haste"))
        order.focus(beacon.slots[1])
        assertEquals(order.step(backward = true), "cancel")

        // Vector 788: selection primary speed at level 1
        state.selectPrimary(speed)
        val selected = state.buttons().associateBy { it.id }
        assertEquals(selected["speed"]!!.plan(0, 0, false), listOf(sprite("container/beacon/button_selected", 53, 22, 22, 22), Draw.Effect(speed, 55, 24, 18, 18)))
        assertEquals(selected["strength"]!!.plan(0, 0, true).first(), sprite("container/beacon/button_disabled", 65, 72, 22, 22))

        // Vector 790: the mouse over confirm shows gui.done
        val confirm = state.buttonAt(170, 110)!!
        assertEquals(confirm.id, BeaconState.CONFIRM)
        assertEquals(state.tooltip(confirm)!!.message, s.language.tr("gui.done").message)

        // Vector 789: an unconfirmed choice is discarded when a data slot changes
        val beacon3 = BeaconMenu(s, ContainerTestUtil.menuType("beacon"), null, 2)
        beacon3.setData(0, 3)
        val state3 = BeaconState(beacon3)
        state3.selectPrimary(minecraft("haste"))
        state3.selectSecondary(minecraft("regeneration"))
        state3.pollData()
        assertEquals(state3.primary, minecraft("haste"))
        beacon3.setData(0, 4)
        state3.pollData()
        assertNull(state3.primary)
        assertNull(state3.secondary)

        // Vector 793: level 4, primary speed, iron ingot in slot 0
        val beacon4 = BeaconMenu(s, ContainerTestUtil.menuType("beacon"), null, 3)
        beacon4.setData(0, 4)
        beacon4.setItem(0, s.item("iron_ingot"))
        val state4 = BeaconState(beacon4)
        state4.selectPrimary(speed)
        val order4 = TabOrder().also { BeaconScreen.tabStops(it, state4) }
        assertEquals(List(12) { order4.step() }, listOf("speed", "haste", "resistance", "jump_boost", "strength", "regeneration", "upgrade", beacon4.slots[0], "confirm", "cancel", beacon4.slots[1], beacon4.slots[28]))

        // Vector 829: payment item icons, default stacks of one without decorations
        val payment = BeaconScreen.paymentPlan(s, 0, 0)
        assertEquals(payment.map { Triple(it.stack.item.identifier, it.x, it.y) }, listOf(
            Triple(minecraft("netherite_ingot"), 20, 109),
            Triple(minecraft("emerald"), 41, 109),
            Triple(minecraft("diamond"), 63, 109),
            Triple(minecraft("gold_ingot"), 86, 109),
            Triple(minecraft("iron_ingot"), 108, 109),
        ))
        for (item in payment) {
            assertFalse(item.decorations)
            assertNull(item.count)
            assertEquals(item.stack.count, 1)
        }
    }

    private fun enchantment(s: PlaySession, vararg costs: Int): EnchantmentMenu {
        val menu = EnchantmentMenu(s, ContainerTestUtil.menuType("enchantment"), null, 1)
        for ((i, cost) in costs.withIndex()) menu.setData(i, cost)
        menu.setItem(1, s.item("lapis_lazuli", 3))
        s.player.experienceCondition = s.player.experienceCondition.copy(level = 5)
        return menu
    }

    fun `enchantment options vectors 719 720 799 803 804 805`() {
        val s = createSession()
        // Vector 719: costs [5, 0, 0], seed 0, no clues, level 5, 3 lapis
        val menu = enchantment(s, 5, 0, 0)
        assertTrue(menu.active(0))
        assertFalse(menu.active(1))
        assertFalse(menu.active(2))
        val random = Random(menu.seed.toLong())
        val option0 = EnchantmentScreen.optionPlan(menu, 0, 0, 0, false, random, measure)
        assertEquals(option0[0], sprite("container/enchanting_table/enchantment_slot", 60, 14, 108, 19))
        assertEquals(option0[1], sprite("container/enchanting_table/level_1", 61, 14, 16, 16))
        val texts = option0.filterIsInstance<Draw.Text>()
        val cost = texts.last()
        assertEquals(cost.text.message, "5")
        assertEquals(Pair(cost.x, cost.y), Pair(60 + 108 - 2 - 1, 14 + 9))
        val words = texts.dropLast(1).joinToString(" ") { it.text.message }.split(' ')
        assertTrue(words.size in 3..4, "$words")
        assertTrue(words.all { it in ContainerFormulas.ENCHANT_WORDS })
        for (i in 1..2) assertEquals(EnchantmentScreen.optionPlan(menu, i, 0, 0, false, random, measure), listOf(sprite("container/enchanting_table/enchantment_slot_disabled", 60, 14 + 19 * i, 108, 19)))
        assertTrue(EnchantmentScreen.optionTooltip(menu, 0).isEmpty())

        // Vector 720: clue 0 a known enchantment at level clue 2
        menu.setData(4, 0)
        menu.setData(7, 2)
        val lang = s.language
        val id = s.registries.enchantment.getOrNull(0)!!.identifier
        val lines = EnchantmentScreen.optionTooltip(menu, 0)
        assertEquals(lines.size, 4)
        val fullName = lang.tr("enchantment.${id.namespace}.${id.path}").message + " " + lang.tr("enchantment.level.2").message
        assertEquals(lines[0].message, lang.tr("container.enchant.clue", fullName).message)
        assertEquals(lines[0].getTextAt(0).color, ChatColors.WHITE)
        assertEquals(lines[1].message, "")
        assertEquals(lines[2].message, lang.tr("container.enchant.lapis.one", 1).message)
        assertEquals(lines[2].getTextAt(0).color, ChatColors.GRAY)
        assertEquals(lines[3].message, lang.tr("container.enchant.level.one", 1).message)
        assertEquals(lines[3].getTextAt(0).color, ChatColors.GRAY)

        // Vector 803: option 0 cost 5, active, hovered
        val hovered = EnchantmentScreen.optionPlan(menu, 0, 0, 0, true, Random(0), measure)
        assertEquals(hovered[0], sprite("container/enchanting_table/enchantment_slot_highlighted", 60, 14, 108, 19))
        assertEquals(hovered[1], sprite("container/enchanting_table/level_1", 61, 14, 16, 16))
        val hoveredTexts = hovered.filterIsInstance<Draw.Text>()
        assertTrue(hoveredTexts.dropLast(1).all { it.color == 0xFFFFFF80.toInt() && !it.shadow })
        assertEquals(hoveredTexts.last(), hoveredTexts.last().copy(x = 165, y = 23, color = 0xFF80FF20.toInt(), shadow = true))

        // Vector 804: option 2 cost 30, inactive (level 5), hovered
        menu.setData(2, 30)
        val option2 = EnchantmentScreen.optionPlan(menu, 2, 0, 0, true, Random(0), measure)
        assertEquals(option2[0], sprite("container/enchanting_table/enchantment_slot_disabled", 60, 52, 108, 19))
        assertEquals(option2[1], sprite("container/enchanting_table/level_3_disabled", 61, 52, 16, 16))
        val option2Texts = option2.filterIsInstance<Draw.Text>()
        assertTrue(option2Texts.dropLast(1).isNotEmpty())
        assertTrue(option2Texts.dropLast(1).all { it.color == 0xFF342F25.toInt() })
        assertEquals(option2Texts.last().text.message, "30")
        assertEquals(option2Texts.last().color, 0xFF407F10.toInt())

        // Vector 805: option 1 cost −1 is inactive but draws level_2_disabled, a name and "-1"
        menu.setData(1, -1)
        assertFalse(menu.active(1))
        val option1 = EnchantmentScreen.optionPlan(menu, 1, 0, 0, false, Random(0), measure)
        assertEquals(option1[0], sprite("container/enchanting_table/enchantment_slot_disabled", 60, 33, 108, 19))
        assertEquals(option1[1], sprite("container/enchanting_table/level_2_disabled", 61, 33, 16, 16))
        val option1Texts = option1.filterIsInstance<Draw.Text>()
        assertTrue(option1Texts.size >= 2)
        assertEquals(option1Texts.last().text.message, "-1")

        // Enchantment name is a single line trimmed to 86 minus the cost width (not wrapped onto a second line)
        val generated = ContainerFormulas.enchantmentWords(Random(0))
        val wideMeasure: (ChatComponent) -> Int = { it.message.length * 10 }
        val trimmed = EnchantmentScreen.optionPlan(menu, 0, 0, 0, false, Random(0), wideMeasure)
        val nameTexts = trimmed.filterIsInstance<Draw.Text>().dropLast(1)
        assertEquals(nameTexts.size, 1)
        assertEquals(nameTexts.single().text.message, generated.take(7))
        assertEquals(nameTexts.single().x, 80)
        assertEquals(nameTexts.single().y, 16)

        // Vector 799: all costs 0, Tab three times: input group, inventory, hotbar
        val zero = EnchantmentMenu(s, ContainerTestUtil.menuType("enchantment"), null, 2)
        val order = TabOrder().also { EnchantmentScreen.tabStops(it, zero) }
        assertEquals(List(3) { order.step() }, listOf(zero.slots[0], zero.slots[2], zero.slots[29]))
    }

    fun `anvil cost line and rename focus vectors 806 807`() {
        val s = createSession()
        // Vector 806: cost 5, result takeable, line 60 wide
        val anvil = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 2)
        anvil.setData(0, 5)
        anvil.setItem(2, s.item("stone"))
        s.player.experienceCondition = s.player.experienceCondition.copy(level = 5)
        assertTrue(anvil.takeable)
        val plan = AnvilScreen.costPlan(anvil, 0, 0, 176) { 60 }
        assertEquals(plan[0], Draw.Fill(104, 67, 168, 79, 0x4F000000))
        val line = plan[1] as Draw.Text
        assertEquals(line.text.message, s.language.tr("container.repair.cost", 5).message)
        assertEquals(line, line.copy(x = 106, y = 69, color = 0xFF80FF20.toInt(), shadow = true))
        assertEquals(plan.size, 2)

        // Vector 807: slot 0 empty, last input the mouse, stone placed
        val empty = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 3)
        val field = AnvilField(empty)
        field.poll(keyboard = false)
        assertFalse(field.editable)
        assertFalse(field.focused)
        empty.setItem(0, s.item("stone"))
        field.poll(keyboard = false)
        assertTrue(field.editable)
        assertTrue(field.focused)
        // with keyboard input the field does not take focus
        val keyboard = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 4)
        val keyboardField = AnvilField(keyboard)
        keyboard.setItem(0, s.item("stone"))
        keyboardField.poll(keyboard = true)
        assertFalse(keyboardField.focused)
    }

    fun `anvil field shortcuts take Command on Mac and the layout key`() {
        val s = createSession()
        val anvil = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 2)
        val field = AnvilField(anvil)
        anvil.setItem(0, s.item("stone"))
        field.poll(keyboard = false)
        val none = Pair(field.box.model.selectionStart, field.box.model.selectionEnd)
        assertNotEquals(none, Pair(0, field.text.length))
        assertFalse(field.box.key(KeyCodes.KEY_A, false, ContainerInput.Modifiers(control = true), KeyCodes.KEY_A, isMac = true))
        assertEquals(Pair(field.box.model.selectionStart, field.box.model.selectionEnd), none)
        assertFalse(field.box.key(KeyCodes.KEY_A, false, ContainerInput.Modifiers(command = true), KeyCodes.KEY_Q, isMac = true))
        assertTrue(field.box.key(KeyCodes.KEY_Q, false, ContainerInput.Modifiers(command = true), KeyCodes.KEY_A, isMac = true))
        assertEquals(Pair(field.box.model.selectionStart, field.box.model.selectionEnd), Pair(0, field.text.length))
        assertFalse(field.box.key(KeyCodes.KEY_B, false, ContainerInput.Modifiers(), KeyCodes.KEY_B, isMac = false))
    }

    fun `anvil field select all then typing replaces the name vector 781`() {
        val s = createSession()
        val anvil = AnvilMenu(s, ContainerTestUtil.menuType("anvil"), null, 2)
        val field = AnvilField(anvil)
        anvil.setItem(0, s.item("stone"))
        field.poll(keyboard = false)
        assertEquals(field.text, s.item("stone").getDisplayName(s.language).message)
        assertEquals(s.takeHex(), "31 00")
        assertTrue(field.box.key(KeyCodes.KEY_A, false, ContainerInput.Modifiers(control = true), KeyCodes.KEY_A, isMac = false))
        assertEquals(Pair(field.box.model.selectionStart, field.box.model.selectionEnd), Pair(0, field.text.length))
        assertEquals(field.box.model.cursor, field.text.length)
        s.assertNoPacket()
        assertTrue(field.box.model.onChar('H'.code))
        assertEquals(s.takeHex(), "31 01 48")
        assertTrue(field.box.model.onChar('i'.code))
        assertEquals(s.takeHex(), "31 02 48 69")
        assertEquals(field.text, "Hi")
    }

    fun `merchant bar scroller tooltips narration and discounts vectors 800 810 811 812 814 816 817 818 819`() {
        val s = createSession()
        val merchant = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 1)
        // Vector 810: level 1, xp 5, future xp 3
        merchant.update(listOf(trade(s.item("emerald"), s.item("bread"), xp = 3)), 1, 5, true, false)
        merchant.setItem(0, s.item("emerald"))
        assertEquals(merchant.futureXp, 3)
        assertEquals(MerchantScreen.barPlan(merchant, 0, 0), listOf(
            sprite("container/villager/experience_bar_background", 136, 16, 102, 5),
            Draw.Region("container/villager/experience_bar_current", 102, 5, 0, 0, 136, 16, 51, 5),
            Draw.Region("container/villager/experience_bar_result", 102, 5, 51, 0, 187, 16, 30, 5),
        ))
        // Vector 811: level 2, xp 0 below the minimum 10
        merchant.update(merchant.offers, 2, 0, true, false)
        assertEquals(MerchantScreen.barPlan(merchant, 0, 0), listOf(sprite("container/villager/experience_bar_background", 136, 16, 102, 5)))
        // Vector 812: no offers
        merchant.update(emptyList(), 1, 0, true, false)
        assertEquals(MerchantScreen.barPlan(merchant, 0, 0), emptyList<Draw>())

        // Vector 814: 6 offers, M = 0
        merchant.update(List(6) { trade(s.item("emerald"), s.item("bread")) }, 1, 0, true, false)
        assertEquals(MerchantScreen.scrollerPlan(merchant, 0.0, 0, 0), sprite("container/villager/scroller_disabled", 94, 18, 6, 27))
        assertNull(ContainerFormulas.MERCHANT.wheel(0.0, -1.0, merchant.offers.size * 20))

        // Vector 816: selected 0, mouse over trade button 3 at x + 70
        val offers = List(4) { trade(s.item("emerald", it + 1), s.item("bread", it + 1), input2 = s.item("stick", it + 1)) }
        merchant.update(offers, 1, 0, true, false)
        val y3 = MerchantScreen.buttonY(3, 0.0) + 5
        assertSame(MerchantScreen.tradeTooltip(merchant, 0.0, 5 + 70, y3), offers[3].output)
        assertEquals(MerchantScreen.tradeTooltip(merchant, 0.0, 5 + 19, y3)?.count, MerchantMenu.discountedCount(offers[3]))
        assertSame(MerchantScreen.tradeTooltip(merchant, 0.0, 5 + 31, y3), offers[3].input2)
        for (x in listOf(20, 25, 30, 50, 60, 65)) assertNull(MerchantScreen.tradeTooltip(merchant, 0.0, 5 + x, y3), "x + $x")

        // Vector 817: keyboard-focused out-of-stock trade 2, emerald 1 for bread 6
        val emerald = s.item("emerald", 1)
        val bread = s.item("bread", 6)
        val outOfStock = trade(emerald, bread, enabled = false)
        val lang = s.language
        fun describe(stack: ItemStack) = s.language.tr("narration.count_and_item", stack.count, ContainerTooltips.buildLines(s, stack).joinToString(" ") { it.message })
        val expected = lang.tr("narration.trade_offer.out_of_stock", lang.tr("narration.trade_offer.one_cost", describe(emerald), describe(bread)))
        assertEquals(MerchantScreen.focusedTradeNarration(s, outOfStock).message, expected.message)
        // The costs are what is given, the result is what is got, in the bundled English text
        val english = IntegratedAssets::class.java.getResourceAsStream("/assets_defaults/minecraft/lang/en_us.json")!!.readJsonObject()
        s.language = LanguageFile("en_us", Namespaces.MINECRAFT, LanguageUtil.loadJsonLanguage(english))
        try {
            assertEquals(MerchantScreen.focusedTradeNarration(s, trade(emerald, bread)).message, "Give ${describe(emerald).message} to get ${describe(bread).message}")
            val stick = s.item("stick", 2)
            assertEquals(MerchantScreen.focusedTradeNarration(s, trade(emerald, bread, input2 = stick)).message,
                "Give ${describe(emerald).message} and ${describe(stick).message} to get ${describe(bread).message}")
        } finally {
            s.language = lang
        }
        assertEquals(MerchantScreen.buttonY(2, 0.0), 58)

        // Vector 818: base 1, discounted 1: the normal decoration
        val plain = MerchantScreen.buttonPlan(trade(emerald, bread), 0, 0, false)
        assertEquals(plain[1], Draw.Item(emerald, 5, 1))
        assertTrue(plain.none { it is Draw.Count || (it is Draw.Sprite && it.path == "container/villager/discount_strikethrough") })
        // Vector 819: base 3, discounted 1
        val three = s.item("emerald", 3)
        val discounted = MerchantScreen.buttonPlan(trade(three, bread, specialPrice = -2), 0, 0, false)
        assertEquals(discounted.subList(1, 4), listOf(
            Draw.Item(three, 5, 1, count = 3),
            sprite("container/villager/discount_strikethrough", 12, 13, 9, 2),
            Draw.Count(1, 19, 1),
        ))

        // Vector 800: 3 offers, Tab twice
        merchant.update(offers.take(3), 1, 0, true, false)
        val order = TabOrder().also { MerchantScreen.tabStops(it, merchant) }
        assertEquals(order.step(), MerchantScreen.TradeFocus(0))
        assertSame(order.step(), merchant.slots[0])
    }

    fun `loom pattern icons and result preview`() {
        val s = createSession()
        s.registries.synced[LoomMenu.BANNER_PATTERN] = listOf(minecraft("creeper") to mapOf("asset_id" to "minecraft:creeper_face", "translation_key" to "x"), minecraft("flower") to null)
        assertEquals(LoomScreen.patternAsset(s, 0), "creeper_face")
        assertEquals(LoomScreen.patternAsset(s, 1), "flower")
        assertNull(LoomScreen.patternAsset(s, 2))

        assertEquals(LoomScreen.patternIcon("creeper", 60, 13), listOf(
            Draw.Fill(64, 15, 69, 25, -12103854),
            Draw.Texture(minecraft("textures/entity/banner/creeper.png"), 64, 15, 5, 10, 0.0f, 1.0f / 64.0f, 21.0f / 64.0f, 41.0f / 64.0f),
        ))

        fun face(sprite: String, tint: Int) = Draw.Texture(minecraft("textures/entity/banner/$sprite.png"), 141, 8, 20, 40, 1.0f / 64.0f, 1.0f / 64.0f, 21.0f / 64.0f, 41.0f / 64.0f, tint)
        assertEquals(LoomScreen.previewPlan(DyeColors.RED, listOf("minecraft:creeper" to DyeColors.WHITE), 0, 0), listOf(face("banner_base", -1), face("base", -5231066), face("creeper", -393218)))
        assertEquals(LoomScreen.previewPlan(DyeColors.WHITE, List(17) { "minecraft:stripe_top" to DyeColors.GRAY }, 0, 0).size, 18)
    }

    fun `loom and stonecutter rebuilds vectors 821 822`() {
        val s = createSession()
        val banner = s.item("stone")
        val dye = s.item("granite")
        // Vector 821: 20 patterns (content 70, M = 14) at 14; dye removed, then added again
        val loom = ListScroll(ContainerFormulas.LOOM, remember = true)
        assertTrue(loom.sync(listOf(banner, dye, null)) { 70 })
        loom.amount = 14.0
        assertFalse(loom.sync(listOf(banner.with(count = 2)!!, dye, null)) { 70 })
        assertTrue(loom.sync(listOf(banner, null, null)) { 0 })
        assertEquals(loom.amount, 0.0)
        assertTrue(loom.sync(listOf(banner, dye, null)) { 70 })
        assertEquals(loom.amount, 14.0)
        // Vector 822: 16 recipes (M = 18) at 18; input stone to granite
        val stonecutter = ListScroll(ContainerFormulas.STONECUTTER, remember = false)
        stonecutter.sync(listOf(s.item("stone"))) { 72 }
        stonecutter.amount = 18.0
        assertTrue(stonecutter.sync(listOf(s.item("granite"))) { 72 })
        assertEquals(stonecutter.amount, 0.0)
    }

    fun `cartography preview and smithing error tooltip vectors 824 825 826 837`() {
        val s = createSession()
        val paper = s.item("paper")
        // Vectors 824, 825: empty map slot, or map data not loaded
        assertEquals(CartographyScreen.previewPlan(paper, null, 0, 0), listOf(sprite("container/cartography_table/scaled_map", 67, 13, 66, 66)))
        // Vector 826: loaded unlocked map at scale 4
        assertEquals(CartographyScreen.previewPlan(paper, CartographyScreen.MapState(locked = false, scale = 4, extendable = true), 0, 0), listOf(
            sprite("container/cartography_table/map", 67, 13, 66, 66),
            Draw.MapImage(71, 17, 0.45f),
            sprite("container/cartography_table/error", 35, 31, 28, 21),
        ))
        // Vector 837: the box one pixel larger than the icon
        assertTrue(SmithingScreen.errorTooltip(true, 64, 45))
        assertTrue(SmithingScreen.errorTooltip(true, 93, 67))
        for ((x, y) in listOf(63 to 45, 64 to 44, 94 to 45, 64 to 68)) assertFalse(SmithingScreen.errorTooltip(true, x, y), "($x, $y)")
        assertFalse(SmithingScreen.errorTooltip(false, 64, 45))
    }

    private fun writable(s: PlaySession, vararg pages: String) = s.item("writable_book", 1, ItemComponents(added = mapOf(LecternState.WRITABLE_BOOK_CONTENT to mapOf("pages" to pages.toList()))))

    fun `lectern controls layout buttons and text vectors 848 849 850 851 853 854 855 856 857 860 861`() {
        val s = createSession()
        val lectern = LecternMenu(s, ContainerTestUtil.menuType("lectern"), null, 5)
        s.player.items.opened = lectern
        val state = LecternState(lectern)
        val lang = s.language

        // Vector 850: slot 0 empty
        val empty = state.plan(427, null, measure)
        val indicator = lang.tr("book.pageIndicator", 1, 1)
        assertEquals(empty.size, 2)
        assertEquals(empty[0], Draw.Background("book", 117, 2, 0, 0, 192, 192))
        val emptyIndicator = empty[1] as Draw.Text
        assertEquals(emptyIndicator.text.message, indicator.message)
        assertEquals(emptyIndicator, emptyIndicator.copy(x = 265 - measure(indicator), y = 18, color = 0xFF000000.toInt(), shadow = false))

        // Vector 851: no book, Page Up and Page Down
        state.pressBack()
        assertEquals(s.takeHex(), "11 05 01")
        assertEquals(state.shownPage, 0)
        state.pressForward()
        assertEquals(s.takeHex(), "11 05 02")

        // Vector 849, 861: width 427, page 1 of 3 wraps to 20 lines
        val lines = (0 until 20).joinToString("\n") { "l$it" }
        lectern.setItem(0, writable(s, "p0", lines, "p2"))
        lectern.setData(0, 1)
        state.poll()
        assertEquals(state.shownPage, 1)
        val plan = state.plan(427, null, measure)
        assertEquals(plan[0], Draw.Background("book", 117, 2, 0, 0, 192, 192, 256, 256))
        assertEquals(plan[1], sprite("widget/page_backward", 160, 159, 23, 13))
        assertEquals(plan[2], sprite("widget/page_forward", 233, 159, 23, 13))
        val texts = plan.filterIsInstance<Draw.Text>()
        val pageIndicator = texts.first()
        assertEquals(pageIndicator.x + measure(pageIndicator.text), 265)
        assertEquals(pageIndicator.y, 18)
        val text = texts.drop(1)
        assertEquals(text.size, 14)
        for ((i, line) in text.withIndex()) {
            assertEquals(line, Draw.Text(line.text, 153, 32 + 9 * i, 0xFF000000.toInt(), false))
            assertEquals(line.text.message, "l$i")
        }
        assertEquals(text.last().y, 149)
        assertEquals(state.plan(427, "back", measure)[1], sprite("widget/page_backward_highlighted", 160, 159, 23, 13))
        assertEquals(state.pageButtonAt(427, 160, 159), "back")
        assertEquals(state.pageButtonAt(427, 233, 171), "forward")
        assertNull(state.pageButtonAt(427, 233, 172))

        // Vector 853: forward sends button 2, the shown page waits for data slot 0
        state.pressForward()
        assertEquals(s.takeHex(), "11 05 02")
        state.poll()
        assertEquals(state.shownPage, 1)
        lectern.setData(0, 2)
        state.poll()
        assertEquals(state.shownPage, 2)
        assertFalse(state.forwardVisible)
        assertTrue(state.backVisible)

        // Vector 856: data slot 0 = 5 (shown page 2), change-page 3 sends 102
        lectern.setData(0, 5)
        state.poll()
        assertEquals(state.shownPage, 2)
        assertTrue(state.handleChangePage(3))
        assertEquals(s.takeHex(), "11 05 66")
        // Vector 854: data slot 0 = 0, change-page 2 sends 101
        lectern.setData(0, 0)
        state.poll()
        assertTrue(state.handleChangePage(2))
        assertEquals(s.takeHex(), "11 05 65")
        // Vector 857: change-page 9 sends 108, not clamped
        assertTrue(state.handleChangePage(9))
        assertEquals(s.takeHex(), "11 05 6C")
        // Vector 855: data slot 0 = 1, change-page 2 sends nothing
        lectern.setData(0, 1)
        state.poll()
        assertFalse(state.handleChangePage(2))
        s.assertNoPacket()

        // Vector 860: writable page "a\nb" keeps the line break, black, no shadow
        lectern.setItem(0, writable(s, "a\nb"))
        lectern.setData(0, 0)
        state.poll()
        val ab = state.plan(427, null, measure).filterIsInstance<Draw.Text>().drop(1)
        assertEquals(ab.map { it.text.message }, listOf("a", "b"))
        assertEquals(ab.map { Triple(it.x, it.y, it.color) }, listOf(Triple(153, 32, 0xFF000000.toInt()), Triple(153, 41, 0xFF000000.toInt())))
        assertTrue(ab.none { it.shadow })

        // Vector 848: Take Book sends button 3 and keeps the screen; Done closes with window 5
        assertFalse(state.pressControl("take_book"))
        assertEquals(s.takeHex(), "11 05 03")
        assertTrue(state.pressControl("done"))
        assertEquals((s.test().take() as CloseContainerC2SP).containerId, 5)
        state.close()
        s.assertNoPacket()
    }

    fun `cursor shapes vectors 862 863 864 865 866 867`() {
        val s = createSession()
        // Vectors 862, 863: crafter grid slot (disabled or not) requests the hand, the result nothing
        val crafter = CrafterMenu(s, ContainerTestUtil.menuType("crafter_3x3"), null, 1)
        crafter.setData(4, 1)
        val slot4 = ContainerScreen.slotUnder(crafter.slots, 0, 0, crafter.slots[4].x.toDouble(), crafter.slots[4].y.toDouble())
        assertSame(slot4, crafter.slots[4])
        assertEquals(CrafterScreen.cursor(slot4), CursorShapes.HAND)
        assertEquals(CrafterScreen.cursor(crafter.slots[0]), CursorShapes.HAND)
        assertNull(CrafterScreen.cursor(crafter.slots[45]))
        assertNull(CrafterScreen.cursor(crafter.slots[9]))
        assertNull(CrafterScreen.cursor(null))

        // Vectors 864 to 867: creative scrollbar cursor
        val creative = ContainerTestUtil.createCreative(s)
        creative.selectTab(CreativeTabs.BUILDING_BLOCKS, List(120) { s.item("stone") })
        assertEquals(CreativeScreen.scrollbarCursor(creative, false, 180, 50), CursorShapes.HAND)
        assertEquals(CreativeScreen.scrollbarCursor(creative, true, 180, 50), CursorShapes.VERTICAL_RESIZE)
        assertNull(CreativeScreen.scrollbarCursor(creative, true, 170, 50))
        creative.selectTab(CreativeTabs.BUILDING_BLOCKS, List(40) { s.item("stone") })
        assertEquals(CreativeScreen.scrollbarCursor(creative, false, 180, 50), CursorShapes.NOT_ALLOWED)
        creative.selectTab(CreativeTabs.INVENTORY)
        assertNull(CreativeScreen.scrollbarCursor(creative, false, 180, 50))
    }

    fun `creative scrolling scrollbar and model vectors 753 775 776 777 778 834`() {
        val s = createSession()
        val bundle = s.registries.item[minecraft("bundle")]!!
        s.tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(ContainerClicks.BUNDLES to Tag<RegistryItem>(setOf(bundle))))))
        val creative = ContainerTestUtil.createCreative(s)

        // Vector 753: an empty bundle does not take the scroll; the grid scrolls to 0.2
        val emptyBundle = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to emptyList<ItemStack>())))
        val fullBundle = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to listOf(s.item("stone")))))
        assertFalse(ContainerScreen.bundleTakesScroll(s, emptyBundle))
        assertTrue(ContainerScreen.bundleTakesScroll(s, fullBundle))
        creative.selectTab(CreativeTabs.BUILDING_BLOCKS, listOf(emptyBundle) + List(89) { s.item("stone") })
        assertEquals(creative.slots[0].stack?.item, emptyBundle.item)
        assertTrue(creative.scrollWheel(-1.0))
        assertEquals(creative.scroll, 0.2f)

        // Vector 775: focus in visible row 4, down arrow scrolls one row and is consumed
        creative.selectTab(CreativeTabs.BUILDING_BLOCKS, List(90) { s.item("stone") })
        assertTrue(CreativeScreen.arrowScroll(creative, creative.slots[36], KeyCodes.KEY_DOWN))
        assertEquals(creative.scroll, 0.2f)
        assertEquals(creative.startRow(), 1)
        // Vector 776: focus in visible row 2, the down arrow moves the focus instead
        creative.selectTab(CreativeTabs.BUILDING_BLOCKS, List(90) { s.item("stone") })
        assertFalse(CreativeScreen.arrowScroll(creative, creative.slots[18], KeyCodes.KEY_DOWN))
        assertEquals(creative.scroll, 0.0f)

        // Vector 777: 45 items, R = 0
        creative.selectTab(CreativeTabs.BUILDING_BLOCKS, List(45) { s.item("stone") })
        assertEquals(CreativeScreen.scrollbarPlan(creative, 0, 0), listOf(sprite("container/creative_inventory/scroller_disabled", 175, 18, 12, 15)))
        assertFalse(creative.scrollWheel(-1.0))
        assertEquals(creative.scroll, 0.0f)
        assertEquals(creative.startRow(), 0)
        assertTrue(CreativeScreen.scrollbarTrack(creative, 180.0, 30.0))

        // Vector 778: inventory tab, no scrollbar and no scrollbar press
        creative.selectTab(CreativeTabs.INVENTORY)
        assertEquals(CreativeScreen.scrollbarPlan(creative, 0, 0), emptyList<Draw>())
        assertFalse(CreativeScreen.scrollbarTrack(creative, 180.0, 30.0))

        // Vector 834: the model rectangle only on the inventory tab, and its follow angles
        assertEquals(CreativeScreen.modelRect(CreativeTabs.INVENTORY)!!.toList(), listOf(73, 6, 105, 49))
        for (tab in CreativeTabs.entries) if (tab != CreativeTabs.INVENTORY) assertNull(CreativeScreen.modelRect(tab), tab.name)
        val angles = ContainerFormulas.follow(73, 6, 105, 49, 20.0f, 0.0625f, 1.8f, 1.62f, 89, 14)
        assertEquals(angles[0], 180.0f, 1.0e-4f)
        assertEquals(angles[1], 0.0f, 1.0e-4f)
        assertEquals(angles[2], -0.1750f, 1.0e-3f)
    }

    fun `Tab orders and opening focus of the player inventory vectors 801 802`() {
        val s = createSession()
        val inv = s.player.items.inventory
        // The recipe book panel needs a renderer; with the book hidden its only stop is the toggle at rank 9
        val bookHidden: (TabOrder) -> Unit = { it.add("toggle", 9) { "toggle" } }
        val order = TabOrder().also { PlayerInventoryScreen.tabStops(it, inv, bookHidden) }
        assertEquals(List(5) { order.step() }, listOf(inv.slots[5], inv.slots[1], inv.slots[0], "toggle", inv.slots[9]))
        // Vector 802: opening with the keyboard as last input focuses armour slot 5
        val opened = TabOrder().also { PlayerInventoryScreen.tabStops(it, inv, bookHidden) }
        assertSame(ContainerScreen.openFocus(opened, true), inv.slots[5])
        assertSame(opened.focused, inv.slots[5])
        val mouse = TabOrder().also { PlayerInventoryScreen.tabStops(it, inv, bookHidden) }
        assertNull(ContainerScreen.openFocus(mouse, false))
        assertNull(mouse.focused)
    }

    private fun row(name: Int, duration: Int = 24, label: String = "N") = ContainerScreen.EffectRow(TextComponent(label.repeat(name)), TextComponent("D".repeat(duration)), false, minecraft("speed"))

    fun `active effects vectors 868 869 870 871 873 875`() {
        val top = 37
        // Vector 868: width 427, image left 125, one effect, name 60 and duration 24
        val r868 = row(60)
        val (plan, tooltip) = ContainerScreen.effectsPlan(listOf(r868), 125, top, 176, 427, 310, top + 10, measure)
        assertEquals(plan, listOf(
            sprite("container/inventory/effect_background", 303, top, 99, 32),
            Draw.Text(r868.name, 335, top + 7, 0xFFFFFFFF.toInt(), true),
            Draw.Text(r868.duration, 335, top + 16, 0xFF808080.toInt(), true),
            Draw.Effect(minecraft("speed"), 310, top + 7, 18, 18),
        ))
        assertNull(tooltip)

        // Vector 869: name 90 wide is clipped; the inclusive area shows the full name and the duration
        val r869 = row(90)
        val (clipped, clippedTooltip) = ContainerScreen.effectsPlan(listOf(r869), 125, top, 176, 427, 420, top + 33, measure)
        assertEquals(clipped[0], sprite("container/inventory/effect_background", 303, top, 117, 32))
        assertEquals((clipped[1] as Draw.Text).text.message, "N".repeat(75) + "...")
        assertEquals(clippedTooltip, listOf(r869.name, r869.duration))
        assertNull(ContainerScreen.effectsPlan(listOf(r869), 125, top, 176, 427, 421, top + 33, measure).second)

        // Vector 870: width 380, image left 102, A = 100: rows 32 wide, no text, tooltip on hover
        val (narrow, narrowTooltip) = ContainerScreen.effectsPlan(listOf(r868), 102, top, 176, 380, 300, top + 10, measure)
        assertEquals(narrow, listOf(sprite("container/inventory/effect_background", 280, top, 32, 32), Draw.Effect(minecraft("speed"), 287, top + 7, 18, 18)))
        assertEquals(narrowTooltip, listOf(r868.name, r868.duration))

        // Vector 871: width 300, image left 62, A = 60
        val (small, smallTooltip) = ContainerScreen.effectsPlan(listOf(r868), 62, top, 176, 300, 250, top + 5, measure)
        assertEquals(small, listOf(sprite("container/inventory/effect_background", 240, top, 32, 32), Draw.Effect(minecraft("speed"), 247, top + 7, 18, 18)))
        assertEquals(smallTooltip, listOf(r868.name, r868.duration))

        // Vector 873: 7 effects, step 22, the upper row wins on the shared line
        val rows = List(7) { row(10, label = "$it") }
        val (seven, sevenTooltip) = ContainerScreen.effectsPlan(rows, 62, top, 176, 300, 240, top + 22, measure)
        assertEquals(seven.filterIsInstance<Draw.Sprite>().map { it.y }, List(7) { top + 22 * it })
        assertEquals(sevenTooltip, listOf(rows[0].name, rows[0].duration))
        assertEquals(ContainerScreen.effectsPlan(rows, 62, top, 176, 300, 240, top + 23, measure).second, listOf(rows[1].name, rows[1].duration))

        // Vector 875: durations 200 and 100, natural order
        val sorted = ContainerScreen.sortedEffects(listOf(StatusEffectInstance(MovementEffect.Speed, 0, 200.ticks), StatusEffectInstance(MovementEffect.Slowness, 0, 100.ticks)))
        assertEquals(sorted.map { it.remaining }, listOf(100, 200))
    }
}
