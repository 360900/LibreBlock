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

package org.libreblock.data.entities.block

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.world.positions.BlockPosition

/** The block entity render gate (block/entities, Render gate). */
object BlockEntityRenderGate {
    private const val DEFAULT = 64.0
    private const val BOX = 96.0
    private const val GATEWAY = 256.0
    private const val PISTON = 68.0
    private val OFF_SCREEN = setOf("beacon", "structure_block", "test_instance_block")

    fun typeOf(entity: BlockEntity) = entity.typeOrNull()?.identifier?.path ?: entity.state.block.identifier.path

    fun offScreen(entity: BlockEntity) = typeOf(entity) in OFF_SCREEN

    fun viewDistance(entity: BlockEntity, renderDistance: Int) = viewDistance(typeOf(entity), renderDistance)

    fun viewDistance(type: String, renderDistance: Int): Double = when (type) {
        "beacon" -> renderDistance * 16.0
        "structure_block" -> BOX
        "test_instance_block" -> maxOf(renderDistance * 16.0, BOX)
        "end_gateway" -> GATEWAY
        "piston" -> PISTON
        else -> DEFAULT
    }

    fun passes(entity: BlockEntity, camera: Vec3d, renderDistance: Int) = passes(typeOf(entity), entity.position, camera, renderDistance)

    fun passes(type: String, position: BlockPosition, camera: Vec3d, renderDistance: Int): Boolean {
        val center = Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5)
        val dx = camera.x - center.x
        val dy = camera.y - center.y
        val dz = camera.z - center.z
        val distance = kotlin.math.sqrt(dx * dx + dy * dy + dz * dz)
        val horizontal = kotlin.math.sqrt(dx * dx + dz * dz)
        return when (type) {
            "beacon" -> horizontal < renderDistance * 16.0
            "test_instance_block" -> horizontal < renderDistance * 16.0 || distance < BOX
            else -> distance < viewDistance(type, renderDistance)
        }
    }

    fun passes(entity: BlockEntity, camera: BlockPosition, renderDistance: Int) = passes(entity, Vec3d(camera.x.toDouble(), camera.y.toDouble(), camera.z.toDouble()), renderDistance)
}
