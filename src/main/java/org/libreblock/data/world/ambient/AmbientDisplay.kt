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

package org.libreblock.data.world.ambient

import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.ParticleDataFactories
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.ParticleRandom
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

/** Client display ticks around the local player (world/ambient, rules 5 to 11). */
object AmbientDisplay {
    const val ITERATIONS = 667
    private val WATER_AMBIENT = minecraft("block.water.ambient")
    private val LAVA_POP = minecraft("block.lava.pop")
    private val LAVA_AMBIENT = minecraft("block.lava.ambient")
    private val MARKER_ITEMS = setOf(minecraft("barrier"), minecraft("light"))

    fun tick(session: PlaySession) {
        val world = session.world
        if (!world.runsNormally) return
        val origin = session.player.physics.positionInfo.position
        val height = session.player.physics.position.y.floor
        val random = ParticleRandom()
        val particles = AmbientParticles(world.environment.input())
        val marker = marker(session)
        for (i in 0 until ITERATIONS) {
            visit(session, origin, height, 16, random, particles, marker)
            visit(session, origin, height, 32, random, particles, marker)
        }
    }

    /** The block the creative main hand marks this tick, tested once before the visits (other/gaps-11 statement 8). */
    fun marker(session: PlaySession): ResourceLocation? {
        val player = session.player
        if (player.localGamemode != Gamemodes.CREATIVE) return null
        return player.equipment[EquipmentSlots.MAIN_HAND]?.item?.identifier?.takeIf { it in MARKER_ITEMS }
    }

    private fun visit(session: PlaySession, origin: BlockPosition, height: Int, radius: Int, random: Random, particles: AmbientParticles, marker: ResourceLocation?) {
        val shared = session.world.random
        val x = origin.x + shared.nextInt(radius) - shared.nextInt(radius)
        val y = height + shared.nextInt(radius) - shared.nextInt(radius)
        val z = origin.z + shared.nextInt(radius) - shared.nextInt(radius)
        if (y < BlockPosition.MIN_Y || y > BlockPosition.MAX_Y) return outside(session, x, y, z, random, particles)
        visit(session, BlockPosition(x, y, z), random, particles, marker)
    }

    /** A visit at a height no position holds: there are no blocks, only the biome's particles. */
    private fun outside(session: PlaySession, x: Int, y: Int, z: Int, random: Random, particles: AmbientParticles) {
        val position = BlockPosition(x, y.coerceIn(BlockPosition.MIN_Y, BlockPosition.MAX_Y), z)
        if (particles[position].isNotEmpty()) ambientParticles(AmbientEmit(session, position, null, random), particles, y.toDouble())
    }

    fun visit(session: PlaySession, position: BlockPosition, random: Random, input: EnvironmentInput = session.world.environment.input(), marker: ResourceLocation? = marker(session)) =
        visit(session, position, random, AmbientParticles(input), marker)

    private fun visit(session: PlaySession, position: BlockPosition, random: Random, particles: AmbientParticles, marker: ResourceLocation?) {
        val state = AmbientEmit.state(session, position)
        val fluid = AmbientEmit.fluid(state)
        val ambient = (state == null || !AmbientEmit.fullCollision(state)) && particles[position].isNotEmpty()
        if (!ambient && fluid.empty && (state == null || (marker == null && !BlockEmitters.emits(state)))) return // most visits
        val emit = AmbientEmit(session, position, state, random)
        if (state != null) BlockEmitters.emit(emit)
        if (!fluid.empty) {
            fluid(emit, fluid)
            drip(emit, fluid)
        }
        if (marker != null && emit.state?.block?.identifier == marker) emit.particle(minecraft("block_marker"), emit.cx, emit.cy, emit.cz, data = { BlockParticleData(emit.state, it) })
        if (ambient) ambientParticles(emit, particles)
    }

    private fun fluid(emit: AmbientEmit, fluid: FluidContent) = with(emit) {
        when (fluid.kind) {
            FluidKind.WATER -> if (!fluid.source && !fluid.falling) {
                if (random.nextInt(64) == 0) sound(WATER_AMBIENT, cx, cy, cz, 0.75f + 0.25f * random.nextFloat(), 0.5f + random.nextFloat(), SoundCategories.AMBIENT)
            } else if (random.nextInt(10) == 0) {
                particle(minecraft("underwater"), x + random.nextDouble(), y + random.nextDouble(), z + random.nextDouble())
            }

            FluidKind.LAVA -> {
                val above = neighbour(0, 1, 0)
                if (!above.isAir() || AmbientEmit.solidRender(above)) return
                if (random.nextInt(100) == 0) {
                    val px = x + random.nextDouble()
                    val pz = z + random.nextDouble()
                    particle(minecraft("lava"), px, y + 1.0, pz)
                    sound(LAVA_POP, px, y + 1.0, pz, 0.2f + random.nextFloat() * 0.2f, 0.9f + random.nextFloat() * 0.15f, SoundCategories.AMBIENT)
                }
                if (random.nextInt(200) == 0) sound(LAVA_AMBIENT, x, y, z, 0.2f + random.nextFloat() * 0.2f, 0.9f + random.nextFloat() * 0.15f, SoundCategories.AMBIENT)
            }

            FluidKind.NONE, FluidKind.OTHER -> Unit
        }
    }

    private fun drip(emit: AmbientEmit, fluid: FluidContent) = with(emit) {
        val shared = this.shared
        if (shared.nextInt(10) != 0) return
        val particle = if (fluid.kind == FluidKind.LAVA) minecraft("dripping_lava") else minecraft("dripping_water")
        val belowPosition = position.plusY(-1)
        val below = AmbientEmit.state(session, belowPosition)
        if (!AmbientEmit.fluid(below).empty) return
        val boxes = AmbientEmit.collision(below, belowPosition)
        val top = AmbientEmit.top(boxes)
        val bx = belowPosition.x.toDouble()
        val by = belowPosition.y.toDouble()
        val bz = belowPosition.z.toDouble()
        if (top < 1.0) {
            if (!AmbientEmit.sturdy(session, state, position, 0)) return
            val px = lerp(shared.nextDouble(), bx, bx + 1.0)
            val pz = lerp(shared.nextDouble(), bz, bz + 1.0)
            particle(particle, px, by + 0.95, pz)
            return
        }
        if (AmbientEmit.inTag(session, below, IMPERMEABLE)) return
        val bottom = boxes.minOf { it.min.y }
        val py = if (bottom > 0.0) {
            by + bottom - 0.05
        } else {
            val underPosition = belowPosition.plusY(-1)
            val under = AmbientEmit.state(session, underPosition)
            if (AmbientEmit.top(AmbientEmit.collision(under, underPosition)) >= 1.0 || !AmbientEmit.fluid(under).empty) return
            by - 0.05
        }
        val px = lerp(shared.nextDouble(), bx + boxes.minOf { it.min.x }, bx + boxes.maxOf { it.max.x })
        val pz = lerp(shared.nextDouble(), bz + boxes.minOf { it.min.z }, bz + boxes.maxOf { it.max.z })
        particle(particle, px, py, pz)
    }

    fun lerp(t: Double, a: Double, b: Double) = a + t * (b - a)

    private fun ambientParticles(emit: AmbientEmit, particles: AmbientParticles, height: Double = emit.y) = with(emit) {
        for (entry in particles[position]) {
            if (shared.nextFloat() > entry.probability) continue
            particle(entry.particle, x + shared.nextDouble(), height + shared.nextDouble(), z + shared.nextDouble()) {
                ParticleDataFactories.fromOptions(session, it, entry.options)
            }
        }
    }

    val IMPERMEABLE = minecraft("impermeable")
}
