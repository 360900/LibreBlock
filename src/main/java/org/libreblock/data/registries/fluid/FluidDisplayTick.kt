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

package org.libreblock.data.registries.fluid

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.aabb.AABBList
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** Client fluid display ticks, see spec `fluid/client-rendering` rules 31 to 34. */
object FluidDisplayTick {
    val IMPERMEABLE = minecraft("impermeable")
    val UNDERWATER = minecraft("underwater")
    val LAVA = minecraft("lava")
    val DRIPPING_WATER = minecraft("dripping_water")
    val DRIPPING_LAVA = minecraft("dripping_lava")
    val CURRENT_DOWN = minecraft("current_down")
    val BUBBLE_COLUMN_UP = minecraft("bubble_column_up")
    val WATER_AMBIENT = minecraft("block.water.ambient")
    val LAVA_POP = minecraft("block.lava.pop")
    val LAVA_AMBIENT = minecraft("block.lava.ambient")
    val WHIRLPOOL_AMBIENT = minecraft("block.bubble_column.whirlpool_ambient")
    val UPWARDS_AMBIENT = minecraft("block.bubble_column.upwards_ambient")
    private val AIR = setOf(minecraft("air"), minecraft("cave_air"), minecraft("void_air"))

    interface Effects {
        fun particle(type: ResourceLocation, position: Vec3d, velocity: Vec3d = Vec3d.EMPTY, options: Map<String, Any>? = null, alwaysVisible: Boolean = false)
        fun sound(sound: ResourceLocation, position: Vec3d, category: SoundCategories, volume: Float, pitch: Float)
    }

    class SessionEffects(private val session: PlaySession) : Effects {
        override fun particle(type: ResourceLocation, position: Vec3d, velocity: Vec3d, options: Map<String, Any>?, alwaysVisible: Boolean) {
            val particle = LevelEventHandler.type(session, type) ?: return
            LevelEventHandler.insert(session, particle, position, MVec3d(velocity), options?.let { CodecParticleData(particle, it) } ?: particle.default(), alwaysVisible)
        }

        override fun sound(sound: ResourceLocation, position: Vec3d, category: SoundCategories, volume: Float, pitch: Float) {
            val seed = session.world.random.nextLong()
            session.world.audio?.playLevel(sound, position, category, volume, pitch, SoundAttenuation.LINEAR, 0, seed)
        }
    }

    /** The water or lava emitter (rules 31 and 32), drawing from the per-tick [random]. */
    fun fluid(content: FluidContent, blocks: FluidFlow.Blocks, position: BlockPosition, random: Random, effects: Effects) {
        val x = position.x.toDouble()
        val y = position.y.toDouble()
        val z = position.z.toDouble()
        when (content.kind) {
            FluidKind.WATER -> if (!content.source && !content.falling) {
                if (random.nextInt(64) == 0) effects.sound(WATER_AMBIENT, Vec3d(x + 0.5, y + 0.5, z + 0.5), SoundCategories.AMBIENT, 0.75f + 0.25f * random.nextFloat(), 0.5f + random.nextFloat())
            } else if (random.nextInt(10) == 0) {
                effects.particle(UNDERWATER, Vec3d(x + random.nextDouble(), y + random.nextDouble(), z + random.nextDouble()))
            }

            FluidKind.LAVA -> {
                val above = blocks[0, 1, 0]
                if (above != null && (above.block.identifier !in AIR || BlockStateFlags.FULL_OPAQUE in above.flags)) return
                if (random.nextInt(100) == 0) {
                    val pop = Vec3d(x + random.nextDouble(), y + 1.0, z + random.nextDouble())
                    effects.particle(LAVA, pop)
                    effects.sound(LAVA_POP, pop, SoundCategories.AMBIENT, 0.2f + 0.2f * random.nextFloat(), 0.9f + 0.15f * random.nextFloat())
                }
                if (random.nextInt(200) == 0) effects.sound(LAVA_AMBIENT, Vec3d(x, y, z), SoundCategories.AMBIENT, 0.2f + 0.2f * random.nextFloat(), 0.9f + 0.15f * random.nextFloat())
            }

            FluidKind.NONE, FluidKind.OTHER -> Unit
        }
    }

    /** The drip check (rule 33), drawing from the [shared] source. */
    fun drip(state: BlockState, content: FluidContent, blocks: FluidFlow.Blocks, position: BlockPosition, shared: Random, impermeable: (BlockState) -> Boolean, effects: Effects) {
        if (shared.nextInt(10) != 0) return
        val particle = when (content.kind) {
            FluidKind.WATER -> DRIPPING_WATER
            FluidKind.LAVA -> DRIPPING_LAVA
            FluidKind.NONE, FluidKind.OTHER -> return
        }
        val below = blocks[0, -1, 0]
        if (!below.fluidContent.empty) return
        val x = position.x.toDouble()
        val y = position.y - 1.0
        val z = position.z.toDouble()
        val shape = collision(below)
        if (shape == null || shape.max.y < 1.0) {
            if (state.stateFlags?.isFaceSturdy(Directions.DOWN) != true) return
            effects.particle(particle, Vec3d(lerp(shared.nextDouble(), x, x + 1.0), y + 0.95, lerp(shared.nextDouble(), z, z + 1.0)))
            return
        }
        if (impermeable(below!!)) return
        if (shape.min.y > 0.0) {
            effects.particle(particle, Vec3d(lerp(shared.nextDouble(), x + shape.min.x, x + shape.max.x), y + shape.min.y - 0.05, lerp(shared.nextDouble(), z + shape.min.z, z + shape.max.z)))
            return
        }
        val second = blocks[0, -2, 0]
        if ((collision(second)?.max?.y ?: Double.NEGATIVE_INFINITY) >= 1.0 || !second.fluidContent.empty) return
        effects.particle(particle, Vec3d(lerp(shared.nextDouble(), x + shape.min.x, x + shape.max.x), y - 0.05, lerp(shared.nextDouble(), z + shape.min.z, z + shape.max.z)))
    }

    /** The bubble column block emitter (rule 34), drawing from the per-tick [random]. */
    fun bubbleColumn(drag: Boolean, position: BlockPosition, random: Random, effects: Effects) {
        val x = position.x.toDouble()
        val y = position.y.toDouble()
        val z = position.z.toDouble()
        val sound = if (drag) {
            effects.particle(CURRENT_DOWN, Vec3d(x + 0.5, y + 0.8, z), options = mapOf("radius" to 0.5f), alwaysVisible = true)
            WHIRLPOOL_AMBIENT
        } else {
            val velocity = Vec3d(0.0, 0.04, 0.0)
            val options = mapOf("pop_chance" to 0.5f)
            effects.particle(BUBBLE_COLUMN_UP, Vec3d(x + 0.5, y, z + 0.5), velocity, options, true)
            effects.particle(BUBBLE_COLUMN_UP, Vec3d(x + random.nextFloat(), y + random.nextFloat(), z + random.nextFloat()), velocity, options, true)
            UPWARDS_AMBIENT
        }
        if (random.nextInt(200) == 0) effects.sound(sound, Vec3d(x, y, z), SoundCategories.BLOCK, 0.2f + 0.2f * random.nextFloat(), 0.9f + 0.15f * random.nextFloat())
    }

    private fun lerp(delta: Double, start: Double, end: Double) = start + delta * (end - start)

    private fun collision(state: BlockState?): AABB? {
        if (state == null) return null
        val shape = state.stateFlags?.collision ?: return if (BlockStateFlags.FULL_COLLISION in state.flags) AABB.BLOCK else null
        val boxes = when (shape) {
            is AABB -> listOf(shape)
            is AABBList -> shape.aabbs.toList()
            else -> return null
        }
        if (boxes.isEmpty()) return null
        return AABB(boxes.minOf { it.min.x }, boxes.minOf { it.min.y }, boxes.minOf { it.min.z }, boxes.maxOf { it.max.x }, boxes.maxOf { it.max.y }, boxes.maxOf { it.max.z })
    }
}
