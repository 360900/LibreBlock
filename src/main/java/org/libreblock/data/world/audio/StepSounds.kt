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
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.sound.BlockSoundSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.physics.parts.climbing.ClimbingPhysics
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

/** Step, wading, swim and chime logic of one simulated entity. */
class StepSounds(
    val entity: Entity,
    private val physicsProvider: () -> EntityPhysics<*>,
    private val sink: (BlockSoundSet.BlockSound) -> Unit,
) {
    constructor(player: LocalPlayerEntity) : this(
        player,
        { player.physics() },
        { sound -> player.localSound(sound.sound, player.physics.position, sound.volume, sound.pitch, SoundCategories.PLAYER) },
    )

    var distance = 0.0f
    var threshold = 1.0f
    var chimeTick = 0
    var chimeIntensity = 0.0f
    private val physics get() = physicsProvider()
    private val session get() = entity.session
    private val player get() = entity as? LocalPlayerEntity
    private val crouching get() = (physics as? LocalPlayerPhysics)?.crouching ?: entity.isSneaking
    private val strider get() = entity.type.identifier == STRIDER

    /** Step check of one move with its resolved [movement]. */
    fun move(movement: Vec3d) {
        val local = player
        if (local != null && (local.attachment.vehicle != null || local.abilities.flying || physics.onGround && local.isSneaking)) return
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
            advance()
        } else if (physics.inWater) {
            advance()
            swim()
        }
    }

    private fun advance() {
        threshold = if (strider) distance + STRIDER_ADVANCE else floor(distance) + 1.0f
    }

    private fun climbable(state: BlockState?) = state != null && (state.isIn(session.tags, ClimbingPhysics.TAG) || state.block.identifier == POWDER_SNOW)

    private fun qualifies(state: BlockState?, vertical: Double): Boolean {
        if (isAir(state) || physics.isSwimming) return false
        return physics.onGround || climbable(state) || crouching && vertical == 0.0
    }

    private fun wading(): Boolean {
        for (entry in physics.submersion.heights.object2DoubleEntrySet()) {
            if (entry.doubleValue > 0.0 && session.tags.isIn(MinecraftTagTypes.FLUID, SWIMMABLE, entry.key)) return true
        }
        return false
    }

    private fun play(sound: BlockSoundSet.BlockSound?) {
        if (sound != null) sink(sound)
    }

    private fun set(state: BlockState) = BlockSoundSet.of(session.registries, state)

    /** Step sounds for the sound block [state] at [position]. */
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
        val tick = entity.age
        if (tick < chimeTick + CHIME_SPACING) return
        chimeIntensity *= 0.997.pow(tick - chimeTick).toFloat()
        chimeIntensity = minOf(1.0f, chimeIntensity + 0.07f)
        val u = entity.random.nextFloat()
        play(BlockSoundSet.BlockSound(CHIME, 0.1f + chimeIntensity * 1.2f, 0.5f + chimeIntensity * u * 1.2f))
        chimeTick = tick
    }

    /** Swim sound from the velocity at this moment. */
    fun swim() {
        val random = entity.random
        val pitch = 1.0f + (random.nextFloat() - random.nextFloat()) * 0.4f
        play(BlockSoundSet.BlockSound(SWIM, swimVolume(physics.velocity.unsafe), pitch))
    }

    companion object {
        val SWIM = minecraft("entity.player.swim")
        val CHIME = minecraft("block.amethyst_block.chime")
        val INSIDE = minecraft("inside_step_sound_blocks")
        val COMBINATION = minecraft("combination_step_sound_blocks")
        val CRYSTAL = minecraft("crystal_sound_blocks")
        val SWIMMABLE = minecraft("swimmable")
        private val STRIDER = minecraft("strider")
        private val POWDER_SNOW = minecraft("powder_snow")
        private const val SCALE = 0.6f.toDouble()
        private const val HORIZONTAL = 0.2f.toDouble()
        private const val CHIME_SPACING = 20
        private const val STRIDER_ADVANCE = 0.6f

        fun isAir(state: BlockState?) = state.isAir()

        fun swimVolume(velocity: Vec3d) = minOf(1.0f, sqrt(velocity.x * velocity.x * HORIZONTAL + velocity.y * velocity.y + velocity.z * velocity.z * HORIZONTAL).toFloat() * 0.35f)
    }
}
