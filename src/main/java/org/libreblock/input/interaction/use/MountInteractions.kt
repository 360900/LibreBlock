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

package org.libreblock.input.interaction.use

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.animal.horse.AbstractChestedHorse
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.animal.horse.CamelHusk
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.horse.SkeletonHorse
import org.libreblock.data.entities.entities.animal.horse.ZombieHorse
import org.libreblock.data.entities.entities.animal.water.AbstractNautilus
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemBehaviorHelpers
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.PlayerInventoryOps
import org.libreblock.input.interaction.use.UseHandler.Results
import org.libreblock.tags.MinecraftTagTypes

/** What the local player's item interaction with a mount does before the riding step, see spec `other/gaps-5` Part 2. */
class MountInteractions(private val use: UseHandler, private val entities: EntityInteractions) {
    private val session = use.session
    private val player get() = session.player
    private val inventory get() = player.items.inventory
    private val sneaking get() = player.isSneaking
    private val Results.success get() = this == Results.SUCCESS || this == Results.SUCCESS_NO_SWING

    private class Row(val heal: Float, val grows: Boolean = true)

    private fun ItemStack?.isItem(item: ResourceLocation) = this?.item?.identifier == item
    private fun tagged(tag: ResourceLocation, stack: ItemStack) = session.tags.isIn(MinecraftTagTypes.ITEM, tag, stack.item)
    private fun dandelion() = Hands.VALUES.any { inventory[it].isItem(GOLDEN_DANDELION) }
    private fun shrink(hand: Hands, stack: ItemStack) = entities.shrink(hand, stack)

    /** Statement 16. */
    private fun consume(mount: AgeableMob, hand: Hands, stack: ItemStack) {
        if (mount !is AbstractNautilus || !tagged(NAUTILUS_BUCKET_FOOD, stack)) {
            shrink(hand, stack)
            return use.remainder(hand, stack, true)
        }
        val bucket = session.registries.item[WATER_BUCKET]?.let { ItemStack(it, 1) } ?: return
        inventory[hand] = ItemBehaviorHelpers.filledResult(stack, bucket, player.abilities.infiniteMaterials, PlayerInventoryOps(inventory), use.predictions::swingMainHand)
    }

    /** The pitch draws and seed of a muted sound. */
    private fun pitch(mount: Entity) {
        entities.voice(mount)
        entities.drawSoundSeed()
    }

    /** Statement 18.2. */
    private fun happy(mount: Entity) = entities.happy(mount)

    /** The mount's food test (Food tests). */
    private fun food(mount: AgeableMob, stack: ItemStack?): Boolean {
        val tag = when (mount) {
            is CamelHusk -> "camel_husk_food"
            is Camel -> "camel_food"
            is ZombieHorse -> "zombie_horse_food"
            is Llama -> "llama_food"
            is AbstractHorse -> "horse_food"
            is Pig -> "pig_food"
            is Strider -> "strider_food"
            is HappyGhast -> "happy_ghast_food"
            is AbstractNautilus -> if (!mount.isTamed && !mount.isBaby) "nautilus_taming_items" else "nautilus_food"
            else -> return false
        }
        return stack != null && tagged(minecraft(tag), stack)
    }

    /** Statement 15.8; the generic steps are those of [EntityInteractions] for every mob. */
    fun own(mount: AgeableMob, hand: Hands, stack: ItemStack?): Results = when (mount) {
        is Camel -> camel(mount, hand, stack)
        is SkeletonHorse -> if (mount.isTame) horse(mount, hand, stack, false) else Results.PASS
        is AbstractHorse -> horse(mount, hand, stack, true)
        is AbstractNautilus -> nautilus(mount, hand, stack)
        is HappyGhast -> ghast(mount, hand, stack)
        else -> steered(mount, hand, stack)
    }

    /** Statement 17. */
    private fun baby(mount: AgeableMob, hand: Hands, stack: ItemStack?): Results {
        if (stack != null && food(mount, stack)) {
            if (!mount.isBaby || mount.ageLocked || mount is SkeletonHorse || mount is ZombieHorse) return Results.SUCCESS_NO_SWING
            consume(mount, hand, stack)
            if (mount is Pig && mount.hasEatSound || mount is AbstractNautilus) entities.eat(mount)
            return Results.SUCCESS
        }
        return entities.dandelion(mount, hand, stack)
    }

    /** Statement 18. */
    private fun feed(mount: AbstractHorse, hand: Hands, stack: ItemStack): Results {
        val row = (if (mount is Llama) LLAMA_FEEDING else HORSE_FEEDING)[stack.item.identifier]
        val used = row != null && row.heal > 0.0f && mount.healable
        if (used) mount.heal(row.heal)
        if (mount.isBaby && row?.grows == true && !mount.ageLocked) happy(mount)
        if (used) {
            if (!mount.isSilent) pitch(mount)
            shrink(hand, stack)
        }
        return Results.SUCCESS_NO_SWING
    }

    private fun ride(mount: AbstractHorse) {
        if (mount.reachesRidingStep(player)) mount.resetRearing()
    }

    /** Statements 19 and 20; [early] is statement 19.1. */
    private fun horse(mount: AbstractHorse, hand: Hands, stack: ItemStack?, early: Boolean): Results {
        val ridden = mount.attachment.passengers.isNotEmpty()
        if (early && stack != null && !ridden && !(!mount.isBaby && mount.isTame && sneaking) && (mount is ZombieHorse || !(mount.isBaby && dandelion()))) {
            if (food(mount, stack)) return feed(mount, hand, stack)
            if (!mount.isTame) return Results.SUCCESS
            if (mount is AbstractChestedHorse && !mount.hasChest && stack.isItem(CHEST)) {
                mount.hasChest = true
                pitch(mount)
                shrink(hand, stack)
                return Results.SUCCESS
            }
        }
        if (ridden || mount.isBaby) return baby(mount, hand, stack)
        if (mount.isTame && sneaking) return Results.SUCCESS
        if (stack != null) {
            if (use.predictions.interact(mount, stack)) return Results.SUCCESS
            if (VehicleEquipment.wearable(mount, stack, EquipmentSlots.BODY) && !VehicleEquipment.wears(mount, EquipmentSlots.BODY)) {
                mount.equipment[EquipmentSlots.BODY] = stack.with(count = 1)
                shrink(hand, stack)
                return Results.SUCCESS
            }
        }
        ride(mount)
        return Results.SUCCESS
    }

    /** Statement 21. */
    private fun camel(mount: Camel, hand: Hands, stack: ItemStack?): Results {
        if (sneaking && !mount.isBaby) return Results.SUCCESS
        if (stack != null && use.predictions.interact(mount, stack)) return Results.SUCCESS
        if (stack != null && food(mount, stack)) {
            val heal = mount.healable
            val grow = mount.isBaby && !mount.ageLocked
            if (heal) mount.heal(CAMEL_HEAL)
            if (grow) happy(mount)
            if (heal || grow) {
                if (!mount.isSilent) pitch(mount)
                shrink(hand, stack)
            }
            return Results.SUCCESS_NO_SWING
        }
        if (mount.attachment.passengers.size < 2 && !mount.isBaby) {
            ride(mount)
            return Results.SUCCESS_NO_SWING
        }
        return if (mount.isBaby && dandelion()) baby(mount, hand, stack) else Results.FAIL
    }

    /** Statement 22. */
    private fun steered(mount: AgeableMob, hand: Hands, stack: ItemStack?): Results {
        val food = food(mount, stack)
        if (!food && VehicleEquipment.wears(mount, EquipmentSlots.SADDLE) && mount.attachment.passengers.isEmpty() && !sneaking) return Results.SUCCESS
        val result = baby(mount, hand, stack)
        if (result.success) {
            if (mount is Strider && food && !mount.isSilent) pitch(mount)
            return result
        }
        return if (stack != null && VehicleEquipment.wearable(mount, stack, EquipmentSlots.SADDLE) && use.predictions.interact(mount, stack)) Results.SUCCESS else Results.PASS
    }

    /** Statement 23. */
    private fun nautilus(mount: AbstractNautilus, hand: Hands, stack: ItemStack?): Results {
        if (mount.isBaby) return baby(mount, hand, stack)
        if (mount.isTamed && sneaking) return Results.SUCCESS
        val food = food(mount, stack)
        if (stack != null) {
            if (food && mount.healable) {
                consume(mount, hand, stack)
                mount.heal(ItemData.food(stack)?.let { 2.0f * it.nutrition } ?: 1.0f)
                pitch(mount)
                return Results.SUCCESS
            }
            if (use.predictions.interact(mount, stack)) return Results.SUCCESS
        }
        if (mount.isTamed && !sneaking && !food) return Results.SUCCESS
        return baby(mount, hand, stack)
    }

    /** Statement 24. */
    private fun ghast(mount: HappyGhast, hand: Hands, stack: ItemStack?): Results {
        if (mount.isBaby) return baby(mount, hand, stack)
        if (stack != null && use.predictions.interact(mount, stack)) return Results.SUCCESS
        if (VehicleEquipment.wears(mount, EquipmentSlots.BODY) && !sneaking) return Results.SUCCESS
        return baby(mount, hand, stack)
    }

    companion object {
        const val CAMEL_HEAL = 2.0f
        private val CHEST = minecraft("chest")
        private val WATER_BUCKET = minecraft("water_bucket")
        private val GOLDEN_DANDELION = minecraft("golden_dandelion")
        private val NAUTILUS_BUCKET_FOOD = minecraft("nautilus_bucket_food")

        /** Feeding table. */
        private val HORSE_FEEDING = mapOf(
            minecraft("wheat") to Row(2.0f), minecraft("sugar") to Row(1.0f), minecraft("hay_block") to Row(20.0f), minecraft("apple") to Row(3.0f), minecraft("carrot") to Row(3.0f),
            minecraft("red_mushroom") to Row(3.0f, false), minecraft("golden_carrot") to Row(4.0f), minecraft("golden_apple") to Row(10.0f), minecraft("enchanted_golden_apple") to Row(10.0f),
        )
        private val LLAMA_FEEDING = mapOf(minecraft("wheat") to Row(2.0f), minecraft("hay_block") to Row(10.0f))
    }
}
