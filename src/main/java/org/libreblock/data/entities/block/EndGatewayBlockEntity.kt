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

package org.libreblock.data.entities.block

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.intArray
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.types.render.texture.simple.PortalParticle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.SineTable
import java.util.Random
import kotlin.math.PI
import kotlin.math.floor

class EndGatewayBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    var age = 0L
        private set
    var cooldown = 0
        private set
    var exitPortal: IntArray? = null
    var exactTeleport = false

    override fun setBlockActionData(type: Int, data: Int) {
        if (type == 1) cooldown = 40
    }

    override fun read(nbt: JsonObject) {
        age = nbt.long("Age", 0)
        exitPortal = nbt.intArray("exit_portal")?.takeIf {
            it.size == 3 && it[0] in -30_000_000 until 30_000_000 && it[1] in -20_000_000 until 20_000_000 && it[2] in -30_000_000 until 30_000_000
        }
        exactTeleport = nbt.boolean("ExactTeleport", false)
    }

    override fun tick() {
        age++
        if (cooldown > 0) cooldown--
    }

    data class Beam(val height: Int, val scale: Float, val magenta: Boolean)

    fun beam(partial: Float): Beam? {
        val spawning = age < 200
        if (!spawning && cooldown <= 0) return null
        val s = if (spawning) {
            ((age.toFloat() + partial) / 200.0f).coerceIn(0.0f, 1.0f)
        } else {
            1.0f - ((cooldown - partial) / 40.0f).coerceIn(0.0f, 1.0f)
        }
        val signal = SineTable.sin((s * PI.toFloat()).toDouble())
        val height = floor(signal * (if (spawning) session.world.dimension.maxY else 50)).toInt()
        if (height == 0) return null
        return Beam(height, signal, spawning)
    }

    fun displayTick(random: Random) {
        val particle = session.world.particle ?: return
        for (direction in Directions.VALUES) {
            val neighbour = session.world[position + direction]
            if (neighbour != null && org.libreblock.data.registries.blocks.state.BlockStateFlags.FULL_OPAQUE in neighbour.flags) continue
            emit(random, particle)
        }
    }

    private fun emit(random: Random, particle: org.libreblock.data.world.particle.AbstractParticleRenderer) {
        var x = position.x + random.nextDouble()
        var y = position.y + random.nextDouble()
        var z = position.z + random.nextDouble()
        val mx = (random.nextDouble() - 0.5) * 0.5
        val my = (random.nextDouble() - 0.5) * 0.5
        var mz = (random.nextDouble() - 0.5) * 0.5
        val flip = random.nextInt(2) * 2 - 1
        val alongZ = random.nextBoolean()
        if (alongZ) {
            z = position.z + 0.5 + 0.25 * flip
            mz = (random.nextFloat() * 2.0f * flip).toDouble()
        } else {
            x = position.x + 0.5 + 0.25 * flip
            // The x motion replaces the z motion above in the game; keep the fresh draw order.
            raycastMotionX = random.nextFloat() * 2.0f * flip
        }
        particle += PortalParticle(session, Vec3d(x, y, z), MVec3d(if (alongZ) mx else raycastMotionX.toDouble(), my, mz))
    }

    private var raycastMotionX = 0.0f

    companion object : BlockEntityFactory<EndGatewayBlockEntity> {
        override val identifier = minecraft("end_gateway")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = EndGatewayBlockEntity(session, position, state)
    }
}
