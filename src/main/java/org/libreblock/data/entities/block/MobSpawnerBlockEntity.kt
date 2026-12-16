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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.entities.WorldEntities
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.time.Duration.Companion.milliseconds

private val SMOKE = minecraft("smoke")
private val FLAME = minecraft("flame")

class MobSpawnerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    data class SpawnData(val entityId: String?, val raw: JsonObject?)
    data class Potential(val data: SpawnData, val weight: Int)

    var delay = 20
    var minSpawnDelay = 200
    var maxSpawnDelay = 800
    var spawnCount = 4
    var maxNearbyEntities = 6
    var requiredPlayerRange = 16
    var spawnRange = 4
    var nextSpawnData: SpawnData? = null
        private set
    val potentials: MutableList<Potential> = mutableListOf()
    var displayEntity: SpawnerEntity? = null
        private set
    // one build per load
    private var built = false
    var spin = 0.0
        private set
    var previousSpin = 0.0
        private set

    override fun setBlockActionData(type: Int, data: Int) {
        if (type == 1) delay = minSpawnDelay
    }

    override fun read(nbt: JsonObject) {
        delay = nbt.int("Delay", 20).toShort().toInt()
        minSpawnDelay = nbt.int("MinSpawnDelay", 200)
        maxSpawnDelay = nbt.int("MaxSpawnDelay", 800)
        spawnCount = nbt.int("SpawnCount", 4)
        maxNearbyEntities = nbt.int("MaxNearbyEntities", 6)
        requiredPlayerRange = nbt.int("RequiredPlayerRange", 16)
        spawnRange = nbt.int("SpawnRange", 4)
        displayEntity = null
        built = false
        nbt.map("SpawnData")?.let {
            nextSpawnData = spawnData(it)
            session.world.invalidate(position)
        }
        val decoded = nbt.list("SpawnPotentials")?.mapNotNull { value ->
            val entry = value?.toJsonObject() ?: return@mapNotNull null
            Potential(spawnData(entry.map("data") ?: return@mapNotNull null), entry.int("weight", 1))
        }
        potentials.clear()
        potentials += decoded?.takeIf { it.isNotEmpty() } ?: listOf(Potential(nextSpawnData ?: SpawnData(null, null), 1))
    }

    private fun spawnData(data: JsonObject): SpawnData {
        val entity = data.map("entity") ?: return SpawnData(null, null)
        val id = entity.stringOrNull("id") ?: return SpawnData(null, data)
        if (runCatching { ResourceLocation.of(id) }.isFailure) return SpawnData(null, data)
        return SpawnData(id, data)
    }

    /** Render-time next spawn data creation (block/entities, Mob spawner). */
    fun prepareRender() {
        if (built) return
        built = true
        val data = nextSpawnData ?: chooseSpawnData().also {
            nextSpawnData = it
            session.world.invalidate(position)
        }
        if (data.entityId != null) displayEntity = data.raw?.map("entity")?.let { SpawnerEntity.load(this, it) }
    }

    private fun chooseSpawnData(): SpawnData {
        val total = potentials.sumOf { it.weight }
        if (total <= 0) return SpawnData(null, null)
        var index = session.world.random.nextInt(total)
        for (potential in potentials) {
            if (index < potential.weight) return potential.data
            index -= potential.weight
        }
        return potentials.last().data
    }

    private fun playerInRange(): Boolean {
        if (requiredPlayerRange < 0) return true
        val lock = session.world.entities.lock
        if (!lock.acquire(10.milliseconds)) return false
        try {
            return session.world.entities.getInRadius(position.center, requiredPlayerRange.toDouble(), WorldEntities.CHECK_CLOSEST_PLAYER).isNotEmpty()
        } finally {
            lock.release()
        }
    }

    override fun tick() {
        if (displayEntity == null || !playerInRange()) {
            previousSpin = spin
            return
        }
        spawnParticles()
        if (delay > 0) delay--
        previousSpin = spin
        val q = 1000.0f / (delay + 200.0f)
        spin = (spin + q.toDouble()) % 360.0
    }

    private fun spawnParticles() {
        val particle = session.world.particle ?: return
        val random = session.world.random
        val point = Vec3d(position.x + random.nextDouble(), position.y + random.nextDouble(), position.z + random.nextDouble())
        particle.insert(session, SMOKE, point)
        particle.insert(session, FLAME, point)
    }

    fun drawnRotation(partial: Float): Float = ((previousSpin + (spin - previousSpin) * partial).toFloat() * 10.0f)

    companion object : BlockEntityFactory<MobSpawnerBlockEntity> {
        override val identifier = minecraft("mob_spawner")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = MobSpawnerBlockEntity(session, position, state)
    }
}
