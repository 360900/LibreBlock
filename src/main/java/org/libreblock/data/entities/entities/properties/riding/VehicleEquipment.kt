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

package org.libreblock.data.entities.entities.properties.riding

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.animal.horse.CamelHusk
import org.libreblock.data.entities.entities.animal.horse.Donkey
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.horse.Mule
import org.libreblock.data.entities.entities.animal.horse.SkeletonHorse
import org.libreblock.data.entities.entities.animal.horse.ZombieHorse
import org.libreblock.data.entities.entities.animal.water.AbstractNautilus
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.MinecraftTagTypes

object VehicleEquipment {
    val EQUIPPABLE = minecraft("equippable")
    val CAN_EQUIP_SADDLE = minecraft("can_equip_saddle")
    val CAN_EQUIP_HARNESS = minecraft("can_equip_harness")
    val CAN_FLOAT_WHILE_RIDDEN = minecraft("can_float_while_ridden")
    val CAN_TURN_IN_BOATS = minecraft("can_turn_in_boats")
    val CANNOT_BE_PUSHED_ONTO_BOATS = minecraft("cannot_be_pushed_onto_boats")

    const val EQUIPPABLE_SLOT_BODY = 6
    const val EQUIPPABLE_SLOT_SADDLE = 7

    private val DEFAULT_CAN_EQUIP_SADDLE = setOf(
        minecraft("horse"),
        minecraft("skeleton_horse"),
        minecraft("zombie_horse"),
        minecraft("donkey"),
        minecraft("mule"),
        minecraft("pig"),
        minecraft("strider"),
        minecraft("camel"),
        minecraft("camel_husk"),
        minecraft("nautilus"),
        minecraft("zombie_nautilus"),
    )

    private val DEFAULT_CAN_EQUIP_HARNESS = setOf(minecraft("happy_ghast"))

    private val DEFAULT_CAN_FLOAT_WHILE_RIDDEN = setOf(
        minecraft("horse"),
        minecraft("zombie_horse"),
        minecraft("mule"),
        minecraft("donkey"),
        minecraft("camel"),
        minecraft("camel_husk"),
    )

    private val DEFAULT_CAN_TURN_IN_BOATS = setOf(minecraft("breeze"))

    private val SADDLE_ITEM = minecraft("saddle")

    fun isInEntityTag(entity: Entity, tag: ResourceLocation, fallback: Set<ResourceLocation>): Boolean {
        val loaded = entity.session.tags[MinecraftTagTypes.ENTITY_TYPE]?.get(tag)
        if (loaded != null) return entity.type in loaded
        return entity.type.identifier in fallback
    }

    fun canFloatWhileRidden(entity: Entity): Boolean = isInEntityTag(entity, CAN_FLOAT_WHILE_RIDDEN, DEFAULT_CAN_FLOAT_WHILE_RIDDEN)

    fun canTurnInBoats(entity: Entity): Boolean = isInEntityTag(entity, CAN_TURN_IN_BOATS, DEFAULT_CAN_TURN_IN_BOATS)

    /** The mounts of other/gaps-5 Part 2. */
    fun mount(entity: Entity) = entity is AbstractHorse || entity is Pig || entity is Strider || entity is AbstractNautilus || entity is HappyGhast

    /** other/gaps-5, Slot table. */
    fun canUseSaddleSlot(entity: LivingEntity): Boolean = when (entity) {
        is Donkey, is Mule -> entity.isAlive && !entity.isBaby && entity.isTame
        is AbstractNautilus -> entity.isAlive && !entity.isBaby && entity.isTamed
        is CamelHusk -> entity.isAlive
        is Camel, is Pig, is Strider -> entity.isAlive && !entity.isBaby
        is Horse, is SkeletonHorse, is ZombieHorse, is Llama, is HappyGhast -> true
        else -> false
    }

    /** other/gaps-5, Slot table. */
    fun canUseBodySlot(entity: LivingEntity): Boolean = when (entity) {
        is HappyGhast -> entity.isAlive && !entity.isBaby
        is AbstractNautilus -> entity.isAlive && !entity.isBaby && entity.isTamed
        is AbstractHorse, is Pig, is Strider -> true
        else -> false
    }

    /** Whether [entity] can use [slot]; only the mounts' rules are specified, every other slot counts as usable. */
    fun canUse(entity: LivingEntity, slot: EquipmentSlots) = when {
        !mount(entity) -> true
        slot == EquipmentSlots.SADDLE -> canUseSaddleSlot(entity)
        slot == EquipmentSlots.BODY -> canUseBodySlot(entity)
        else -> true
    }

    /** Whether [stack] is wearable in [slot] by [entity] (other/gaps-5 statement 14). */
    fun wearable(entity: LivingEntity, stack: ItemStack, slot: EquipmentSlots): Boolean {
        val equippable = ItemData.equippable(stack) ?: return false
        return equippable.slot == slot && canUse(entity, slot) && PerItemPredictions.isEntityAllowed(equippable.allowedEntities, entity.type.identifier, entity.session.registries, entity.session.tags)
    }

    /** Saddled or armored: [slot] holds a stack wearable there. */
    fun wears(entity: LivingEntity, slot: EquipmentSlots) = entity.equipment[slot]?.let { wearable(entity, it, slot) } == true

    fun hasValidSaddle(entity: LivingEntity): Boolean {
        if (!canUseSaddleSlot(entity)) return false
        val stack = entity.equipment[EquipmentSlots.SADDLE] ?: return false
        return isValidEquippable(entity, stack, EQUIPPABLE_SLOT_SADDLE, "saddle")
    }

    fun hasValidBodyItem(entity: LivingEntity): Boolean {
        if (!canUseBodySlot(entity)) return false
        val stack = entity.equipment[EquipmentSlots.BODY] ?: return false
        return isValidEquippable(entity, stack, EQUIPPABLE_SLOT_BODY, "body")
    }

    @Suppress("UNCHECKED_CAST")
    private fun equippableOf(stack: ItemStack): Map<String, Any?>? {
        if (EQUIPPABLE in stack.components.removed) return null
        val added = stack.components[EQUIPPABLE] as? Map<String, Any?>
        if (added != null) return added
        val id = stack.item.identifier
        if (id == SADDLE_ITEM) {
            return mapOf("slot" to EQUIPPABLE_SLOT_SADDLE, "allowed_entities" to Codecs.IdSet(CAN_EQUIP_SADDLE.toString(), null))
        }
        if (id.namespace == "minecraft" && id.path.endsWith("_harness")) {
            return mapOf("slot" to EQUIPPABLE_SLOT_BODY, "allowed_entities" to Codecs.IdSet(CAN_EQUIP_HARNESS.toString(), null))
        }
        return null
    }

    private fun isValidEquippable(entity: Entity, stack: ItemStack, expectedSlotId: Int, expectedSlotName: String): Boolean {
        val component = equippableOf(stack) ?: return false
        val slot = component["slot"]
        val slotMatches = when (slot) {
            is Number -> slot.toInt() == expectedSlotId
            is String -> slot == expectedSlotName
            else -> false
        }
        if (!slotMatches) return false
        return isAllowedEntity(entity, component["allowed_entities"])
    }

    private fun isAllowedEntity(entity: Entity, allowed: Any?): Boolean = when (allowed) {
        null -> true
        is Codecs.IdSet -> {
            if (allowed.tag != null) {
                val tag = ResourceLocation.of(allowed.tag)
                val fallback = when (tag) {
                    CAN_EQUIP_SADDLE -> DEFAULT_CAN_EQUIP_SADDLE
                    CAN_EQUIP_HARNESS -> DEFAULT_CAN_EQUIP_HARNESS
                    else -> emptySet()
                }
                isInEntityTag(entity, tag, fallback)
            } else {
                val ids = allowed.ids ?: return false
                val id = entity.session.registries.entityType.getId(entity.type)
                id in ids
            }
        }
        is Collection<*> -> allowed.any {
            when (it) {
                is ResourceLocation -> it == entity.type.identifier
                is String -> ResourceLocation.of(it) == entity.type.identifier
                is Number -> it.toInt() == entity.session.registries.entityType.getId(entity.type)
                else -> false
            }
        }
        is ResourceLocation -> allowed == entity.type.identifier
        else -> false
    }
}
