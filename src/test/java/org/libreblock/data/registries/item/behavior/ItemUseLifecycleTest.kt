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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import java.util.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ItemUseLifecycleTest {
    companion object {
        /** Item defaults of food, potions and consumables resolve their sounds and effects through the bundled builtin registries. */
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }
    }

    private class TestItem(id: String, defaults: Map<String, Any?> = emptyMap()) : Item(minecraft(id)) {
        init {
            this.defaults = defaults
        }
    }

    private class FakeCallbacks(
        override var invulnerable: Boolean = false,
        override var infiniteMaterials: Boolean = false,
        override var creative: Boolean = infiniteMaterials,
        override var foodLevel: Int = 10,
        override var saturation: Float = 0.0f,
        slots: Array<ItemStack?> = arrayOfNulls(36),
        private val itemsById: Map<String, Item> = emptyMap(),
    ) : ItemUseCallbacks {
        override val state = ItemUseState()
        override val eyePosition = Vec3d(0.5, 65.62, 0.5)
        override val pitch = 0.0f
        override val yaw = 0.0f
        override val playerRandom = Random(12345L)
        override val inventory = SlotArrayInventoryOps(slots)

        val hands = mutableMapOf<Hands, ItemStack?>()
        val equipment = mutableMapOf<EquipmentSlots, ItemStack?>()
        val sounds = mutableListOf<Triple<ResourceLocation, Float, Float>>()
        val boundSounds = mutableListOf<Triple<ResourceLocation, Float, SoundCategories>>()
        val particles = mutableListOf<ConsumeParticle>()
        val effects = mutableListOf<LocalStatusEffect>()
        val cooldowns = mutableListOf<Pair<ResourceLocation, Int>>()
        var swings = 0
        var releasePackets = 0
        var cancelPackets = 0
        var slotSyncs = 0

        override fun getHandStack(hand: Hands) = hands[hand]
        override fun setHandStack(hand: Hands, stack: ItemStack?) {
            hands[hand] = stack
        }

        override fun getEquipment(slot: EquipmentSlots) = equipment[slot]
        override fun setEquipment(slot: EquipmentSlots, stack: ItemStack?) {
            equipment[slot] = stack
        }

        override fun swingMainHandDefault() {
            swings++
        }

        override fun playPlayerSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories) {
            sounds += Triple(sound, volume, pitch)
        }

        override fun playPlayerBoundSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories) {
            boundSounds += Triple(sound, volume, category)
        }

        override fun spawnConsumeParticle(particle: ConsumeParticle) {
            particles += particle
        }

        override fun updateFood(food: Int, saturation: Float) {
            this.foodLevel = food
            this.saturation = saturation
        }

        override fun addEffect(effect: LocalStatusEffect) {
            effects += effect
        }

        override fun addCooldown(group: ResourceLocation, ticks: Int) {
            cooldowns += group to ticks
        }

        override fun resolveTemplate(template: ItemData.Template): ItemStack? {
            val item = itemsById[template.item.toString()] ?: return null
            return ItemStack(item, template.count, components = template.components)
        }

        override fun syncCarriedSlot() {
            slotSyncs++
        }

        override fun sendReleaseUsePacket() {
            releasePackets++
        }

        override fun sendCancelUsePacket() {
            cancelPackets++
        }
    }

    @Test
    fun `test vectors standard food dried kelp and honey bottle consume timing`() {
        val apple = TestItem("apple", mapOf(
            "minecraft:consumable" to mapOf("consume_seconds" to 1.6f, "animation" to "eat", "sound" to "minecraft:entity.generic.eat", "has_consume_particles" to true),
            "minecraft:food" to mapOf("nutrition" to 4, "saturation" to 2.4f, "can_always_eat" to false),
        ))
        val kelp = TestItem("dried_kelp", mapOf(
            "minecraft:consumable" to mapOf("consume_seconds" to 0.8f, "animation" to "eat", "sound" to "minecraft:entity.generic.eat", "has_consume_particles" to true),
            "minecraft:food" to mapOf("nutrition" to 1, "saturation" to 0.6f, "can_always_eat" to false),
        ))
        val honey = TestItem("honey_bottle", mapOf(
            "minecraft:consumable" to mapOf("consume_seconds" to 2.0f, "animation" to "drink", "sound" to "minecraft:item.honey_bottle.drink", "has_consume_particles" to false),
            "minecraft:food" to mapOf("nutrition" to 6, "saturation" to 1.2f, "can_always_eat" to true),
        ))

        assertEquals(32, ItemUseLifecycle.baseUseDuration(ItemStack(apple)))
        assertEquals(listOf(24, 20, 16, 12, 8, 4, 0), (32 downTo 0).filter { ItemUseLifecycle.shouldEmitConsumeEffects(1.6f, it) })

        assertEquals(16, ItemUseLifecycle.baseUseDuration(ItemStack(kelp)))
        assertEquals(listOf(12, 8, 4, 0), (16 downTo 0).filter { ItemUseLifecycle.shouldEmitConsumeEffects(0.8f, it) })

        assertEquals(40, ItemUseLifecycle.baseUseDuration(ItemStack(honey)))
        assertEquals(listOf(28, 24, 20, 16, 12, 8, 4, 0), (40 downTo 0).filter { ItemUseLifecycle.shouldEmitConsumeEffects(2.0f, it) })

        // Run honey bottle tick at r=28: drink sound plays, 0 particles
        val cb = FakeCallbacks()
        val honeyStack = ItemStack(honey)
        cb.hands[Hands.MAIN] = honeyStack
        ItemUseLifecycle.defaultItemUse(cb, Hands.MAIN, honeyStack)
        repeat(13) { ItemUseLifecycle.tick(cb) } // r = 40..28 -> tick at 28 emits sound
        assertEquals(0, cb.particles.size)
        assertEquals(1, cb.sounds.size)
        assertEquals(minecraft("item.honey_bottle.drink"), cb.sounds[0].first)
        assertEquals(0.5f, cb.sounds[0].second)
    }

    @Test
    fun `statement 11 absent consumable sound skips sound and random draws`() {
        val silentFood = TestItem("custom_food", mapOf(
            "minecraft:consumable" to mapOf("consume_seconds" to 0.0f, "animation" to "eat", "sound" to null, "has_consume_particles" to false),
            "minecraft:food" to mapOf("nutrition" to 2, "saturation" to 1.0f, "can_always_eat" to true),
        ))
        val cb = FakeCallbacks(foodLevel = 10, saturation = 0.0f)
        val stack = ItemStack(silentFood, 1)
        cb.hands[Hands.MAIN] = stack
        val expectedBurpPitch = 0.9f + 0.1f * Random(12345L).nextFloat()

        val outcome = ItemUseLifecycle.defaultItemUse(cb, Hands.MAIN, stack)
        assertEquals(UseResultKind.CONSUME, outcome.kind)
        // Only burp played (no consume sound, no food replay sound, and no random draws before burp!)
        assertEquals(1, cb.sounds.size)
        assertEquals(minecraft("entity.player.burp"), cb.sounds[0].first)
        assertEquals(expectedBurpPitch, cb.sounds[0].third)
        assertEquals(12, cb.foodLevel)
        assertEquals(1.0f, cb.saturation)
    }

    @Test
    fun `statement 5 and 8 identity check on event 9 vs type check on tick`() {
        val apple = TestItem("apple", mapOf(
            "minecraft:consumable" to mapOf("consume_seconds" to 1.6f, "animation" to "eat", "sound" to "minecraft:entity.generic.eat", "has_consume_particles" to true),
            "minecraft:food" to mapOf("nutrition" to 4, "saturation" to 2.4f, "can_always_eat" to true),
        ))
        val cb = FakeCallbacks()
        val original = ItemStack(apple, 2)
        cb.hands[Hands.MAIN] = original
        ItemUseLifecycle.defaultItemUse(cb, Hands.MAIN, original)

        // Replace with a distinct ItemStack object of the same item type (different count): tick continues and refreshes ref
        val updated = ItemStack(apple, 3)
        cb.hands[Hands.MAIN] = updated
        ItemUseLifecycle.tick(cb)
        assertTrue(cb.state.active)
        assertSame(updated, cb.state.stack)

        // Replace with another distinct object before event 9 (without ticking): event 9 runs release instead of finish
        val replaced = ItemStack(apple, 3)
        cb.hands[Hands.MAIN] = replaced
        var releaseRan = false
        var finishRan = false
        ItemUseLifecycle.completeFromServer(
            cb,
            onFinish = { finishRan = true; it },
            onRelease = { _, _ -> releaseRan = true; false },
        )
        assertTrue(releaseRan)
        assertFalse(finishRan)
        assertFalse(cb.state.active)
    }

    @Test
    fun `statement 7 cancel on pause stops without running release`() {
        val bow = TestItem("bow")
        val cb = FakeCallbacks()
        val stack = ItemStack(bow)
        cb.hands[Hands.MAIN] = stack
        cb.state.start(Hands.MAIN, stack, 72000)

        ItemUseLifecycle.cancelOnPause(cb)
        assertFalse(cb.state.active)
        assertEquals(1, cb.cancelPackets)
        assertEquals(0, cb.releasePackets)
    }

    @Test
    fun `statement 9 blocking delay and head yaw cap`() {
        val shield = TestItem("shield", mapOf(
            "minecraft:blocks_attacks" to mapOf("block_delay_seconds" to 0.25f),
        ))
        val state = ItemUseState()
        state.start(Hands.MAIN, ItemStack(shield), 72000)
        repeat(4) {
            assertFalse(state.isBlocking())
            state.decrementRemaining()
        }
        assertFalse(state.isBlocking()) // elapsed = 4 < 5
        state.decrementRemaining()
        assertTrue(state.isBlocking()) // elapsed = 5 >= 5
        assertEquals(15.0f, state.clampHeadYaw(40.0f, 0.0f))
        assertEquals(-15.0f, state.clampHeadYaw(-40.0f, 0.0f))
    }

    @Test
    fun `statement 10_2 test vectors swappable equippable count 2 survival empty creative`() {
        val helmetA = TestItem("custom_hat", mapOf(
            "minecraft:max_stack_size" to 16,
            "minecraft:equippable" to mapOf("slot" to "head", "swappable" to true),
        ))
        val helmetB = TestItem("iron_helmet")
        val stone = TestItem("stone")

        // Row 1: Survival, stack of 2, head slot holds different item, full inventory -> local drop & swing
        val cb1 = FakeCallbacks(infiniteMaterials = false, slots = Array(36) { ItemStack(stone, 64) })
        cb1.equipment[EquipmentSlots.HEAD] = ItemStack(helmetB, 1)
        cb1.hands[Hands.MAIN] = ItemStack(helmetA, 2)
        val res1 = ItemUseLifecycle.defaultItemUse(cb1, Hands.MAIN, cb1.hands[Hands.MAIN]!!)
        assertEquals(UseResultKind.SUCCESS, res1.kind)
        assertEquals(helmetA, cb1.equipment[EquipmentSlots.HEAD]?.item)
        assertEquals(1, cb1.equipment[EquipmentSlots.HEAD]?.count)
        assertEquals(1, cb1.hands[Hands.MAIN]?.count)
        assertEquals(1, cb1.swings)

        // Row 2: Survival, stack of 2, head slot empty -> no drop, no swing
        val cb2 = FakeCallbacks(infiniteMaterials = false, slots = Array(36) { ItemStack(stone, 64) })
        cb2.hands[Hands.MAIN] = ItemStack(helmetA, 2)
        val res2 = ItemUseLifecycle.defaultItemUse(cb2, Hands.MAIN, cb2.hands[Hands.MAIN]!!)
        assertEquals(UseResultKind.SUCCESS, res2.kind)
        assertEquals(helmetA, cb2.equipment[EquipmentSlots.HEAD]?.item)
        assertEquals(1, cb2.hands[Hands.MAIN]?.count)
        assertEquals(0, cb2.swings)

        // Row 3: Creative (infinite materials), full inventory, head slot holds different item -> count stays 2, discarded, no swing
        val cb3 = FakeCallbacks(infiniteMaterials = true, slots = Array(36) { ItemStack(stone, 64) })
        cb3.equipment[EquipmentSlots.HEAD] = ItemStack(helmetB, 1)
        cb3.hands[Hands.MAIN] = ItemStack(helmetA, 2)
        val res3 = ItemUseLifecycle.defaultItemUse(cb3, Hands.MAIN, cb3.hands[Hands.MAIN]!!)
        assertEquals(UseResultKind.SUCCESS, res3.kind)
        assertEquals(helmetA, cb3.equipment[EquipmentSlots.HEAD]?.item)
        assertEquals(1, cb3.equipment[EquipmentSlots.HEAD]?.count)
        assertEquals(2, cb3.hands[Hands.MAIN]?.count)
        assertEquals(0, cb3.swings)
    }

    @Test
    fun `equipment swaps read the list entry for one item and infinite materials for more`() {
        val hat = TestItem("custom_hat", mapOf("minecraft:max_stack_size" to 16, "minecraft:equippable" to mapOf("slot" to "head", "swappable" to true)))
        val bound = ItemStack(TestItem("iron_helmet"), components = ItemComponents(added = mapOf(minecraft("enchantments") to mapOf("minecraft:binding_curse" to 1))))
        fun swap(creative: Boolean, count: Int, worn: ItemStack? = null): Pair<UseResultKind, Int?> {
            val callbacks = FakeCallbacks(infiniteMaterials = !creative, creative = creative)
            if (worn != null) callbacks.equipment[EquipmentSlots.HEAD] = worn
            callbacks.hands[Hands.MAIN] = ItemStack(hat, count)
            val result = ItemUseLifecycle.defaultItemUse(callbacks, Hands.MAIN, callbacks.hands[Hands.MAIN]!!)
            return result.kind to callbacks.hands[Hands.MAIN]?.count
        }
        assertEquals(UseResultKind.SUCCESS to 1, swap(creative = true, count = 1))
        assertEquals(UseResultKind.SUCCESS to null, swap(creative = false, count = 1))
        assertEquals(UseResultKind.SUCCESS to 1, swap(creative = true, count = 2))
        assertEquals(UseResultKind.SUCCESS to 2, swap(creative = false, count = 2))
        assertEquals(UseResultKind.SUCCESS, swap(creative = true, count = 1, worn = bound).first)
        assertEquals(UseResultKind.FAIL, swap(creative = false, count = 1, worn = bound).first)
    }

    @Test
    fun `a worn item that prevents armour change blocks the swap`() {
        val hat = TestItem("custom_hat", mapOf("minecraft:equippable" to mapOf("slot" to "head", "swappable" to true)))
        val worn = ItemStack(TestItem("iron_helmet"), components = ItemComponents(added = mapOf(minecraft("enchantments") to mapOf("minecraft:binding_curse" to 1))))
        val cb = FakeCallbacks()
        cb.equipment[EquipmentSlots.HEAD] = worn
        cb.hands[Hands.MAIN] = ItemStack(hat, 1)
        assertEquals(UseResultKind.FAIL, ItemUseLifecycle.defaultItemUse(cb, Hands.MAIN, cb.hands[Hands.MAIN]!!).kind)
        assertSame(worn, cb.equipment[EquipmentSlots.HEAD])
    }

    @Test
    fun `goat horn sound follows the player and cooldown uses the use_cooldown group`() {
        val instrument = mapOf("sound_event" to minecraft("item.goat_horn.sound.0"), "use_duration" to 7.0f, "range" to 256.0f)
        val horn = ItemStack(TestItem("goat_horn"), components = ItemComponents(added = mapOf(
            minecraft("instrument") to instrument,
            minecraft("use_cooldown") to mapOf("seconds" to 1.0f, "cooldown_group" to "minecraft:horns"),
        )))
        val cb = FakeCallbacks()
        assertEquals(UseResultKind.CONSUME, PerItemPredictions.useGoatHorn(cb, Hands.MAIN, horn).kind)
        assertEquals(listOf(Triple(minecraft("item.goat_horn.sound.0"), 16.0f, SoundCategories.RECORD)), cb.boundSounds)
        assertTrue(cb.sounds.isEmpty())
        assertEquals(listOf(minecraft("horns") to 140), cb.cooldowns)
    }

    @Test
    fun `statement 12 use remainder on empty vs non-empty and use cooldown`() {
        val bottle = TestItem("glass_bottle")
        val honey = TestItem("honey_bottle", mapOf(
            "minecraft:consumable" to mapOf("consume_seconds" to 2.0f, "animation" to "drink", "sound" to "minecraft:item.honey_bottle.drink", "has_consume_particles" to false),
            "minecraft:use_remainder" to mapOf("id" to "minecraft:glass_bottle", "count" to 1),
            "minecraft:use_cooldown" to mapOf("seconds" to 1.0f),
        ))
        val cb = FakeCallbacks(itemsById = mapOf("minecraft:glass_bottle" to bottle))

        // Count 1 -> becomes glass_bottle + cooldown 20 ticks
        val single = ItemStack(honey, 1)
        cb.hands[Hands.MAIN] = single
        cb.state.start(Hands.MAIN, single, 40)
        ItemUseLifecycle.completeFromServer(cb)
        assertEquals(bottle, cb.hands[Hands.MAIN]?.item)
        assertEquals(listOf(minecraft("honey_bottle") to 20), cb.cooldowns)

        // Count 2 -> shrinks to 1, NO extra glass_bottle inserted locally into inventory
        val pair = ItemStack(honey, 2)
        cb.hands[Hands.MAIN] = pair
        cb.state.start(Hands.MAIN, pair, 40)
        ItemUseLifecycle.completeFromServer(cb)
        assertEquals(honey, cb.hands[Hands.MAIN]?.item)
        assertEquals(1, cb.hands[Hands.MAIN]?.count)
        assertTrue(cb.inventory.slots.all { it == null })
    }

    @Test
    fun `statement 11_3 ominous bottle and suspicious stew apply local effects`() {
        val ominous = TestItem("ominous_bottle", mapOf(
            "minecraft:consumable" to mapOf("consume_seconds" to 0.0f, "animation" to "drink", "sound" to null, "has_consume_particles" to false),
            "minecraft:ominous_bottle_amplifier" to 3,
        ))
        val stew = TestItem("suspicious_stew", mapOf(
            "minecraft:consumable" to mapOf("consume_seconds" to 0.0f, "animation" to "eat", "sound" to null, "has_consume_particles" to false),
            "minecraft:suspicious_stew_effects" to listOf(mapOf("id" to "minecraft:night_vision", "duration" to 100)),
        ))

        val cb = FakeCallbacks()
        cb.hands[Hands.MAIN] = ItemStack(ominous, 1)
        ItemUseLifecycle.defaultItemUse(cb, Hands.MAIN, cb.hands[Hands.MAIN]!!)
        assertEquals(1, cb.effects.size)
        assertEquals(LocalStatusEffect(minecraft("bad_omen"), 120000, 3, ambient = false, visible = false, showIcon = true), cb.effects[0])

        cb.hands[Hands.MAIN] = ItemStack(stew, 1)
        ItemUseLifecycle.defaultItemUse(cb, Hands.MAIN, cb.hands[Hands.MAIN]!!)
        assertEquals(2, cb.effects.size)
        assertEquals(minecraft("night_vision"), cb.effects[1].effectId)
        assertEquals(100, cb.effects[1].duration)
    }

    @Test
    fun `statement 3 and 4 metadata index 8 sync starts and stops use`() {
        val shield = TestItem("shield", mapOf("minecraft:blocks_attacks" to mapOf("block_delay_seconds" to 0.25f)))
        val state = ItemUseState()
        val offStack = ItemStack(shield)
        val hands = mapOf(Hands.OFF to offStack)

        // bit 0 + bit 1 -> offhand start
        ItemUseLifecycle.syncFromMetadata(state, 0x03, { hands[it] })
        assertTrue(state.active)
        assertEquals(Hands.OFF, state.hand)
        assertEquals(72000, state.remainingTicks)

        // bit 0 clear -> stop
        ItemUseLifecycle.syncFromMetadata(state, 0x00, { hands[it] })
        assertFalse(state.active)
        assertNull(state.stack)
        assertEquals(0, state.remainingTicks)

        val spyglass = TestItem("spyglass")
        val remote = ItemUseState()
        ItemUseLifecycle.syncFromMetadata(remote, 0x03, { if (it == Hands.OFF) ItemStack(spyglass) else null }) {
            PerItemPredictions.useDuration(it)
        }
        assertTrue(remote.active)
        assertEquals(Hands.OFF, remote.hand)
        assertEquals(1200, remote.remainingTicks)
    }
}
