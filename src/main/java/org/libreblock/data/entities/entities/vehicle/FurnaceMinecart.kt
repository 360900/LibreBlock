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
package org.libreblock.data.entities.entities.vehicle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class FurnaceMinecart(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractMinecartContainer(session, entityType, data, position, rotation) {
    /** The local fuel, never lowered on the client (entity/interaction-results 20). */
    var fuel = 0

    override fun tick() {
        super.tick()
        if (hasFuel && random.nextInt(4) == 0) particle(LARGE_SMOKE, physics.position.plus(y = 0.8))
    }


    override val defaultBlock: BlockState?
        get() {
            val state = session.registries.block[minecraft("furnace")]?.states?.default ?: return null
            if (!hasFuel) return state
            return state.properties.keys.find { it.name == "lit" }?.let { state.withProperties(it to true) } ?: state
        }

    @get:SynchronizedEntityData
    val hasFuel: Boolean
        get() = data.getBoolean(HAS_FUEL_DATA, false)

    companion object : EntityFactory<FurnaceMinecart> {
        private val LARGE_SMOKE = minecraft("large_smoke")
        override val identifier = minecraft("furnace_minecart")
        private val HAS_FUEL_DATA = EntityDataField("MINECART_FURNACE_HAS_FUEL")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): FurnaceMinecart {
            return FurnaceMinecart(session, entityType, data, position, rotation)
        }
    }
}
