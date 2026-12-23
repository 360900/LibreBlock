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

package org.libreblock.data.entities.block.sulfur

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockActionEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.shapes.collision.context.SimpleCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.state.isAir
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes

private val NOXIOUS_GAS_CLOUD = minecraft("noxious_gas_cloud")
private val GEYSER = minecraft("geyser")

class PotentSulfurBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    var countdown = NO_COUNTDOWN
    var eruptionStart: Long? = null

    override fun read(nbt: JsonObject) {
        countdown = nbt.int("countdown", NO_COUNTDOWN)
    }

    override fun setBlockActionData(type: Int, data: Int) {
        eruptionStart = session.world.time.age
    }

    override fun onAddedToLevel() {
        if (eruptionStart == null) eruptionStart = session.world.time.age
    }

    private val stateName: String
        get() = state.properties.entries.firstOrNull { it.key.name == "potent_sulfur_state" }?.value?.toString()?.lowercase() ?: "dry"

    private fun passable(state: BlockState?, blockPosition: BlockPosition): Boolean {
        if (state.isAir()) return true
        val id = state.block.identifier
        if (id.namespace == Namespaces.MINECRAFT && id.path == "water") return true
        if (BlockStateFlags.COLLISIONS !in state.flags) return true
        val block = state.block as? CollidableBlock ?: return true
        return block.getCollisionShape(session, pointContext, blockPosition, state, session.world.getBlockEntityOrNull(blockPosition)) == null
    }

    /** Passability is queried for a point at the sulfur's own position, not for an entity. */
    private val pointContext: SimpleCollisionContext
        get() {
            val x = position.x.toDouble()
            val y = position.y.toDouble()
            val z = position.z.toDouble()
            return SimpleCollisionContext(AABB(x, y, z, x + POINT_SIZE, y + POINT_SIZE, z + POINT_SIZE))
        }

    private fun waterSource(state: BlockState?): Boolean {
        if (state == null) return false
        val fluid = state.stateFlags?.fluid ?: return false
        return fluid.kind == FluidKind.WATER && fluid.source
    }

    data class Source(val y: Int, val w: Int)

    fun source(): Source? {
        for (offset in 1..5) {
            val y = position.y + offset
            val blockPosition = BlockPosition(position.x, y, position.z)
            val state = session.world[blockPosition]
            if (state != null && waterSource(state) && passable(state, blockPosition)) continue
            if (!passable(state, blockPosition)) return null
            return Source(y, y - position.y - 1)
        }
        return null
    }

    override fun tick() {
        val state = stateName
        if (state == "dry") return
        val source = source()
        val world = session.world
        val particle = world.particle
        val gameTime = world.time.age
        if (state == "wet" || state == "dormant") {
            if (gameTime % 20L == 0L && source != null && particle != null) {
                particle.insert(session, NOXIOUS_GAS_CLOUD, Vec3d(position.x + 0.5, source.y + 0.5, position.z + 0.5), alwaysVisible = true)
            }
            return
        }
        if (state != "erupting" && state != "continuous") return
        val start = eruptionStart ?: return
        val e = gameTime - start
        if (source == null) return
        if (e % 20L == 0L && particle != null) {
            val type = session.registries.particleType[GEYSER]
            if (type != null) particle.insert(session, type, Vec3d(position.x + 0.5, source.y.toDouble(), position.z + 0.5), MVec3d(), CodecParticleData(type, mapOf("water_blocks" to source.w)))
        }
        if (e % 40L == 0L) {
            val sound = if (state == "erupting") ERUPTION_ACTIVE else CONTINUOUS_ACTIVE
            world.audio?.play(sound, Vec3d(position.x + 0.5, source.y + 0.5, position.z + 0.5), 1.0f, 1.0f)
        }
        launch(source)
    }

    fun launchHeight(source: Source?): Int {
        var h = 0
        val max = 6 * (source?.w ?: 0)
        while (h < max) {
            val blockPosition = BlockPosition(position.x, position.y + 1 + h, position.z)
            val state = session.world[blockPosition]
            if (state != null && !passable(state, blockPosition)) break
            h++
        }
        return h
    }

    fun speedLimit(source: Source?): Double = 0.3f.toDouble() + (source?.w ?: 0) * 0.1

    private fun launch(source: Source) {
        val h = launchHeight(source)
        val box = AABB(
            Vec3d(position.x.toDouble(), (position.y + if (h == 0) 0 else 1).toDouble(), position.z.toDouble()),
            Vec3d(position.x + 1.0, (position.y + if (h == 0) 2 else 1 + h).toDouble(), position.z + 1.0),
        )
        val speedLimit = speedLimit(source)
        val candidates = ArrayList<Entity>()
        session.world.entities.lock.acquire()
        try {
            for (entity in session.world.entities) {
                val aabb = entity.physics.aabb ?: continue
                if (!box.intersects(aabb)) continue
                candidates += entity
                if (entity is EnderDragon) candidates += entity.parts
            }
        } finally {
            session.world.entities.lock.release()
        }
        for (entity in candidates) {
            if (entity is LivingEntity) {
                if (!entity.isAlive) continue
            } else if (entity.removed) continue
            if (entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR) continue
            if (entity.physics.velocity.y > -0.5 && entity.physics.fallDistance > 1.0f) entity.physics.fallDistance = 1.0f
            if (!entity.isSimulated || entity is LocalPlayerEntity && entity.abilities.flying) continue
            if (entity.attachment.vehicle != null) continue
            if (session.tags.isIn(MinecraftTagTypes.ENTITY_TYPE, NOT_AFFECTED, entity.type)) continue
            if (entity.physics.velocity.y >= speedLimit) continue
            entity.physics.velocity.y += 0.2f.toDouble()
        }
    }

    companion object : BlockEntityFactory<PotentSulfurBlockEntity> {
        /** No countdown drawn yet; only the server draws one. */
        const val NO_COUNTDOWN = -1

        /** The edge length of the point box a passability query uses. */
        private const val POINT_SIZE = 1.0E-7
        override val identifier = minecraft("potent_sulfur")
        private val NOT_AFFECTED = minecraft("not_affected_by_geysers")
        private val ERUPTION_ACTIVE = minecraft("block.potent_sulfur.geyser_eruption_active")
        private val CONTINUOUS_ACTIVE = minecraft("block.potent_sulfur.geyser_continuous_eruption_active")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = PotentSulfurBlockEntity(session, position, state)
    }
}
