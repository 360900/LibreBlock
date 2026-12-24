/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.types.fluid.water.BubbleColumnBlock
import org.libreblock.data.registries.blocks.types.fluid.water.BubbleColumnBlock.Companion.hasDrag
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.util.math.LegacyRandom
import java.util.*
import kotlin.math.floor
import kotlin.math.sqrt

/** Sound state of one local player object: underwater, riding, elytra and the ambient handlers (sound/engine 6.5, 6.9 to 6.12 and section 8). */
class PlayerSounds(val player: LocalPlayerEntity) {
    /** Set when the player object is replaced or removed, which stops its underwater sounds and elytra. */
    @Volatile
    var removed = false
        get() = field || player.removed

    var ridingCounter = 0
        private set
    var wasFallFlying = false
    private var firstBubbleTick = true
    private var inBubbleColumn = false
    private var loop: ResourceLocation? = null
    private val loops: MutableMap<ResourceLocation, BiomeLoopSound> = LinkedHashMap()
    var moodiness = 0.0f
    val steps = StepSounds(player)
    private val world get() = player.session.world
    private val spectator get() = player.gamemode == Gamemodes.SPECTATOR

    fun startRiding(vehicle: Entity) {
        val counter = ++ridingCounter
        for (sound in RidingSound.create(player, vehicle, counter) { ridingCounter }) world.audio?.play(sound)
    }

    /** Shared flags of the local player changed, from the server or locally (sound/engine 6.9). */
    fun flagsChanged(wasFlying: Boolean) {
        if (player.isFlyingWithElytra && !wasFlying && !wasFallFlying) world.audio?.play(ElytraSound(player, this))
    }

    /** The underwater flag changed (sound/engine 6.10). */
    fun underwater(underwater: Boolean) {
        if (spectator) return
        val position = player.physics.position
        val seed = world.random.nextLong()
        world.audio?.playLevel(if (underwater) ENTER else EXIT, position, SoundCategories.AMBIENT, 1.0f, 1.0f, seed = seed)
        if (underwater) world.audio?.play(UnderwaterLoopSound(player, this))
    }

    fun tick() {
        additions()
        bubbleColumn()
        biome()
    }

    private fun additions() {
        if (!player.underWater) return
        val sound = addition(world.random.nextFloat()) ?: return
        world.audio?.play(UnderwaterAdditionSound(sound, player, this))
    }

    private fun bubbleColumn() = tickBubbleColumn(player.physics.aabb)

    fun tickBubbleColumn(aabb: AABB? = player.physics.aabb) {
        if (aabb == null) return
        val dimension = world.dimension
        val found = findBubbleColumn(aabb, dimension.minY, dimension.maxY) { x, y, z -> world[BlockPosition(x, y, z)]?.takeIf { it.block is BubbleColumnBlock } }
        if (found != null && !inBubbleColumn && !firstBubbleTick && !spectator) {
            val seed = world.random.nextLong()
            world.audio?.playLevel(if (found.hasDrag()) WHIRLPOOL else UPWARDS, player.physics.position, SoundCategories.PLAYER, 1.0f, 1.0f, seed = seed)
        }
        inBubbleColumn = found != null
        firstBubbleTick = false
    }

    private fun biome() {
        loops.values.removeIf { it.stopped }
        val position = player.physics.position
        val ambient = world.environment.evaluate(EnvironmentAttributes.AMBIENT_SOUNDS, position)
        if (ambient.loop != loop) {
            loop = ambient.loop
            for (sound in loops.values) sound.fadeOut()
            ambient.loop?.let { loops.getOrPut(it) { BiomeLoopSound(it).also { sound -> world.audio?.play(sound) } }.fadeIn() }
        }
        for (addition in ambient.additions) {
            if (double(world.random) < addition.chance) world.audio?.play(SoundInstance.ambient(addition.sound))
        }
        val mood = ambient.mood ?: return
        val span = 2 * mood.extent + 1
        val eye = Vec3d(position.x, player.physics.eyeY, position.z)
        val sample = BlockPosition(
            floor(position.x + world.random.nextInt(span) - mood.extent).toInt().clampX(),
            floor(eye.y + world.random.nextInt(span) - mood.extent).toInt().clampY(),
            floor(position.z + world.random.nextInt(span) - mood.extent).toInt().clampZ(),
        )
        val light = world.getLight(sample)
        moodiness = mood(moodiness, light.sky, light.block, mood.delay)
        if (moodiness >= 1.0f) {
            world.audio?.play(SoundInstance.mood(mood.sound, world.random, moodPosition(eye, sample, mood.offset)))
            moodiness = 0.0f
        } else {
            moodiness = maxOf(moodiness, 0.0f)
        }
    }

    companion object {
        val ENTER = minecraft("ambient.underwater.enter")
        val EXIT = minecraft("ambient.underwater.exit")
        val WHIRLPOOL = minecraft("block.bubble_column.whirlpool_inside")
        val UPWARDS = minecraft("block.bubble_column.upwards_inside")
        private val ULTRA_RARE = minecraft("ambient.underwater.loop.additions.ultra_rare")
        private val RARE = minecraft("ambient.underwater.loop.additions.rare")
        private val ADDITIONS = minecraft("ambient.underwater.loop.additions")
        private const val SHRINK = 0.4f

        /** Double-precision uniform of particles rule 17 from a 53-bit draw. */
        fun double(random: Random) = LegacyRandom.double((random.nextDouble() * (1L shl 53)).toLong())

        /** Underwater addition for a draw u (sound/engine 8.1). */
        fun addition(u: Float) = when {
            u < 0.0001f -> ULTRA_RARE
            u < 0.001f -> RARE
            u < 0.01f -> ADDITIONS
            else -> null
        }

        /** Moodiness step before the threshold check (sound/engine 8.4). */
        fun mood(moodiness: Float, sky: Int, block: Int, delay: Int) = if (sky > 0) moodiness - sky / 15.0f * 0.001f else moodiness - (block - 1) / delay.toFloat()

        fun moodPosition(eye: Vec3d, sample: BlockPosition, offset: Double): Vec3d {
            val dx = sample.x + 0.5 - eye.x
            val dy = sample.y + 0.5 - eye.y
            val dz = sample.z + 0.5 - eye.z
            val length = sqrt(dx * dx + dy * dy + dz * dz)
            val scale = (length + offset) / length
            return Vec3d(eye.x + dx * scale, eye.y + dy * scale, eye.z + dz * scale)
        }

        /** First bubble column in the shrunk player box, x fastest, then y, then z (sound/engine 8.2). */
        fun <T> findBubbleColumn(aabb: AABB, minY: Int, maxY: Int, lookup: (Int, Int, Int) -> T?): T? {
            val bottom = aabb.min.y + SHRINK.toDouble()
            val top = aabb.max.y - SHRINK.toDouble()
            val x0 = floor(minOf(aabb.min.x + 1.0E-6, aabb.max.x - 1.0E-6)).toInt()
            val x1 = floor(maxOf(aabb.min.x + 1.0E-6, aabb.max.x - 1.0E-6)).toInt()
            val y0 = floor(minOf(minOf(bottom, top) + 1.0E-6, maxOf(bottom, top) - 1.0E-6)).toInt()
            val y1 = floor(maxOf(minOf(bottom, top) + 1.0E-6, maxOf(bottom, top) - 1.0E-6)).toInt()
            val z0 = floor(minOf(aabb.min.z + 1.0E-6, aabb.max.z - 1.0E-6)).toInt()
            val z1 = floor(maxOf(aabb.min.z + 1.0E-6, aabb.max.z - 1.0E-6)).toInt()
            if (y1 < minY || y0 > maxY) return null
            for (z in z0..z1) for (y in y0..y1) for (x in x0..x1) lookup(x, y, z)?.let { return it }
            return null
        }
    }
}

/** Underwater loop (sound/engine 6.10). */
class UnderwaterLoopSound(val player: LocalPlayerEntity, val owner: PlayerSounds) : TickableSoundInstance(LOOP, SoundCategories.AMBIENT, looping = true, relative = true) {
    var fade = 0

    override fun tick() {
        if (owner.removed || fade < 0) return stop()
        fade = fade(fade, player.underWater)
        volume = (fade / 40.0f).coerceIn(0.0f, 1.0f)
    }

    companion object {
        fun fade(fade: Int, underwater: Boolean) = minOf(fade + if (underwater) 1 else -2, 40)

        val LOOP = minecraft("ambient.underwater.loop")
    }
}

/** Underwater addition (sound/engine 6.11). */
class UnderwaterAdditionSound(sound: ResourceLocation, val player: LocalPlayerEntity, val owner: PlayerSounds) : TickableSoundInstance(sound, SoundCategories.AMBIENT, relative = true) {
    override fun tick() {
        if (owner.removed || !player.underWater) stop()
    }
}

/** Biome ambience loop with its fade (sound/engine 6.12). */
class BiomeLoopSound(sound: ResourceLocation) : TickableSoundInstance(sound, SoundCategories.AMBIENT, looping = true, relative = true) {
    var fade = 0
    private var direction = 0

    fun fadeIn() {
        fade = maxOf(0, fade)
        direction = 1
    }

    fun fadeOut() {
        fade = minOf(fade, 40)
        direction = -1
    }

    override fun tick() {
        if (fade < 0) stop()
        fade += direction
        volume = (fade / 40.0f).coerceIn(0.0f, 1.0f)
    }
}

/** End flash thunder, kept 10 blocks from the camera along the flash direction (sound/engine 6.13, rendering/sky rule 16). */
class EndFlashSound(private val direction: Vec3d, random: Random, private val camera: () -> Vec3d?) : TickableSoundInstance(SOUND, SoundCategories.WEATHER, random, attenuation = SoundAttenuation.NONE) {
    override fun tick() {
        val camera = camera() ?: return
        setPosition(camera.x + direction.x * 10.0, camera.y + direction.y * 10.0, camera.z + direction.z * 10.0)
    }

    companion object {
        val SOUND = minecraft("weather.end_flash")
    }
}
