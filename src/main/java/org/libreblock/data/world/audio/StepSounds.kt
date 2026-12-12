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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.parts.climbing.ClimbingPhysics
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/** Step, wading, swim and chime sounds of one local player object (sound/step-fall A to D). */
class StepSounds(val player: LocalPlayerEntity) {
    var distance = 0.0f
    var threshold = 1.0f
    var chimeTick = 0
    var chimeIntensity = 0.0f
    private val session get() = player.session

    /** Step check of one move with its resolved [movement] (sound/step-fall 2 to 8). */
    fun move(movement: Vec3d) {
        val physics = player.physics()
        if (player.attachment.vehicle != null || player.abilities.flying || physics.onGround && player.isSneaking) return
        val triggerPosition = physics.getOnPosition(EntityPhysics.SUPPORT_OFFSET)
        val trigger = session.world[triggerPosition]
        val length = if (climbable(trigger)) movement.length() else sqrt(movement.x * movement.x + movement.z * movement.z)
        distance += (length * SCALE).toFloat()
        if (isAir(trigger) || distance <= threshold) return

        val soundPosition = physics.getOnPosition(EntityPhysics.FALL_OFFSET)
        val sound = session.world[soundPosition]
        val stepped = qualifies(sound, movement.y)
        if (stepped) step(sound!!, soundPosition)
        if (stepped || triggerPosition != soundPosition && qualifies(trigger, movement.y)) {
            threshold = floor(distance) + 1.0f
        } else if (physics.inWater) {
            threshold = floor(distance) + 1.0f
            swim()
        }
    }

    private fun climbable(state: BlockState?) = state != null && (state.isIn(session.tags, ClimbingPhysics.TAG) || state.block.identifier == POWDER_SNOW)

    private fun qualifies(state: BlockState?, vertical: Double): Boolean {
        if (isAir(state) || player.isSwimming) return false
        val physics = player.physics()
        return physics.onGround || climbable(state) || physics.crouching && vertical == 0.0
    }

    private fun wading(): Boolean {
        for (entry in player.physics.submersion.heights.object2DoubleEntrySet()) {
            if (entry.doubleValue > 0.0 && session.tags.isIn(MinecraftTagTypes.FLUID, SWIMMABLE, entry.key)) return true
        }
        return false
    }

    private fun play(sound: BlockSoundSet.BlockSound?) {
        if (sound != null) player.localSound(sound.sound, player.physics.position, sound.volume, sound.pitch, SoundCategories.PLAYER)
    }

    private fun set(state: BlockState) = BlockSoundSet.of(session.registries, state)

    /** Step sounds for the sound block [state] at [position] (sound/step-fall 10 to 12). */
    private fun step(state: BlockState, position: BlockPosition) {
        val above = session.world[position + Directions.UP]
        when {
            wading() -> {
                swim()
                play(set(state).mutedStep())
            }

            above != null && above.isIn(session.tags, COMBINATION) -> {
                play(set(above).step())
                play(set(state).mutedStep())
            }

            above != null && above.isIn(session.tags, INSIDE) -> play(set(above).step())
            else -> play(set(state).step())
        }
        if (state.isIn(session.tags, CRYSTAL)) chime()
    }

    private fun chime() {
        val tick = player.age
        if (tick < chimeTick + CHIME_SPACING) return
        chimeIntensity *= 0.997.pow(tick - chimeTick).toFloat()
        chimeIntensity = minOf(1.0f, chimeIntensity + 0.07f)
        val u = player.random.nextFloat()
        player.localSound(CHIME, player.physics.position, 0.1f + chimeIntensity * 1.2f, 0.5f + chimeIntensity * u * 1.2f, SoundCategories.PLAYER)
        chimeTick = tick
    }

    /** Swim sound from the velocity at this moment (sound/step-fall 13). */
    fun swim() {
        val random = player.random
        player.localSound(SWIM, player.physics.position, swimVolume(player.physics.velocity.unsafe), 1.0f + (random.nextFloat() - random.nextFloat()) * 0.4f, SoundCategories.PLAYER)
    }

    companion object {
        val SWIM = minecraft("entity.player.swim")
        val CHIME = minecraft("block.amethyst_block.chime")
        val INSIDE = minecraft("inside_step_sound_blocks")
        val COMBINATION = minecraft("combination_step_sound_blocks")
        val CRYSTAL = minecraft("crystal_sound_blocks")
        val SWIMMABLE = minecraft("swimmable")
        private val POWDER_SNOW = minecraft("powder_snow")
        private const val SCALE = 0.6f.toDouble()
        private const val HORIZONTAL = 0.2f.toDouble()
        private const val CHIME_SPACING = 20

        fun isAir(state: BlockState?) = state == null || state.block.base.air

        fun swimVolume(velocity: Vec3d) = minOf(1.0f, sqrt(velocity.x * velocity.x * HORIZONTAL + velocity.y * velocity.y + velocity.z * velocity.z * HORIZONTAL).toFloat() * 0.35f)
    }
}
