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
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import org.libreblock.util.math.SineTable

/**
 * Shared client-side item helpers (spec item/client-behavior statements 1, 1a, 1b, 1c).
 */
object ItemBehaviorHelpers {

    /** Statement 1: a world sound plays locally iff [excludedIsLocalPlayer] is true. */
    fun playWorldSound(
        audio: AbstractAudioPlayer?,
        excludedIsLocalPlayer: Boolean,
        sound: ResourceLocation,
        position: Vec3d,
        category: SoundCategories,
        volume: Float = 1.0f,
        pitch: Float = 1.0f,
        seed: Long? = null,
    ): Boolean {
        if (!excludedIsLocalPlayer) return false
        audio?.play(sound, position, volume, pitch, category, seed)
        return true
    }

    /** Statement 1: a direct local-player sound always plays at the player's position with PLAYER category and no distance delay. */
    fun playPlayerSound(
        audio: AbstractAudioPlayer?,
        playerPosition: Vec3d,
        sound: ResourceLocation,
        volume: Float = 1.0f,
        pitch: Float = 1.0f,
        category: SoundCategories = SoundCategories.PLAYER,
        seed: Long? = null,
    ) {
        audio?.playLevel(sound, playerPosition, category, volume, pitch, SoundAttenuation.LINEAR, delay = 0, seed = seed)
    }

    /** View vector from pitch and yaw in degrees using table sine/cosine (combat/interaction Terms 3). */
    fun viewVector(pitch: Float, yaw: Float): Vec3d {
        val a = pitch * VanillaMath.DEGREES_TO_RADIANS
        val b = -yaw * VanillaMath.DEGREES_TO_RADIANS
        val ps = SineTable.sin(a.toDouble())
        val pc = SineTable.cos(a.toDouble())
        val ys = SineTable.sin(b.toDouble())
        val yc = SineTable.cos(b.toDouble())
        return Vec3d((ys * pc).toDouble(), (-ps).toDouble(), (yc * pc).toDouble())
    }

    /** Statement 1a: local drop starts a main-hand default swing for a non-empty stack, with no packet and no local entity. */
    fun localDrop(stack: ItemStack?, swingMainHandDefault: () -> Unit): Boolean {
        if (stack == null || stack.count <= 0) return false
        swingMainHandDefault()
        return true
    }

    /** Statement 1b: filled-result rule for held stack [held] and new stack [newStack]. */
    fun filledResult(
        held: ItemStack,
        newStack: ItemStack,
        infiniteMaterials: Boolean,
        inventory: LocalInventoryOps,
        swingMainHandDefault: () -> Unit,
    ): ItemStack? {
        if (infiniteMaterials) {
            if (!inventory.containsSameItemAndComponents(newStack)) {
                inventory.insert(newStack, infiniteMaterials = true)
            }
            return held
        }
        val remaining = held.with(count = held.count - 1) ?: return newStack
        if (!inventory.insert(newStack, infiniteMaterials = false)) {
            localDrop(newStack, swingMainHandDefault)
        }
        return remaining
    }

    /** Filled result without shortcut (entity/interaction-results 4): infinite materials keep [held] and still insert [newStack]. */
    fun filledResultWithoutShortcut(held: ItemStack, newStack: ItemStack, infiniteMaterials: Boolean, inventory: LocalInventoryOps, swingMainHandDefault: () -> Unit): ItemStack? {
        val remaining = if (infiniteMaterials) held else held.with(count = held.count - 1) ?: return newStack
        if (!inventory.insert(newStack, infiniteMaterials)) localDrop(newStack, swingMainHandDefault)
        return remaining
    }

    /** Statement 1c: may-use-item-at check for position [position] and face [face]. */
    fun mayUseItemAt(
        mayBuild: Boolean,
        held: ItemStack?,
        position: BlockPosition,
        face: Directions,
        blockAt: (BlockPosition) -> BlockState?,
        registries: Registries? = null,
        tags: TagManager? = null,
    ): Boolean {
        if (mayBuild) return true
        if (held == null) return false
        val against = position + face.inverted
        val state = blockAt(against) ?: return false
        return matchesBlockPredicates(ItemData[held, "minecraft:can_place_on"], state, registries, tags)
    }

    /** Matches a `minecraft:can_place_on` or `minecraft:can_break` predicate list against [state]. */
    fun matchesBlockPredicates(
        raw: Any?,
        state: BlockState,
        registries: Registries? = null,
        tags: TagManager? = null,
    ): Boolean {
        val predicates = when (raw) {
            is List<*> -> raw
            is Map<*, *> -> (raw["predicates"] as? List<*>) ?: listOf(raw)
            else -> return false
        }
        return predicates.any { it is Map<*, *> && matchesSingleBlockPredicate(it, state, registries, tags) }
    }

    private fun matchesSingleBlockPredicate(
        predicate: Map<*, *>,
        state: BlockState,
        registries: Registries?,
        tags: TagManager?,
    ): Boolean {
        val blocks = predicate["blocks"]
        if (blocks != null && !matchesBlockHolderSet(blocks, state, registries, tags)) return false

        val stateProps = predicate["state"]
        if (stateProps != null && !matchesBlockProperties(stateProps, state)) return false
        return true
    }

    private fun matchesBlockHolderSet(
        blocks: Any,
        state: BlockState,
        registries: Registries?,
        tags: TagManager?,
    ): Boolean {
        val blockId = state.block.identifier
        return when (blocks) {
            is Codecs.IdSet -> {
                val tag = blocks.tag
                if (tag != null) {
                    val tagKey = ResourceLocation.of(tag.removePrefix("#"))
                    val blockTags = tags?.get(MinecraftTagTypes.BLOCK)
                    blockTags?.get(tagKey)?.any { it.identifier == blockId } == true
                } else {
                    val ids = blocks.ids ?: return false
                    val stateBlockId = registries?.block?.getId(state.block)
                    stateBlockId != null && stateBlockId in ids
                }
            }

            is String -> {
                if (blocks.startsWith("#")) {
                    val tagKey = ResourceLocation.of(blocks.removePrefix("#"))
                    val blockTags = tags?.get(MinecraftTagTypes.BLOCK)
                    blockTags?.get(tagKey)?.any { it.identifier == blockId } == true
                } else {
                    ResourceLocation.of(blocks) == blockId
                }
            }

            is List<*> -> blocks.any { it != null && matchesBlockHolderSet(it, state, registries, tags) }
            else -> false
        }
    }

    private fun matchesBlockProperties(stateProps: Any, state: BlockState): Boolean {
        val props = state.properties
        when (stateProps) {
            is List<*> -> {
                for (entry in stateProps) {
                    val map = entry as? Map<*, *> ?: continue
                    val name = map["name"]?.toString() ?: continue
                    val actual = props.entries.firstOrNull { it.key.name == name }?.value?.toString() ?: return false
                    if (map["exact"] == true) {
                        if (actual != map["value"]?.toString()) return false
                    } else {
                        val min = map["min"]?.toString()
                        val max = map["max"]?.toString()
                        val actualInt = actual.toIntOrNull()
                        if (min != null) {
                            val minInt = min.toIntOrNull()
                            if (actualInt != null && minInt != null) {
                                if (actualInt < minInt) return false
                            } else if (actual < min) return false
                        }
                        if (max != null) {
                            val maxInt = max.toIntOrNull()
                            if (actualInt != null && maxInt != null) {
                                if (actualInt > maxInt) return false
                            } else if (actual > max) return false
                        }
                    }
                }
            }

            is Map<*, *> -> {
                for ((key, expected) in stateProps) {
                    val name = key?.toString() ?: continue
                    val actual = props.entries.firstOrNull { it.key.name == name }?.value?.toString() ?: return false
                    if (expected is Map<*, *>) {
                        val min = expected["min"]?.toString()
                        val max = expected["max"]?.toString()
                        val actualInt = actual.toIntOrNull()
                        if (min != null) {
                            val minInt = min.toIntOrNull()
                            if (actualInt != null && minInt != null) {
                                if (actualInt < minInt) return false
                            } else if (actual < min) return false
                        }
                        if (max != null) {
                            val maxInt = max.toIntOrNull()
                            if (actualInt != null && maxInt != null) {
                                if (actualInt > maxInt) return false
                            } else if (actual > max) return false
                        }
                    } else if (actual != expected?.toString()) {
                        return false
                    }
                }
            }
        }
        return true
    }
}

/** Inventory operations needed by local item predictions (statements 1a, 1b, 10.2, 28, 29.5, 29.6). */
interface LocalInventoryOps {
    fun containsSameItemAndComponents(stack: ItemStack): Boolean

    /**
     * Statement 1a insertion semantics:
     * - An empty stack never fits (returns false).
     * - When at least 1 item is taken, any overflow is discarded locally and returns true.
     * - When 0 items are taken, returns true iff [infiniteMaterials] is true (discarded locally), else false.
     */
    fun insert(stack: ItemStack?, infiniteMaterials: Boolean): Boolean
}

/** Simple array-backed implementation of [LocalInventoryOps] for tests and offline simulation. */
class SlotArrayInventoryOps(val slots: Array<ItemStack?>) : LocalInventoryOps {

    override fun containsSameItemAndComponents(stack: ItemStack): Boolean =
        slots.any { it != null && ItemData.sameItemAndComponents(it, stack) }

    override fun insert(stack: ItemStack?, infiniteMaterials: Boolean): Boolean {
        if (stack == null || stack.count <= 0) return false
        val maxStack = ItemData.maxStackSize(stack).coerceAtLeast(1)
        var remaining = stack.count
        var taken = 0

        if (maxStack > 1) {
            for (i in slots.indices) {
                val existing = slots[i] ?: continue
                if (!ItemData.sameItemAndComponents(existing, stack)) continue
                val space = maxStack - existing.count
                if (space <= 0) continue
                val add = minOf(space, remaining)
                slots[i] = existing.with(count = existing.count + add)
                remaining -= add
                taken += add
                if (remaining <= 0) return true
            }
        }

        for (i in slots.indices) {
            if (slots[i] != null) continue
            val add = minOf(maxStack, remaining)
            slots[i] = stack.with(count = add)
            remaining -= add
            taken += add
            if (remaining <= 0) return true
        }

        return taken > 0 || infiniteMaterials
    }
}

/** Adapter over [PlayerInventory] matching vanilla insertion order (hotbar 36..44, then main 9..35). */
class PlayerInventoryOps(private val inventory: PlayerInventory) : LocalInventoryOps {

    private fun storageIndices(): IntArray {
        val result = IntArray(36)
        for (i in 0 until 9) result[i] = PlayerInventory.HOTBAR_OFFSET + i
        for (i in 0 until 27) result[9 + i] = PlayerInventory.MAIN_SLOTS_START + i
        return result
    }

    override fun containsSameItemAndComponents(stack: ItemStack): Boolean {
        for (slot in storageIndices()) {
            val existing = inventory.items[slot] ?: continue
            if (ItemData.sameItemAndComponents(existing, stack)) return true
        }
        val offhand = inventory.items[PlayerInventory.OFFHAND_SLOT]
        if (offhand != null && ItemData.sameItemAndComponents(offhand, stack)) return true
        return false
    }

    override fun insert(stack: ItemStack?, infiniteMaterials: Boolean): Boolean {
        if (stack == null || stack.count <= 0) return false
        val maxStack = ItemData.maxStackSize(stack).coerceAtLeast(1)
        val indices = storageIndices()
        var remaining = stack.count
        var taken = 0

        if (maxStack > 1) {
            for (slot in indices) {
                val existing = inventory.items[slot] ?: continue
                if (!ItemData.sameItemAndComponents(existing, stack)) continue
                val space = maxStack - existing.count
                if (space <= 0) continue
                val add = minOf(space, remaining)
                inventory.items[slot] = existing.with(count = existing.count + add)
                remaining -= add
                taken += add
                if (remaining <= 0) return true
            }
        }

        for (slot in indices) {
            if (inventory.items[slot] != null) continue
            val add = minOf(maxStack, remaining)
            inventory.items[slot] = stack.with(count = add)
            remaining -= add
            taken += add
            if (remaining <= 0) return true
        }

        return taken > 0 || infiniteMaterials
    }
}
