/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.camera.frustum


import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderConstants.FRUSTUM_CULLING_ENABLED
import org.libreblock.gui.rendering.camera.MatrixHandler
import kotlin.math.floor

class FrustumCulling(
    private val matrixHandler: MatrixHandler,
    private val world: World,
) {
    private var frustum: Frustum? = null
    private var captured: Capture? = null
    private class Capture(val frustum: Frustum, val eye: Vec3d)
    private val eyePosition get() = captured?.eye ?: matrixHandler.eyePosition
    val capturing: Boolean get() = captured != null
    var revision = 0
        private set

    fun capture() {
        captured = Capture(frustum ?: ViewFrustum.calculate(matrixHandler.cullingMatrix), eyePosition)
    }

    fun clearCapture() {
        captured = null
        recalculate()
    }

    fun recalculate() {
        if (!FRUSTUM_CULLING_ENABLED) return
        frustum = captured?.frustum ?: ViewFrustum.calculate(matrixHandler.cullingMatrix)
        revision++
    }

    private fun containsRegion(minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double, full: Boolean): FrustumResults {
        val frustum = this.frustum ?: return FrustumResults.PARTLY_INSIDE
        val eye = eyePosition
        return frustum.containsBox(minX, minY, minZ, maxX, maxY, maxZ, eye.x, eye.y, eye.z, full)
    }

    fun containsChunkSection(position: SectionPosition, minPosition: InSectionPosition = SECTION_MIN_POSITION, maxPosition: InSectionPosition = SECTION_MAX_POSITION, full: Boolean): FrustumResults {
        val base = BlockPosition.of(position)

        val min = base + minPosition
        val max = base + maxPosition + 1
        return containsRegion(
            min.x.toDouble(), min.y.toDouble(), min.z.toDouble(),
            max.x.toDouble(), max.y.toDouble(), max.z.toDouble(),
            full,
        )
    }

    private fun containsChunk(position: ChunkPosition): Boolean {
        val dimension = world.dimension

        val baseX = (position.x * ChunkSize.SECTION_WIDTH_X).toDouble()
        val baseZ = (position.z * ChunkSize.SECTION_WIDTH_Z).toDouble()

        val minY = dimension.minY.toDouble()
        val maxY = dimension.maxY.toDouble()

        return containsRegion(
            baseX, minY, baseZ,
            baseX + ChunkSize.SECTION_WIDTH_X, maxY, baseZ + ChunkSize.SECTION_WIDTH_Z,
            false,
        ) >= FrustumResults.PARTLY_INSIDE
    }

    /**
     * This frustum moved back along [front] in 4 block steps until it fully contains the 8 block cell holding [position]; tests boxes in world coordinates.
     * If no step does, it stays in place: far behind the view everything could be hidden.
     */
    fun culling(position: Vec3d, front: Vec3f): BoxTest {
        val frustum = this.frustum as? ViewFrustum ?: return BoxTest { _, _, _, _, _, _ -> FrustumResults.FULLY_INSIDE }
        val eye = eyePosition
        val moved = moveBack(frustum, position, front, eye)
        return BoxTest { minX, minY, minZ, maxX, maxY, maxZ ->
            moved.containsBox(minX.toDouble(), minY.toDouble(), minZ.toDouble(), maxX.toDouble(), maxY.toDouble(), maxZ.toDouble(), eye.x, eye.y, eye.z, true)
        }
    }

    private fun moveBack(frustum: ViewFrustum, position: Vec3d, front: Vec3f, eye: Vec3d): ViewFrustum {
        val x = floor(position.x / CELL) * CELL
        val y = floor(position.y / CELL) * CELL
        val z = floor(position.z / CELL) * CELL
        for (step in 0..MAX_BACK_OFF_STEPS) {
            val distance = step * BACK_OFF_STEP
            val moved = if (step == 0) frustum else frustum.translated(-front.x * distance, -front.y * distance, -front.z * distance)
            if (moved.containsBox(x, y, z, x + CELL, y + CELL, z + CELL, eye.x, eye.y, eye.z, true) == FrustumResults.FULLY_INSIDE) return moved
        }
        return frustum
    }

    fun interface BoxTest {
        fun test(minX: Int, minY: Int, minZ: Int, maxX: Int, maxY: Int, maxZ: Int): FrustumResults
    }

    private fun containsRegion(min: BlockPosition, max: BlockPosition): Boolean {
        return containsRegion(
            min.x.toDouble(), min.y.toDouble(), min.z.toDouble(),
            max.x.toDouble(), max.y.toDouble(), max.z.toDouble(),
            false,
        ) >= FrustumResults.PARTLY_INSIDE
    }

    private fun containsAABB(aabb: AABB) = containsBox(aabb.min.x, aabb.min.y, aabb.min.z, aabb.max.x, aabb.max.y, aabb.max.z)

    fun containsBox(minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double): Boolean {
        return containsRegion(minX, minY, minZ, maxX, maxY, maxZ, false) >= FrustumResults.PARTLY_INSIDE
    }

    fun containsPoint(x: Double, y: Double, z: Double): Boolean {
        return containsRegion(x, y, z, x, y, z, false) >= FrustumResults.PARTLY_INSIDE
    }

    operator fun contains(point: Vec3d) = containsPoint(point.x, point.y, point.z)
    operator fun contains(aabb: AABB) = containsAABB(aabb)
    operator fun contains(position: ChunkPosition) = containsChunk(position)
    operator fun contains(position: SectionPosition) = containsChunkSection(position, full = false) >= FrustumResults.PARTLY_INSIDE

    companion object {
        val SECTION_MIN_POSITION = InSectionPosition(0, 0, 0)
        val SECTION_MAX_POSITION = InSectionPosition(ChunkSize.SECTION_MAX_X, ChunkSize.SECTION_MAX_Y, ChunkSize.SECTION_MAX_Z)
        const val CELL = 8
        const val BACK_OFF_STEP = 4.0f
        const val MAX_BACK_OFF_STEPS = 64
    }
}
