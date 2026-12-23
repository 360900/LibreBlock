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
import org.libreblock.gui.rendering.RenderConstants.FRUSTUM_CULLING_SPHERE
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
        captured = Capture(frustum ?: Frustum1.calculate(matrixHandler.cullingMatrix), eyePosition)
    }

    fun clearCapture() {
        captured = null
        recalculate()
    }

    fun recalculate() {
        if (!FRUSTUM_CULLING_ENABLED) return
        frustum = captured?.frustum ?: Frustum1.calculate(matrixHandler.cullingMatrix)
        revision++
    }

    private fun containsRegion(minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double, full: Boolean): FrustumResults {
        val frustum = this.frustum ?: return FrustumResults.PARTLY_INSIDE
        val eye = eyePosition
        val x0 = (minX - eye.x).toFloat()
        val y0 = (minY - eye.y).toFloat()
        val z0 = (minZ - eye.z).toFloat()
        val x1 = (maxX - eye.x).toFloat()
        val y1 = (maxY - eye.y).toFloat()
        val z1 = (maxZ - eye.z).toFloat()

        if (FRUSTUM_CULLING_SPHERE) {
            val widthX = (x1 - x0) / 2.0f
            val widthY = (y1 - y0) / 2.0f
            val widthZ = (z1 - z0) / 2.0f

            val width = maxOf(widthX, widthY, widthZ) * 1.4142135f // times sqrt(2) to get tge corner too
            if (frustum.containsSphere(x0 + widthX, y0 + widthY, z0 + widthZ, width) == FrustumResults.OUTSIDE) {
                return FrustumResults.OUTSIDE
            }
        }

        return frustum.containsAABB(x0, y0, z0, x1, y1, z1, full)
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

    /** This frustum moved back along [front] in 4 block steps until it fully contains the 8 block cell holding [position]; tests boxes in world coordinates. */
    fun culling(position: Vec3d, front: Vec3f): BoxTest {
        val frustum = this.frustum as? Frustum1 ?: return BoxTest { _, _, _, _, _, _ -> FrustumResults.FULLY_INSIDE }
        val eye = eyePosition
        val x = floor(position.x / CELL) * CELL
        val y = floor(position.y / CELL) * CELL
        val z = floor(position.z / CELL) * CELL
        var moved = frustum
        var steps = 0
        while (steps < MAX_BACK_OFF_STEPS && moved.containsAABB((x - eye.x).toFloat(), (y - eye.y).toFloat(), (z - eye.z).toFloat(), (x + CELL - eye.x).toFloat(), (y + CELL - eye.y).toFloat(), (z + CELL - eye.z).toFloat(), true) != FrustumResults.FULLY_INSIDE) {
            val distance = ++steps * BACK_OFF_STEP
            moved = frustum.translated(-front.x * distance, -front.y * distance, -front.z * distance)
        }
        return BoxTest { minX, minY, minZ, maxX, maxY, maxZ ->
            moved.containsAABB((minX - eye.x).toFloat(), (minY - eye.y).toFloat(), (minZ - eye.z).toFloat(), (maxX - eye.x).toFloat(), (maxY - eye.y).toFloat(), (maxZ - eye.z).toFloat(), true)
        }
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
