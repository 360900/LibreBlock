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

package org.libreblock.gui.rendering.chunk.mesher.fluid

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.registries.fluid.FluidFlow
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.NE
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.NW
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.SE
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtil.SW
import org.libreblock.util.math.ApproxMath
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.floor

/** Fluid quads of one block, see spec `fluid/client-rendering` rules 6 to 23. Positions are relative to the block, uvs are sprite fractions, both in vertex order. */
class FluidGeometry {
    private val corners = FloatArray(4)
    private val positions = FloatArray(4 * 3)
    private val uv = FloatArray(4 * 2)

    enum class Sprite { STILL, FLOWING, OVERLAY }

    fun interface Quads {
        fun quad(direction: Directions, sprite: Sprite, positions: FloatArray, uv: FloatArray, back: Boolean)
    }

    /** Meshes the fluid [content] of [state] at the section-relative block column ([x], [z]); returns false when no face is drawn. */
    fun mesh(state: BlockState, content: FluidContent, overlay: Boolean, blocks: FluidFlow.Blocks, x: Int, z: Int, flow: () -> Vec3d, quads: Quads): Boolean {
        val above = blocks[0, 1, 0]
        val below = blocks[0, -1, 0]
        val north = blocks[0, 0, -1]
        val east = blocks[1, 0, 0]
        val south = blocks[0, 0, 1]
        val west = blocks[-1, 0, 0]

        val up = !content.sameFluid(above.fluidContent)
        val down = !content.sameFluid(below.fluidContent) && !FluidCulling.selfOccludes(state, Directions.DOWN) && !FluidCulling.occludes(Directions.DOWN, FluidFlow.MAX_HEIGHT, below)
        val sides = booleanArrayOf(eligible(state, north, Directions.NORTH, content), eligible(state, south, Directions.SOUTH, content), eligible(state, west, Directions.WEST, content), eligible(state, east, Directions.EAST, content))
        if (!up && !down && !sides[0] && !sides[1] && !sides[2] && !sides[3]) return false

        val corners = this.corners
        FluidCornerHeightUtil.updateCornerHeights(blocks, content, corners)
        var drawn = false
        val emit = Quads { direction, sprite, positions, uv, back ->
            drawn = true
            quads.quad(direction, sprite, positions, uv, back)
        }

        if (up && !FluidCulling.occludes(Directions.UP, minOf(corners[NW], corners[SW], corners[SE], corners[NE]), above)) {
            for (index in corners.indices) corners[index] -= INSET
            top(flow(), blocks, content, emit)
        }

        val bottom = if (down) INSET else 0.0f
        if (down) {
            set(0.0f, bottom, 0.0f, 1.0f, bottom, 0.0f, 1.0f, bottom, 1.0f, 0.0f, bottom, 1.0f)
            setUV(0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f)
            emit.quad(Directions.DOWN, Sprite.STILL, positions, uv, false)
        }

        val near = (z + INSET) - z
        val far = ((z + 1.0f) - INSET) - z
        val left = (x + INSET) - x
        val right = ((x + 1.0f) - INSET) - x
        if (sides[0]) side(Directions.NORTH, north, overlay, corners[NW], corners[NE], emit) { a, b -> set(0.0f, a, near, 1.0f, b, near, 1.0f, bottom, near, 0.0f, bottom, near) }
        if (sides[1]) side(Directions.SOUTH, south, overlay, corners[SE], corners[SW], emit) { a, b -> set(1.0f, a, far, 0.0f, b, far, 0.0f, bottom, far, 1.0f, bottom, far) }
        if (sides[2]) side(Directions.WEST, west, overlay, corners[SW], corners[NW], emit) { a, b -> set(left, a, 1.0f, left, b, 0.0f, left, bottom, 0.0f, left, bottom, 1.0f) }
        if (sides[3]) side(Directions.EAST, east, overlay, corners[NE], corners[SE], emit) { a, b -> set(right, a, 0.0f, right, b, 1.0f, right, bottom, 1.0f, right, bottom, 0.0f) }

        return drawn
    }

    private fun eligible(state: BlockState, neighbour: BlockState?, direction: Directions, content: FluidContent) = !content.sameFluid(neighbour.fluidContent) && !FluidCulling.selfOccludes(state, direction)

    private inline fun side(direction: Directions, neighbour: BlockState?, overlay: Boolean, a: Float, b: Float, quads: Quads, positions: (Float, Float) -> Unit) {
        if (FluidCulling.occludes(direction, maxOf(a, b), neighbour)) return
        val sprite = if (overlay && FluidCulling.overlay(neighbour)) Sprite.OVERLAY else Sprite.FLOWING
        positions(a, b)
        sideUV(a, b, uv)
        quads.quad(direction, sprite, this.positions, uv, sprite != Sprite.OVERLAY)
    }

    private fun top(flow: Vec3d, blocks: FluidFlow.Blocks, content: FluidContent, quads: Quads) {
        set(0.0f, corners[NW], 0.0f, 0.0f, corners[SW], 1.0f, 1.0f, corners[SE], 1.0f, 1.0f, corners[NE], 0.0f)
        val sprite = if (flow.x == 0.0 && flow.z == 0.0) {
            setUV(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 1.0f, 0.0f)
            Sprite.STILL
        } else {
            topUV(flow.x, flow.z, uv)
            Sprite.FLOWING
        }
        var back = false
        for (dx in -1..1) for (dz in -1..1) {
            val state = blocks[dx, 1, dz]
            if (!content.sameFluid(state.fluidContent) && (state.isAir() || BlockStateFlags.FULL_OPAQUE !in state.flags)) back = true
        }
        quads.quad(Directions.UP, sprite, positions, uv, back)
    }

    private fun set(vararg values: Float) = values.copyInto(positions)
    private fun setUV(vararg values: Float) = values.copyInto(uv)

    companion object {
        const val INSET = 0.001f
        private val HALF_PI = (PI / 2.0).toFloat()

        /** Flowing sprite fractions of the top face for the flow ([x], [z]) (rule 21). */
        fun topUV(x: Double, z: Double, uv: FloatArray) {
            val angle = ApproxMath.atan2(z, x).toFloat() - HALF_PI
            val s = SineTable.sin(angle.toDouble()) * 0.25f
            val c = SineTable.cos(angle.toDouble()) * 0.25f
            uv[0] = 0.5f + (-c - s); uv[1] = 0.5f + (-c + s)
            uv[2] = 0.5f + (-c + s); uv[3] = 0.5f + (c + s)
            uv[4] = 0.5f + (c + s); uv[5] = 0.5f + (c - s)
            uv[6] = 0.5f + (c - s); uv[7] = 0.5f + (-c - s)
        }

        /** Sprite fractions of a side face with the top corner heights [a] and [b] (rule 23). */
        fun sideUV(a: Float, b: Float, uv: FloatArray) = floatArrayOf(0.0f, (1.0f - a) * 0.5f, 0.5f, (1.0f - b) * 0.5f, 0.5f, 0.5f, 0.0f, 0.5f).copyInto(uv)

        /** The brightness byte of a fluid face toward [direction] (rule 18). */
        fun brightness(light: CardinalLight, direction: Directions): Int {
            val shade = when (direction) {
                Directions.UP, Directions.DOWN -> light[direction]
                Directions.NORTH, Directions.SOUTH -> light.up * light.north
                Directions.WEST, Directions.EAST -> light.up * light.west
            }
            return floor(shade * 255.0f + 0.5f).toInt()
        }
    }
}
