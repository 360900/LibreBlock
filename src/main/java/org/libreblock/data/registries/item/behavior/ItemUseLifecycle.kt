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
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.physics.ItemUsing
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import org.libreblock.util.math.SineTable
import java.util.Random
import kotlin.math.floor

/** Interaction result kinds for client-side item predictions. */
enum class UseResultKind {
    PASS,
    FAIL,
    CONSUME,
    SUCCESS,
    SERVER_SUCCESS,
    ;

    val consumesAction: Boolean get() = this == CONSUME || this == SUCCESS || this == SERVER_SUCCESS
}

/** Result of an item use or block/entity interaction prediction. */
data class ItemUseOutcome(
    val kind: UseResultKind,
    val stack: ItemStack? = null,
    val isItemInteraction: Boolean = false,
) {
    companion object {
        val PASS = ItemUseOutcome(UseResultKind.PASS)
        val FAIL = ItemUseOutcome(UseResultKind.FAIL)
        fun consume(stack: ItemStack? = null) = ItemUseOutcome(UseResultKind.CONSUME, stack)
        fun success(stack: ItemStack? = null, isItemInteraction: Boolean = false) = ItemUseOutcome(UseResultKind.SUCCESS, stack, isItemInteraction)
        fun serverSuccess(stack: ItemStack? = null) = ItemUseOutcome(UseResultKind.SERVER_SUCCESS, stack)
    }
}

/** Item-use tracking state (statements 3-9) over an [ItemUsing] holder. */
open class ItemUseState {
    open var using: ItemUsing? = null
    val active: Boolean get() = using != null
    val hand: Hands get() = using?.hand ?: Hands.MAIN
    val stack: ItemStack? get() = using?.stack
    val remainingTicks: Int get() = using?.remaining ?: 0
    val elapsedTicks: Int get() = using?.tick ?: 0

    /** Statement 3: start using on [hand] with [stack] and [duration]; does nothing if empty or already using. */
    fun start(hand: Hands, stack: ItemStack?, duration: Int): Boolean {
        if (active || stack == null || stack.count <= 0) return false
        using = ItemUsing(hand, stack, duration)
        return true
    }

    /** Statement 5: refreshes the stored stack reference when item type matches; returns false and stops if item type changed. */
    fun refreshOrStop(currentHandStack: ItemStack?): Boolean {
        val using = using ?: return false
        if (currentHandStack == null || currentHandStack.item != using.stack.item) {
            stop()
            return false
        }
        using.stack = currentHandStack
        return true
    }

    fun decrementRemaining() {
        val using = using ?: return
        using.remaining--
        using.tick++
    }

    fun stop() {
        using = null
    }

    /** Statement 9: blocking while using an item with `minecraft:blocks_attacks` once elapsed >= round(delay * 20). */
    fun isBlocking(): Boolean {
        if (!active) return false
        val current = stack ?: return false
        val delaySeconds = ItemData.blockDelaySeconds(current) ?: return false
        val required = floor(delaySeconds * 20.0f + 0.5f).toInt()
        return elapsedTicks >= required
    }

    /** Statement 9: clamp head yaw relative to body yaw to ±15 degrees while blocking. */
    fun clampHeadYaw(headYaw: Float, bodyYaw: Float): Float {
        if (!isBlocking()) return headYaw
        var diff = (headYaw - bodyYaw) % 360.0f
        if (diff >= 180.0f) diff -= 360.0f
        if (diff < -180.0f) diff += 360.0f
        return bodyYaw + diff.coerceIn(-15.0f, 15.0f)
    }
}

/** A single spawned consume item-break particle (combat/interaction statement 63). */
data class ConsumeParticle(val position: Vec3d, val velocity: Vec3d, val stack: ItemStack)

/** Local status effect applied by a consumable listener (statement 11.3). */
data class LocalStatusEffect(
    val effectId: ResourceLocation,
    val duration: Int,
    val amplifier: Int = 0,
    val ambient: Boolean = false,
    val visible: Boolean = true,
    val showIcon: Boolean = true,
)

/** Callbacks providing player and world context to [ItemUseLifecycle]. */
interface ItemUseCallbacks {
    val state: ItemUseState
    val invulnerable: Boolean
    val infiniteMaterials: Boolean

    /** Creative by the player-list entry. */
    val creative: Boolean get() = infiniteMaterials
    val foodLevel: Int
    val saturation: Float
    val eyePosition: Vec3d
    val pitch: Float
    val yaw: Float
    val playerRandom: Random
    val inventory: LocalInventoryOps
    val registries: Registries? get() = null
    val tags: TagManager? get() = null

    fun getHandStack(hand: Hands): ItemStack?
    fun setHandStack(hand: Hands, stack: ItemStack?)
    fun getEquipment(slot: EquipmentSlots): ItemStack?
    fun setEquipment(slot: EquipmentSlots, stack: ItemStack?)
    fun swingMainHandDefault()
    fun playPlayerSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories = SoundCategories.PLAYER)

    /** A direct sound of the player's own consumption, its variant seed drawn from the level's shared random source. */
    fun playConsumeSound(sound: ResourceLocation, volume: Float, pitch: Float) = playPlayerSound(sound, volume, pitch)
    fun playPlayerBoundSound(sound: ResourceLocation, volume: Float, pitch: Float, category: SoundCategories)
    fun spawnConsumeParticle(particle: ConsumeParticle)
    fun updateFood(food: Int, saturation: Float)
    fun addEffect(effect: LocalStatusEffect)
    fun addCooldown(group: ResourceLocation, ticks: Int)
    fun resolveTemplate(template: ItemData.Template): ItemStack?
    fun syncCarriedSlot() = Unit
    fun sendReleaseUsePacket() = Unit
    fun sendCancelUsePacket() = Unit
}

/**
 * Client-side item use lifecycle (spec item/client-behavior statements 3-12).
 */
object ItemUseLifecycle {
    private val BURP_SOUND = minecraft("entity.player.burp")
    private val BAD_OMEN = minecraft("bad_omen")
    private val PLAYER_ENTITY = minecraft("player")
    private val PLAYER_USABLE_SLOTS = setOf(
        EquipmentSlots.MAIN_HAND,
        EquipmentSlots.OFF_HAND,
        EquipmentSlots.HEAD,
        EquipmentSlots.CHEST,
        EquipmentSlots.LEGS,
        EquipmentSlots.FEET,
    )

    /** Statement 13: base use duration in ticks from components (subclass overrides take precedence). */
    fun baseUseDuration(stack: ItemStack): Int {
        ItemData.consumable(stack)?.let { return (it.seconds * 20.0f).toInt() }
        if (ItemData.blocksAttacks(stack) != null) return 72000
        if (ItemData.kineticWeapon(stack) != null) return 72000
        return 0
    }

    /** Statement 13: base use animation name from components (subclass overrides take precedence). */
    fun baseUseAnimation(stack: ItemStack): String {
        ItemData.consumable(stack)?.let { return it.animation }
        if (ItemData.blocksAttacks(stack) != null) return "block"
        if (ItemData.kineticWeapon(stack) != null) return "spear"
        return "none"
    }

    /** Statement 3 & 4: sync living entity metadata index 8 flags (bit 0 = using, bit 1 = off hand). */
    fun syncFromMetadata(
        state: ItemUseState,
        flags: Int,
        getHandStack: (Hands) -> ItemStack?,
        durationOf: (ItemStack) -> Int = ::baseUseDuration,
    ) {
        val using = (flags and 0x01) != 0
        val hand = if ((flags and 0x02) != 0) Hands.OFF else Hands.MAIN
        if (using && !state.active) {
            val stack = getHandStack(hand) ?: return
            state.start(hand, stack, durationOf(stack))
        } else if (!using && state.active) {
            state.stop()
        }
    }

    /** Statement 5: per-tick update while using an item; never auto-completes at r = 0. */
    fun tick(
        callbacks: ItemUseCallbacks,
        onUseTick: (stack: ItemStack, remaining: Int) -> Unit = { stack, remaining -> defaultUseTick(callbacks, stack, remaining) },
    ) {
        val state = callbacks.state
        if (!state.active) return
        val handStack = callbacks.getHandStack(state.hand)
        if (!state.refreshOrStop(handStack)) return
        val current = state.stack ?: return
        val remaining = state.remainingTicks
        onUseTick(current, remaining)
        if (state.active) {
            state.decrementRemaining()
        }
    }

    /** Statement 6: release while use key is up. */
    fun release(
        callbacks: ItemUseCallbacks,
        onRelease: (stack: ItemStack, remaining: Int) -> Boolean = { _, _ -> false },
        useOnRelease: (ItemStack) -> Boolean = { it.item.identifier.path == "crossbow" },
        onUseTick: (stack: ItemStack, remaining: Int) -> Unit = { stack, remaining -> defaultUseTick(callbacks, stack, remaining) },
    ) {
        val state = callbacks.state
        if (!state.active) return
        callbacks.syncCarriedSlot()
        callbacks.sendReleaseUsePacket()
        localRelease(callbacks, onRelease, useOnRelease, onUseTick)
    }

    /** Local release logic shared by statement 6 (key release) and statement 8 (event 9 identity mismatch). */
    fun localRelease(
        callbacks: ItemUseCallbacks,
        onRelease: (stack: ItemStack, remaining: Int) -> Boolean = { _, _ -> false },
        useOnRelease: (ItemStack) -> Boolean = { it.item.identifier.path == "crossbow" },
        onUseTick: (stack: ItemStack, remaining: Int) -> Unit = { stack, remaining -> defaultUseTick(callbacks, stack, remaining) },
    ) {
        val state = callbacks.state
        val stored = state.stack
        val hand = state.hand
        val current = callbacks.getHandStack(hand)
        if (stored != null && current != null && current.item == stored.item) {
            state.refreshOrStop(current)
            val preCount = current.count
            val released = onRelease(current, state.remainingTicks)
            if (released) {
                val after = callbacks.getHandStack(hand)
                val finalStack = applyPostUseEffects(callbacks, current, preCount, after)
                if (finalStack !== after) callbacks.setHandStack(hand, finalStack)
            }
            if (useOnRelease(current) && state.active) {
                onUseTick(current, state.remainingTicks)
                if (state.active) state.decrementRemaining()
            }
        }
        state.stop()
    }

    /** Statement 7: cancel item use on game pause without running release handler. */
    fun cancelOnPause(callbacks: ItemUseCallbacks) {
        val state = callbacks.state
        if (!state.active) return
        state.stop()
        callbacks.sendCancelUsePacket()
    }

    /** Statement 8: server completion via `minecraft:entity_event` id 9. */
    fun completeFromServer(
        callbacks: ItemUseCallbacks,
        onFinish: (stack: ItemStack) -> ItemStack? = { stack -> finishConsumable(callbacks, stack) },
        onRelease: (stack: ItemStack, remaining: Int) -> Boolean = { _, _ -> false },
        useOnRelease: (ItemStack) -> Boolean = { it.item.identifier.path == "crossbow" },
        onUseTick: (stack: ItemStack, remaining: Int) -> Unit = { stack, remaining -> defaultUseTick(callbacks, stack, remaining) },
    ) {
        val state = callbacks.state
        if (!state.active) return
        val hand = state.hand
        val current = callbacks.getHandStack(hand)
        val stored = state.stack
        if (current !== stored) {
            localRelease(callbacks, onRelease, useOnRelease, onUseTick)
            return
        }
        if (stored != null && stored.count > 0) {
            val preCount = stored.count
            val finished = onFinish(stored)
            val replacement = applyPostUseEffects(callbacks, stored, preCount, finished)
            callbacks.setHandStack(hand, replacement)
        }
        state.stop()
    }

    /** Statement 10: default item use (`minecraft:use_item` local prediction). */
    fun defaultItemUse(
        callbacks: ItemUseCallbacks,
        hand: Hands,
        stack: ItemStack,
        durationOf: (ItemStack) -> Int = ::baseUseDuration,
    ): ItemUseOutcome {
        val consumable = ItemData.consumable(stack)
        if (consumable != null) {
            if (!canConsume(callbacks, stack)) return ItemUseOutcome.FAIL
            val ticks = (consumable.seconds * 20.0f).toInt()
            if (ticks > 0) {
                callbacks.state.start(hand, stack, ticks)
                return ItemUseOutcome.consume(stack)
            }
            val preCount = stack.count
            val finished = finishConsumable(callbacks, stack)
            val replacement = applyPostUseEffects(callbacks, stack, preCount, finished)
            callbacks.setHandStack(hand, replacement)
            return ItemUseOutcome.consume(replacement)
        }

        val equippable = ItemData.equippable(stack)
        if (equippable != null && equippable.swappable) {
            return equipSwappable(callbacks, hand, stack, equippable)
        }

        if (ItemData.blocksAttacks(stack) != null) {
            callbacks.state.start(hand, stack, durationOf(stack))
            return ItemUseOutcome.consume(stack)
        }

        val kinetic = ItemData.kineticWeapon(stack)
        if (kinetic != null) {
            callbacks.state.start(hand, stack, durationOf(stack))
            ItemData.sound(kinetic["sound"], callbacks.registries)?.let { sound ->
                callbacks.playPlayerSound(sound, 1.0f, 1.0f)
            }
            return ItemUseOutcome.consume(stack)
        }

        return ItemUseOutcome.PASS
    }

    /** Statement 10.2: swappable equippable local prediction. */
    fun equipSwappable(
        callbacks: ItemUseCallbacks,
        hand: Hands,
        stack: ItemStack,
        equippable: ItemData.Equippable,
    ): ItemUseOutcome {
        if (equippable.slot !in PLAYER_USABLE_SLOTS) return ItemUseOutcome.PASS
        if (!isPlayerAllowedEntity(equippable.allowedEntities, callbacks.registries, callbacks.tags)) return ItemUseOutcome.PASS

        val equipped = callbacks.getEquipment(equippable.slot)
        if (equipped != null) {
            val blocksArmorChange = !callbacks.creative && PerItemPredictions.preventsArmorChange(equipped, callbacks.registries)
            if (blocksArmorChange || ItemData.sameItemAndComponents(equipped, stack)) {
                return ItemUseOutcome.FAIL
            }
        }

        val replacement: ItemStack?
        if (stack.count <= 1) {
            val toEquip = stack.with(count = stack.count)
            callbacks.setEquipment(equippable.slot, toEquip)
            replacement = if (callbacks.creative) {
                equipped ?: stack
            } else {
                equipped
            }
        } else {
            val singleCopy = stack.with(count = 1)
            callbacks.setEquipment(equippable.slot, singleCopy)
            replacement = if (callbacks.infiniteMaterials) stack else stack.with(count = stack.count - 1)
            if (equipped != null && equipped.count > 0) {
                if (!callbacks.inventory.insert(equipped, callbacks.infiniteMaterials)) {
                    ItemBehaviorHelpers.localDrop(equipped) { callbacks.swingMainHandDefault() }
                }
            }
        }
        callbacks.setHandStack(hand, replacement)
        return ItemUseOutcome.success(replacement)
    }

    private fun isPlayerAllowedEntity(allowed: Any?, registries: Registries?, tags: TagManager?): Boolean {
        if (allowed == null) return true
        return when (allowed) {
            is Codecs.IdSet -> {
                val tag = allowed.tag
                if (tag != null) {
                    val key = ResourceLocation.of(tag.removePrefix("#"))
                    tags?.get(MinecraftTagTypes.ENTITY_TYPE)?.get(key)?.any { it.identifier == PLAYER_ENTITY } == true
                } else {
                    val ids = allowed.ids ?: return false
                    val playerId = registries?.entityType?.get(PLAYER_ENTITY)?.let { registries.entityType.getId(it) }
                    playerId != null && playerId in ids
                }
            }

            is String -> {
                if (allowed.startsWith("#")) {
                    val key = ResourceLocation.of(allowed.removePrefix("#"))
                    tags?.get(MinecraftTagTypes.ENTITY_TYPE)?.get(key)?.any { it.identifier == PLAYER_ENTITY } == true
                } else {
                    ResourceLocation.of(allowed) == PLAYER_ENTITY
                }
            }

            is List<*> -> allowed.any { it != null && isPlayerAllowedEntity(it, registries, tags) }
            else -> true
        }
    }

    /** Statement 11.1: can consume check. */
    fun canConsume(callbacks: ItemUseCallbacks, stack: ItemStack): Boolean {
        val food = ItemData.food(stack) ?: return true
        return callbacks.invulnerable || food.alwaysEdible || callbacks.foodLevel < 20
    }

    /** Statement 11.2: consumable effect trigger timing test. */
    fun shouldEmitConsumeEffects(consumeSeconds: Float, remainingTicks: Int): Boolean {
        val total = (consumeSeconds * 20.0f).toInt()
        val wait = (total * 0.21875f).toInt()
        return (total - remainingTicks) > wait && remainingTicks % 4 == 0
    }

    /** Statement 11.2: default per-tick handler for consumable items. */
    fun defaultUseTick(callbacks: ItemUseCallbacks, stack: ItemStack, remainingTicks: Int) {
        val consumable = ItemData.consumable(stack) ?: return
        if (!shouldEmitConsumeEffects(consumable.seconds, remainingTicks)) return
        emitConsumeEffects(callbacks, stack, consumable, particleCount = 5)
    }

    /** Statement 11.2 & 11.3: emit consume particles and sound. */
    fun emitConsumeEffects(callbacks: ItemUseCallbacks, stack: ItemStack, consumable: ItemData.Consumable, particleCount: Int) {
        if (consumable.particles) {
            spawnConsumeParticles(callbacks, stack, particleCount)
        }
        val sound = ItemData.sound(consumable.sound, callbacks.registries)
        if (sound != null) {
            val random = callbacks.playerRandom
            val volume: Float
            val pitch: Float
            if (consumable.animation == "drink") {
                volume = 0.5f
                pitch = 0.9f + 0.1f * random.nextFloat()
            } else {
                volume = if (random.nextBoolean()) 0.5f else 1.0f
                pitch = 1.0f + 0.2f * (random.nextFloat() - random.nextFloat())
            }
            callbacks.playConsumeSound(sound, volume, pitch)
        }
    }

    /** combat/interaction statement 63: exact particle position and velocity math from player's own random source. */
    fun spawnConsumeParticles(callbacks: ItemUseCallbacks, stack: ItemStack, count: Int) {
        val random = callbacks.playerRandom
        val alpha = (-callbacks.pitch * VanillaMath.DEGREES_TO_RADIANS).toDouble()
        val beta = (-callbacks.yaw * VanillaMath.DEGREES_TO_RADIANS).toDouble()
        val sinA = SineTable.sin(alpha).toDouble()
        val cosA = SineTable.cos(alpha).toDouble()
        val sinB = SineTable.sin(beta).toDouble()
        val cosB = SineTable.cos(beta).toDouble()
        val eye = callbacks.eyePosition

        fun rotateX(x: Double, y: Double, z: Double): Triple<Double, Double, Double> =
            Triple(x, y * cosA + z * sinA, z * cosA - y * sinA)

        fun rotateY(x: Double, y: Double, z: Double): Triple<Double, Double, Double> =
            Triple(x * cosB + z * sinB, y, z * cosB - x * sinB)

        repeat(count) {
            val vx0 = (random.nextFloat() - 0.5) * 0.1
            val vy0 = random.nextFloat() * 0.1 + 0.1
            val (vx1, vy1, vz1) = rotateX(vx0, vy0, 0.0)
            val (vx2, vy2, vz2) = rotateY(vx1, vy1, vz1)
            val velocity = Vec3d(vx2, vy2 + 0.05, vz2)

            val py0 = -random.nextFloat() * 0.6 - 0.3
            val px0 = (random.nextFloat() - 0.5) * 0.3
            val pz0 = 0.6
            val (px1, py1, pz1) = rotateX(px0, py0, pz0)
            val (px2, py2, pz2) = rotateY(px1, py1, pz1)
            val position = Vec3d(eye.x + px2, eye.y + py2, eye.z + pz2)

            callbacks.spawnConsumeParticle(ConsumeParticle(position, velocity, stack))
        }
    }

    /** Statement 11.3: finish consuming an item (or instant consume at T = 0). */
    fun finishConsumable(callbacks: ItemUseCallbacks, stack: ItemStack): ItemStack? {
        val consumable = ItemData.consumable(stack) ?: return stack
        emitConsumeEffects(callbacks, stack, consumable, particleCount = 16)

        val food = ItemData.food(stack)
        if (food != null) {
            val sound = ItemData.sound(consumable.sound, callbacks.registries)
            if (sound != null) {
                val random = callbacks.playerRandom
                val pitch = 1.0f + 0.4f * (random.nextFloat() - random.nextFloat())
                callbacks.playConsumeSound(sound, 1.0f, pitch)
            }
            val newFood = (callbacks.foodLevel + food.nutrition).coerceIn(0, 20)
            val newSat = (callbacks.saturation + food.saturation).coerceIn(0.0f, newFood.toFloat())
            callbacks.updateFood(newFood, newSat)
            val burpPitch = 0.9f + 0.1f * callbacks.playerRandom.nextFloat()
            callbacks.playConsumeSound(BURP_SOUND, 0.5f, burpPitch)
        }

        val ominousAmp = (ItemData[stack, "minecraft:ominous_bottle_amplifier"] as? Number)?.toInt()
        if (ominousAmp != null) {
            callbacks.addEffect(
                LocalStatusEffect(
                    effectId = BAD_OMEN,
                    duration = 120000,
                    amplifier = ominousAmp,
                    ambient = false,
                    visible = false,
                    showIcon = true,
                ),
            )
        }

        val stewEffects = ItemData[stack, "minecraft:suspicious_stew_effects"] as? List<*>
        if (stewEffects != null) {
            for (entry in stewEffects) {
                val map = entry as? Map<*, *> ?: continue
                val effectId = resolveMobEffectId(map["type_id"] ?: map["id"], callbacks.registries) ?: continue
                val duration = (map["duration"] as? Number)?.toInt() ?: 160
                callbacks.addEffect(LocalStatusEffect(effectId = effectId, duration = duration))
            }
        }

        return if (callbacks.infiniteMaterials) stack else stack.with(count = stack.count - 1)
    }

    private fun resolveMobEffectId(value: Any?, registries: Registries?): ResourceLocation? = when (value) {
        is Number -> registries?.statusEffect?.getOrNull(value.toInt())?.identifier
        is String -> ResourceLocation.of(value)
        is ResourceLocation -> value
        else -> null
    }

    /** Statement 12: post-use component side effects (`minecraft:use_remainder`, then `minecraft:use_cooldown`). */
    fun applyPostUseEffects(
        callbacks: ItemUseCallbacks,
        originalStack: ItemStack,
        preUseCount: Int,
        afterStack: ItemStack?,
    ): ItemStack? {
        var result = afterStack

        val remainderTemplate = ItemData.useRemainder(originalStack)
        if (remainderTemplate != null && !callbacks.infiniteMaterials) {
            val newCount = result?.count ?: 0
            if (newCount < preUseCount && result == null) {
                result = callbacks.resolveTemplate(remainderTemplate)
            }
        }

        val cooldown = ItemData.useCooldown(originalStack)
        if (cooldown != null) {
            val ticks = (cooldown.seconds * 20.0f).toInt()
            val group = cooldown.group ?: originalStack.item.identifier
            callbacks.addCooldown(group, ticks)
        }

        return result
    }
}
