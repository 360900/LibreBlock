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

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.sound.SoundEvents
import org.libreblock.input.interaction.InteractionComponents
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate

/**
 * Effective data components of a stack: its patch over its item's defaults. Patch values are in their network form,
 * defaults in their data form; the readers accept both.
 */
object ItemData {
    val ANIMATIONS = listOf("none", "eat", "drink", "block", "bow", "trident", "crossbow", "spyglass", "toot_horn", "brush", "bundle", "spear")
    private val WIRE_SLOTS = listOf("mainhand", "feet", "legs", "chest", "head", "offhand", "body", "saddle")

    operator fun get(stack: ItemStack, type: String): Any? {
        val location = ResourceLocation.of(type)
        if (location in stack.components.removed) return null
        if (stack.components.added.containsKey(location)) return stack.components.added[location]
        return stack.item.defaults[type] ?: InteractionComponents[stack, location]
    }

    fun has(stack: ItemStack, type: String): Boolean {
        val location = ResourceLocation.of(type)
        if (location in stack.components.removed) return false
        return stack.components.added.containsKey(location) || stack.item.defaults.containsKey(type) || InteractionComponents[stack, location] != null
    }

    @Suppress("UNCHECKED_CAST")
    private fun map(stack: ItemStack, type: String) = this[stack, type] as? Map<String, Any?>

    private fun Any?.float() = (this as Number?)?.toFloat()
    private fun Any?.int() = (this as Number?)?.toInt()

    data class Consumable(val seconds: Float, val animation: String, val sound: Any?, val particles: Boolean)
    data class Food(val nutrition: Int, val saturation: Float, val alwaysEdible: Boolean)
    data class UseCooldown(val seconds: Float, val group: ResourceLocation?)
    data class Equippable(val slot: EquipmentSlots, val swappable: Boolean, val allowedEntities: Any?, val equipOnInteract: Boolean, val cameraOverlay: ResourceLocation?)
    data class UseEffects(val canSprint: Boolean, val interactVibrations: Boolean, val speedMultiplier: Float)
    data class PiercingWeapon(val dealsKnockback: Boolean, val dismounts: Boolean, val sound: Any?, val hitSound: Any?)
    data class AttackRange(val minReach: Float, val maxReach: Float, val minCreativeReach: Float, val maxCreativeReach: Float, val hitboxMargin: Float, val mobFactor: Float)
    data class Template(val item: Any, val count: Int, val components: ItemComponents = ItemComponents.EMPTY) {

        fun resolve(registries: Registries): ItemStack? {
            val item = when (item) {
                is Number -> registries.item.getOrNull(item.toInt())
                is String -> registries.item[ResourceLocation.of(item)]
                is ResourceLocation -> registries.item[item]
                else -> null
            } ?: return null
            return ItemStack(item, count, components = components)
        }
    }

    fun sameItemAndComponents(a: ItemStack?, b: ItemStack?): Boolean {
        if (a == null || b == null) return false
        return a.item == b.item && a.components == b.components && a.display == b.display && a.durability == b.durability && a.enchanting == b.enchanting && a.hide == b.hide && a.nbt == b.nbt
    }

    fun useEffects(stack: ItemStack?): UseEffects {
        val map = stack?.let { map(it, "minecraft:use_effects") } ?: return DEFAULT_USE_EFFECTS
        return UseEffects(
            canSprint = map["can_sprint"] as Boolean? ?: false,
            interactVibrations = map["interact_vibrations"] as Boolean? ?: true,
            speedMultiplier = map["speed_multiplier"].float() ?: 0.2f,
        )
    }

    fun piercingWeapon(stack: ItemStack?): PiercingWeapon? {
        val map = stack?.let { map(it, "minecraft:piercing_weapon") } ?: return null
        return PiercingWeapon(
            dealsKnockback = map["deals_knockback"] as Boolean? ?: true,
            dismounts = map["dismounts"] as Boolean? ?: false,
            sound = map["sound"],
            hitSound = map["hit_sound"],
        )
    }

    fun attackRange(stack: ItemStack?): AttackRange? {
        val map = stack?.let { map(it, "minecraft:attack_range") } ?: return null
        return AttackRange(
            minReach = map["min_reach"].float() ?: 0.0f,
            maxReach = map["max_reach"].float() ?: 3.0f,
            minCreativeReach = map["min_creative_reach"].float() ?: 0.0f,
            maxCreativeReach = map["max_creative_reach"].float() ?: 5.0f,
            hitboxMargin = map["hitbox_margin"].float() ?: 0.3f,
            mobFactor = map["mob_factor"].float() ?: 1.0f,
        )
    }

    fun useRemainder(stack: ItemStack): Template? = template(this[stack, "minecraft:use_remainder"])

    fun blocksAttacks(stack: ItemStack?): Map<String, Any?>? = stack?.let { map(it, "minecraft:blocks_attacks") }

    private val DEFAULT_USE_EFFECTS = UseEffects(canSprint = false, interactVibrations = true, speedMultiplier = 0.2f)

    fun consumable(stack: ItemStack): Consumable? {
        val map = map(stack, "minecraft:consumable") ?: return null
        val animation = when (val value = map["animation"]) {
            is Number -> ANIMATIONS[value.toInt()]
            is String -> value.removePrefix("minecraft:")
            else -> "eat"
        }
        return Consumable(map["consume_seconds"].float() ?: 1.6f, animation, map["sound"], map["has_consume_particles"] as Boolean? ?: true)
    }

    fun food(stack: ItemStack): Food? {
        val map = map(stack, "minecraft:food") ?: return null
        return Food(map["nutrition"].int() ?: 0, map["saturation"].float() ?: 0.0f, map["can_always_eat"] as Boolean? ?: false)
    }

    fun useCooldown(stack: ItemStack): UseCooldown? {
        val map = map(stack, "minecraft:use_cooldown") ?: return null
        return UseCooldown(map["seconds"].float() ?: 0.0f, map["cooldown_group"]?.let { ResourceLocation.of(it.toString()) })
    }

    fun blockDelaySeconds(stack: ItemStack): Float? = map(stack, "minecraft:blocks_attacks")?.let { it["block_delay_seconds"].float() ?: 0.0f }

    fun kineticWeapon(stack: ItemStack): Map<String, Any?>? = map(stack, "minecraft:kinetic_weapon")

    data class KineticWeapon(val delay: Int, val dismount: Int?, val knockback: Int?, val damage: Int?, val forward: Float)

    fun kineticWeaponData(stack: ItemStack?): KineticWeapon? {
        val data = stack?.let(::kineticWeapon) ?: return null
        fun condition(key: String) = ((data[key] as? Map<*, *>)?.get("max_duration_ticks") as? Number)?.toInt()
        return KineticWeapon(
            delay = (data["delay_ticks"] as? Number)?.toInt() ?: 0,
            dismount = condition("dismount_conditions"),
            knockback = condition("knockback_conditions"),
            damage = condition("damage_conditions"),
            forward = (data["forward_movement"] as? Number)?.toFloat() ?: 0.0f,
        )
    }

    /** The spear use rule: the kinetic weapon data of [stack] when [ticks] are positive and [using] is absent or matches [holding]. */
    fun <T> kineticWeaponUse(stack: ItemStack?, holding: T, using: T?, ticks: Int): KineticWeapon? {
        if (ticks <= 0 || (using != null && using != holding)) return null
        return kineticWeaponData(stack)
    }

    fun equippable(stack: ItemStack): Equippable? {
        val map = map(stack, "minecraft:equippable") ?: return null
        val slot = when (val value = map["slot"]) {
            is Number -> WIRE_SLOTS[value.toInt()]
            else -> value.toString()
        }
        return Equippable(EquipmentSlots[slot], map["swappable"] as Boolean? ?: true, map["allowed_entities"], map["equip_on_interact"] as Boolean? ?: false, map["camera_overlay"]?.let { it as? ResourceLocation ?: ResourceLocation.of(it.toString()) })
    }

    fun minimumAttackCharge(stack: ItemStack?): Float = stack?.let { this[it, "minecraft:minimum_attack_charge"].float() } ?: 0.0f

    fun maxStackSize(stack: ItemStack): Int = this[stack, "minecraft:max_stack_size"].int() ?: 64

    fun maxDamage(stack: ItemStack): Int? = this[stack, "minecraft:max_damage"].int()

    fun damage(stack: ItemStack): Int? = this[stack, "minecraft:damage"].int()

    /** Statement 38.1: damageable stacks have a max damage and a damage and are not unbreakable. */
    fun isDamageable(stack: ItemStack) = maxDamage(stack) != null && damage(stack) != null && !has(stack, "minecraft:unbreakable")

    fun isDamaged(stack: ItemStack): Boolean {
        if (!isDamageable(stack)) return false
        val max = maxDamage(stack) ?: return false
        return (damage(stack) ?: 0).coerceIn(0, max) > 0
    }

    fun template(value: Any?): Template? = when (value) {
        is ItemStackTemplate -> Template(value.item, value.count, value.components)
        is Map<*, *> -> Template(value["id"].toString(), value["count"].int() ?: 1)
        is String -> Template(value, 1)
        else -> null
    }

    fun templates(stack: ItemStack, type: String): List<Any?> = this[stack, type] as? List<Any?> ?: emptyList()

    /** The sound id of a `Sound` value: a registry id, an inline sound event or an identifier. */
    fun sound(value: Any?, registries: Registries?): ResourceLocation? = when (value) {
        is Codecs.IdOr<*> -> if (value.id >= 0) registries?.soundEvent?.getOrNull(value.id) else sound(value.value, registries)
        is ResourceLocation -> value
        is String -> runCatching { ResourceLocation.of(SoundEvents.identifier(value)) }.getOrNull()
        is Map<*, *> -> (value["sound_id"] as? String ?: value["sound_name"] as? String)?.let { name -> runCatching { ResourceLocation.of(SoundEvents.identifier(name)) }.getOrNull() }
        else -> null
    }

    /** The level of the enchantment [id] in `minecraft:enchantments`, 0 when absent. */
    fun enchantment(stack: ItemStack, id: String, registries: Registries?): Int {
        val enchantments = this[stack, "minecraft:enchantments"] as? Map<*, *> ?: return 0
        for ((key, level) in enchantments) {
            val name = when (key) {
                is Int -> registries?.enchantment?.getOrNull(key)?.identifier?.toString()
                else -> key.toString()
            }
            if (name == id) return level.int() ?: 0
        }
        return 0
    }

    /** The entity type of `minecraft:entity_data`, or null when absent. */
    fun entityType(stack: ItemStack, registries: Registries?): ResourceLocation? = when (val type = (this[stack, "minecraft:entity_data"] as? Map<*, *>)?.let { it["entity_type"] ?: it["id"] }) {
        is Number -> registries?.entityType?.getOrNull(type.toInt())?.identifier
        is String -> ResourceLocation.of(type)
        is ResourceLocation -> type
        else -> null
    }
}
