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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.shapes.BlockShapes
import org.libreblock.data.registries.blocks.shapes.shapeProperties
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import kotlin.math.floor
import kotlin.math.min

/** rendering/entity-light-shadows part B: the shadow pieces of an entity, their alpha and quads. */
object EntityShadowPieces {
    const val MIN_LIGHT = 4
    const val WORLD_LIMIT = 30000000

    /** B5.1: the blocks with the invisible render shape. */
    val INVISIBLE = setOf("water", "lava", "bubble_column", "barrier", "light", "structure_void", "moving_piston", "end_portal", "end_gateway").map { minecraft(it) }.toSet()

    /** One piece: its cell, alpha and the bounds of the outline shape of the block below, in block-local coordinates. */
    class Piece(val x: Int, val y: Int, val z: Int, val alpha: Float, val bounds: AABB) {
        /** B9: the alpha byte of the vertex colour. */
        val alphaByte get() = floor(alpha * 255.0f).toInt()
    }

    /** B5.2: the cell light, 15 outside the horizontal world limits, else the block level and the darkened sky level. */
    fun cellLight(x: Int, z: Int, light: LightLevel, darkening: Int, skyLight: Boolean): Int {
        if (x !in -WORLD_LIMIT until WORLD_LIMIT || z !in -WORLD_LIMIT until WORLD_LIMIT) return LightLevel.MAX_LEVEL
        return if (skyLight) maxOf(light.block, light.sky - darkening) else light.block
    }

    /** B6: the brightness of [light] with the dimension's ambient light [ambient] (rendering/sky behavior 67). */
    fun brightness(light: Int, ambient: Float): Float {
        val v = light / 15.0f
        val c = v / (4.0f - 3.0f * v)
        return c + ambient * (1.0f - c)
    }

    /**
     * B1, B2, B4 to B6: the pieces of a shadow of [radius] and [strength] at the interpolated position (ex, ey, ez), [distance2] being the squared camera
     * distance to the entity's current position. [floor] gives the outline bounds of a block below that passes B5.1, B5.3 and B5.4, [light] the cell light.
     */
    fun pieces(ex: Double, ey: Double, ez: Double, distance2: Double, radius: Float, strength: Float, ambient: Float, floor: (BlockPosition) -> AABB?, light: (BlockPosition) -> Int): List<Piece> {
        val r = min(radius, EntityRenderLogic.MAX_SHADOW)
        if (!(r > 0.0f)) return emptyList()
        val s = EntityRenderLogic.shadowStrengthFactor(distance2, strength)
        if (!(s > 0.0f)) return emptyList()
        val depth = EntityRenderLogic.shadowSearchDepth(s, r)
        val pieces = ArrayList<Piece>()
        for (z in (ez - r).floor..(ez + r).floor) {
            for (x in (ex - r).floor..(ex + r).floor) {
                for (y in (ey - depth).floor..ey.floor) {
                    val bounds = floor(BlockPosition(x.clampX(), (y - 1).clampY(), z.clampZ())) ?: continue
                    val level = light(BlockPosition(x.clampX(), y.clampY(), z.clampZ()))
                    if (level < MIN_LIGHT) continue
                    pieces += Piece(x, y, z, EntityRenderLogic.shadowPieceAlpha(s, ey, y, brightness(level, ambient)), bounds)
                }
            }
        }
        return pieces
    }

    /** B5.1, B5.3 and B5.4 in [world]: the outline bounds of the block at [position], null when it takes no piece. */
    fun floor(world: World, position: BlockPosition): AABB? {
        val state = world[position] ?: return null
        if (state.isAir() || state.block.identifier in INVISIBLE || !BlockFlags.full(world, position, state)) return null
        val outline = BlockShapes[state.block.identifier]?.outline(state.shapeProperties(), position) ?: (state.block as? OutlinedBlock)?.getOutlineShape(state)
        return StateFlags.bounds(outline)
    }

    /** B5.2 in [world]. */
    fun light(world: World, position: BlockPosition) = cellLight(position.x, position.z, world.getLight(position), world.environment.skyDarkening, world.dimension.skyLight)

    /** B7 and B8: the four corners (x, y, z, u, v) of [piece] relative to the entity at (ex, ey, ez), counter-clockwise seen from above. */
    fun quad(piece: Piece, ex: Double, ey: Double, ez: Double, radius: Float): FloatArray {
        val r = min(radius, EntityRenderLogic.MAX_SHADOW)
        val rx = (piece.x - ex).toFloat()
        val ry = (piece.y - ey).toFloat()
        val rz = (piece.z - ez).toFloat()
        val bounds = piece.bounds
        val y = ry + bounds.min.y.toFloat()
        val x0 = rx + bounds.min.x.toFloat()
        val x1 = rx + bounds.max.x.toFloat()
        val z0 = rz + bounds.min.z.toFloat()
        val z1 = rz + bounds.max.z.toFloat()
        val quad = FloatArray(20)
        for (index in 0 until 4) {
            val x = if (index < 2) x0 else x1
            val z = if (index == 0 || index == 3) z0 else z1
            quad[index * 5] = x
            quad[index * 5 + 1] = y
            quad[index * 5 + 2] = z
            quad[index * 5 + 3] = (-x / 2.0f) / r + 0.5f
            quad[index * 5 + 4] = (-z / 2.0f) / r + 0.5f
        }
        return quad
    }
}
