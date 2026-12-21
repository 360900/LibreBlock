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
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.short
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.entities.WorldEntities
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.time.Duration.Companion.milliseconds

private val SMOKE = minecraft("smoke")
private val FLAME = minecraft("flame")

class MobSpawnerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    data class SpawnData(val entityId: String?, val raw: JsonObject?, val model: SpawnDataModel? = null)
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
        delay = nbt.short("Delay", 20).toInt()
        minSpawnDelay = nbt.int("MinSpawnDelay", 200)
        maxSpawnDelay = nbt.int("MaxSpawnDelay", 800)
        spawnCount = nbt.int("SpawnCount", 4)
        maxNearbyEntities = nbt.int("MaxNearbyEntities", 6)
        requiredPlayerRange = nbt.int("RequiredPlayerRange", 16)
        spawnRange = nbt.int("SpawnRange", 4)
        displayEntity = null
        built = false
        val loaded = nbt["SpawnData"]
        if (loaded is Map<*, *>) {
            spawnData(loaded)?.let {
                nextSpawnData = it
                session.world.invalidate(position)
            }
        }
        val list = nbt["SpawnPotentials"]
        val decoded = if (list is List<*>) parsePotentials(list) else null
        potentials.clear()
        if (decoded != null) {
            potentials += decoded
        } else {
            potentials += Potential(nextSpawnData ?: emptySpawnData(), 1)
        }
    }

    private fun emptySpawnData() = SpawnData(null, null, SpawnDataModel(emptyMap(), null, null, null))

    private fun spawnData(data: Map<*, *>): SpawnData? {
        val model = SpawnDataModel.parse(data) ?: return null
        return SpawnData(model.entityId, model.toNbt(), model)
    }

    private fun intValue(value: Any?): Int? {
        val number = value as? Number ?: return null
        if (number !is Float && number !is Double) return number.toInt()
        if (number is Float && number.isNaN() || number is Double && number.isNaN()) return 0
        return number.toDouble().let { if (it.isFinite()) kotlin.math.floor(it).coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt() else if (it > 0) Int.MAX_VALUE else Int.MIN_VALUE }
    }

    private fun parsePotentials(list: List<*>): List<Potential>? {
        val out = ArrayList<Potential>(list.size)
        var total = 0L
        for (raw in list) {
            val entry = raw as? Map<*, *> ?: return null
            val data = entry["data"] as? Map<*, *> ?: return null
            val weight = intValue(entry["weight"]) ?: return null
            if (weight < 0) return null
            total += weight
            if (total > Int.MAX_VALUE) throw IllegalArgumentException("Weighted list sum exceeds ${Int.MAX_VALUE}")
            val parsed = spawnData(data) ?: return null
            out += Potential(parsed, weight)
        }
        return out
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
        val total = potentials.sumOf { it.weight.toLong() }
        if (total <= 0) return emptySpawnData()
        var index = session.world.random.nextInt(total.toInt())
        for (potential in potentials) {
            if (index < potential.weight) return potential.data
            index -= potential.weight
        }
        return potentials.last().data
    }

    private fun playerInRange(): Boolean {
        val lock = session.world.entities.lock
        if (!lock.acquire(10.milliseconds)) return false
        try {
            val range = requiredPlayerRange
            if (range < 0) return session.world.entities.entities.any(WorldEntities.CHECK_CLOSEST_PLAYER)
            val center = position.center
            val distance2 = range.toDouble() * range
            for (entity in session.world.entities.getInRadius(center, range.toDouble(), WorldEntities.CHECK_CLOSEST_PLAYER)) {
                if (Vec3dUtil.distance2(entity.physics.position, center) >= distance2) continue
                return true
            }
            return false
        } finally {
            lock.release()
        }
    }

    override fun tick() {
        if (!playerInRange()) {
            previousSpin = spin
            return
        }
        if (displayEntity == null) return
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
