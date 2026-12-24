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

package org.libreblock.physics.entities.vehicle.minecart

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.i.Vec3i
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.vehicle.AbstractMinecart
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Shapes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.parts.EntityPushPhysics.pushBy
import org.libreblock.physics.parts.InsideBlocksPhysics.applyInsideBlocksAtEnd
import org.libreblock.tags.MinecraftTagTypes
import kotlin.math.sqrt

/** Rail projection and the on-rails flag of minecarts (physics/vehicles 20 and 21). */
class MinecartPhysics(entity: AbstractMinecart) : EntityPhysics<AbstractMinecart>(entity) {
    var onRails = false
        private set

    private fun isRail(state: BlockState?): Boolean {
        if (state == null) return false
        val tag = entity.session.tags[MinecraftTagTypes.BLOCK]?.get(RAILS_TAG)
        if (tag != null) return state.block in tag
        return state.block.identifier in DEFAULT_RAILS
    }

    private fun isRailAt(x: Int, y: Int, z: Int): Boolean = isRail(entity.session.world[BlockPosition(x, y, z)])

    private fun railShapeOf(state: BlockState): Shapes? = state.properties[BlockProperties.RAILS_SHAPE] as? Shapes

    fun getPos(x: Double, y: Double, z: Double): Vec3d? {
        val xt = x.floor.clampX()
        var yt = y.floor.clampY()
        val zt = z.floor.clampZ()
        if (isRailAt(xt, yt - 1, zt)) yt--
        val state = entity.session.world[BlockPosition(xt, yt, zt)] ?: return null
        if (!isRail(state)) return null
        val shape = railShapeOf(state) ?: return null
        val exits = RAIL_EXITS[shape] ?: return null
        val e0 = exits.first
        val e1 = exits.second
        val x0 = xt + 0.5 + e0.x * 0.5
        val y0 = yt + 0.0625 + e0.y * 0.5
        val z0 = zt + 0.5 + e0.z * 0.5
        val x1 = xt + 0.5 + e1.x * 0.5
        val y1 = yt + 0.0625 + e1.y * 0.5
        val z1 = zt + 0.5 + e1.z * 0.5
        val dx = x1 - x0
        val dy = (y1 - y0) * 2.0
        val dz = z1 - z0
        val progress = when {
            dx == 0.0 -> z - zt
            dz == 0.0 -> x - xt
            else -> 2.0 * ((x - x0) * dx + (z - z0) * dz)
        }
        val px = x0 + dx * progress
        var py = y0 + dy * progress
        val pz = z0 + dz * progress
        if (dy < 0.0) py += 1.0 else if (dy > 0.0) py += 0.5
        return Vec3d(px, py, pz)
    }

    fun getPosOffs(x: Double, y: Double, z: Double, offset: Double): Vec3d? {
        val xt = x.floor.clampX()
        var yt = y.floor.clampY()
        val zt = z.floor.clampZ()
        if (isRailAt(xt, yt - 1, zt)) yt--
        val state = entity.session.world[BlockPosition(xt, yt, zt)] ?: return null
        if (!isRail(state)) return null
        val shape = railShapeOf(state) ?: return null
        val exits = RAIL_EXITS[shape] ?: return null
        val e0 = exits.first
        val e1 = exits.second
        var dx = (e1.x - e0.x).toDouble()
        var dz = (e1.z - e0.z).toDouble()
        val len = sqrt(dx * dx + dz * dz)
        dx /= len
        dz /= len
        val nx = x + dx * offset
        val nz = z + dz * offset
        var ny = if (isAscending(shape)) (yt + 1).toDouble() else yt.toDouble()
        val bx = nx.floor - xt
        val bz = nz.floor - zt
        if (e0.y != 0 && bx == e0.x && bz == e0.z) {
            ny += e0.y
        } else if (e1.y != 0 && bx == e1.x && bz == e1.z) {
            ny += e1.y
        }
        return getPos(nx, ny, nz)
    }

    fun railPosition(): BlockPosition? {
        val x = position.x.floor.clampX()
        val z = position.z.floor.clampZ()
        val below = (position.y - 0.1 - 0.00001f).floor.clampY()
        val y = if (isRailAt(x, below, z)) below else position.y.floor.clampY()
        return if (isRailAt(x, y, z)) BlockPosition(x, y, z) else null
    }

    fun ascendingNeighbour(rail: BlockPosition): BlockPosition? {
        val state = entity.session.world[rail] ?: return null
        return when (railShapeOf(state)) {
            Shapes.ASCENDING_EAST -> rail + Directions.EAST
            Shapes.ASCENDING_WEST -> rail + Directions.WEST
            Shapes.ASCENDING_NORTH -> rail + Directions.NORTH
            Shapes.ASCENDING_SOUTH -> rail + Directions.SOUTH
            else -> null
        }
    }

    override fun pushedSpeedFactor() = if (isRail(positionInfo.state)) 1.0f else super.pushedSpeedFactor()

    override fun moveEndEffects() {
        onRails = false
        if (!entity.experimental) return applyInsideBlocksAtEnd()
        if (entity is Minecart && (horizontalCollision || verticalCollision)) entity.session.player.physics().pushBy(entity)
    }

    override fun tick() {
        super.tick()
        if (!entity.experimental) return
        onRails = railPosition() != null
    }

    companion object {
        private val RAILS_TAG = minecraft("rails")
        private val DEFAULT_RAILS = setOf(
            minecraft("rail"),
            minecraft("powered_rail"),
            minecraft("detector_rail"),
            minecraft("activator_rail"),
        )

        private fun isAscending(shape: Shapes) = shape == Shapes.ASCENDING_EAST || shape == Shapes.ASCENDING_WEST || shape == Shapes.ASCENDING_NORTH || shape == Shapes.ASCENDING_SOUTH

        private val RAIL_EXITS: Map<Shapes, Pair<Vec3i, Vec3i>> = mapOf(
            Shapes.NORTH_SOUTH to (Vec3i(0, 0, -1) to Vec3i(0, 0, 1)),
            Shapes.EAST_WEST to (Vec3i(-1, 0, 0) to Vec3i(1, 0, 0)),
            Shapes.ASCENDING_EAST to (Vec3i(-1, -1, 0) to Vec3i(1, 0, 0)),
            Shapes.ASCENDING_WEST to (Vec3i(-1, 0, 0) to Vec3i(1, -1, 0)),
            Shapes.ASCENDING_NORTH to (Vec3i(0, 0, -1) to Vec3i(0, -1, 1)),
            Shapes.ASCENDING_SOUTH to (Vec3i(0, -1, -1) to Vec3i(0, 0, 1)),
            Shapes.SOUTH_EAST to (Vec3i(0, 0, 1) to Vec3i(1, 0, 0)),
            Shapes.SOUTH_WEST to (Vec3i(0, 0, 1) to Vec3i(-1, 0, 0)),
            Shapes.NORTH_WEST to (Vec3i(0, 0, -1) to Vec3i(-1, 0, 0)),
            Shapes.NORTH_EAST to (Vec3i(0, 0, -1) to Vec3i(1, 0, 0)),
        )
    }
}
