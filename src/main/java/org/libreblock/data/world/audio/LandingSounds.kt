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

package org.libreblock.data.world.audio

import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Thicknesses
import org.libreblock.data.registries.blocks.properties.VerticalDirections
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.tags.entity.MinecraftEntityTags.isIn
import kotlin.math.floor

/** Landing sounds of the local player, from the fall damage the client computes itself (sound/step-fall E). */
object LandingSounds {
    val SMALL_FALL = minecraft("entity.player.small_fall")
    val BIG_FALL = minecraft("entity.player.big_fall")
    val SLIDE = minecraft("block.honey_block.slide")
    private val FALL_DAMAGE_IMMUNE = minecraft("fall_damage_immune")
    private val SLIME_BLOCK = minecraft("slime_block")
    private val HAY_BLOCK = minecraft("hay_block")
    private val HONEY_BLOCK = minecraft("honey_block")
    private val POWDER_SNOW = minecraft("powder_snow")
    private val POINTED = setOf(minecraft("pointed_dripstone"), minecraft("icicle"))
    private const val PROBE = 0.2f

    private fun LocalPlayerEntity.sound(sound: ResourceLocation, volume: Float = 1.0f, pitch: Float = 1.0f) = localSound(sound, physics.position, volume, pitch, SoundCategories.PLAYER)

    private fun LocalPlayerEntity.fall(state: BlockState) {
        val sound = BlockSoundSet.of(session.registries, state).fall() ?: return
        sound(sound.sound, sound.volume, sound.pitch)
    }

    /** Distance and damage modifier the landing handler of [state] hands to the damage check, null when it runs none (sound/step-fall 15). */
    fun handler(state: BlockState?, distance: Double): Pair<Double, Double>? = when (state?.block?.identifier) {
        SLIME_BLOCK, POWDER_SNOW -> null
        HAY_BLOCK, HONEY_BLOCK -> distance to 0.2
        else -> if (tip(state)) distance + 2.5 to 2.0 else distance * (1.0f - (state?.block?.base?.fallReduction ?: 0.0f)) to 1.0
    }

    private fun tip(state: BlockState?): Boolean {
        if (state == null || state.block.identifier !in POINTED) return false
        return state.getOrNull(BlockProperties.VERTICAL_DIRECTION) == VerticalDirections.UP && state.getOrNull(BlockProperties.DRIPSTONE_THICKNESS) == Thicknesses.TIP
    }

    /** Fall damage of [entity] with the attributes the client knows (sound/step-fall 16). */
    fun damage(entity: LivingEntity, distance: Double, modifier: Double): Int {
        if (entity.isIn(FALL_DAMAGE_IMMUNE)) return 0
        return floor((distance + 1.0E-6 - entity.attributes[MinecraftAttributes.SAFE_FALL_DISTANCE]) * modifier * entity.attributes[MinecraftAttributes.FALL_DAMAGE_MULTIPLIER]).toInt()
    }

    /** Damage check of the local player; true when it yields damage (sound/step-fall 16). */
    private fun check(player: LocalPlayerEntity, distance: Double, modifier: Double): Boolean {
        if (player.abilities.allowFly) return false
        val damage = damage(player, distance, modifier)
        if (damage <= 0) return false
        if (player.isSilent) return true
        player.sound(if (damage > 4) BIG_FALL else SMALL_FALL)
        val position = player.physics.position
        val below = player.session.world[BlockPosition(position.x.floor, (position.y - PROBE).floor.clampY(), position.z.floor)]
        if (below != null && !StepSounds.isAir(below)) player.fall(below)
        return true
    }

    /** Landing of the local player on the fall-effects block [state] with the fall [distance] (sound/step-fall 14 and 15). */
    fun player(player: LocalPlayerEntity, state: BlockState?, distance: Double) {
        val block = state?.block?.identifier
        if (block == POWDER_SNOW) {
            if (distance >= 4.0 && !player.isSilent) player.sound(if (distance < 7.0) SMALL_FALL else BIG_FALL)
            return
        }
        if (block == HONEY_BLOCK && !player.isSilent) player.sound(SLIDE)
        val (fall, modifier) = handler(state, distance) ?: return
        if (check(player, fall, modifier) && block == HONEY_BLOCK) player.fall(state!!)
    }

    /** Landing of a [vehicle] the local player controls: its own sounds are silent, its type decides whether the player's damage check runs (sound/step-fall 18). */
    fun vehicle(vehicle: LivingEntity, state: BlockState?, distance: Double) {
        val player = vehicle.attachment.passengers.firstOrNull { it is LocalPlayerEntity } as LocalPlayerEntity? ?: return
        val (fall, modifier) = handler(state, distance) ?: return
        val passes = when (vehicle) {
            is Llama -> damage(vehicle, fall, modifier) > 0 && fall >= 6.0
            is AbstractHorse -> damage(vehicle, fall, modifier) > 0
            is HappyGhast -> false
            is Strider -> vehicle.physics.submersion[LavaFluid] <= 0.0 && !vehicle.isIn(FALL_DAMAGE_IMMUNE)
            else -> !vehicle.isIn(FALL_DAMAGE_IMMUNE)
        }
        if (passes) check(player, fall, modifier)
    }
}
