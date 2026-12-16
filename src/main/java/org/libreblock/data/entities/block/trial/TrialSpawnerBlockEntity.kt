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

package org.libreblock.data.entities.block.trial

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNeighbours
import org.libreblock.data.entities.block.SpawnerEntity
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.entities.block.SpawnDataModel
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.TrialSpawnerStates
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.UUID

private val SMOKE = minecraft("smoke")
private val FLAME = minecraft("flame")
private val SMALL_FLAME = minecraft("small_flame")
private val SOUL_FIRE_FLAME = minecraft("soul_fire_flame")

class TrialSpawnerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    data class SpawnData(val entityId: String?, val raw: JsonObject?, val model: SpawnDataModel? = null)
    data class Potential(val data: SpawnData, val weight: Int)
    data class WeightedLootTable(val lootTable: String, val weight: Int)
    data class Config(
        val spawnRange: Int = 4,
        val ticksBetweenSpawn: Int = 40,
        val totalMobs: Float = 6.0f,
        val simultaneousMobs: Float = 2.0f,
        val totalMobsAddedPerPlayer: Float = 2.0f,
        val simultaneousMobsAddedPerPlayer: Float = 1.0f,
        val spawnPotentials: List<Potential> = emptyList(),
        val lootTablesToEject: List<WeightedLootTable> = DEFAULT_LOOT_TABLES,
        val itemsToDropWhenOminous: String = DEFAULT_ITEMS_TO_DROP,
    )

    var nextMobSpawnsAt = 0L
        private set
    var nextSpawnData: SpawnData? = null
        private set
    var registeredPlayers: Set<UUID> = emptySet()
    var currentMobs: Set<UUID> = emptySet()
    var cooldownEndsAt = 0L
    var totalMobsSpawned = 0
    var ejectingLootTable: String? = null
    var normalConfig = Config()
    var ominousConfig = Config()
    var targetCooldownLength = 36000
    var requiredPlayerRange = 14
    var displayMob: String? = null
        private set
    var displayEntity: SpawnerEntity? = null
        private set
    var spin = 0.0
        private set
    var previousSpin = 0.0
        private set

    private val stateName get() = state.getOrNull(BlockProperties.TRIAL_SPAWNER_STATE) as? TrialSpawnerStates ?: TrialSpawnerStates.INACTIVE
    private val ominous get() = state.properties.entries.firstOrNull { it.key.name == "ominous" }?.value == true

    override fun read(nbt: JsonObject) {
        nextMobSpawnsAt = nbt.long("next_mob_spawns_at", 0)
        nextSpawnData = nbt.map("spawn_data")?.let { spawnData(it) }
        registeredPlayers = uuids(nbt["registered_players"])
        currentMobs = uuids(nbt["current_mobs"])
        cooldownEndsAt = nbt.long("cooldown_ends_at", 0)
        totalMobsSpawned = nbt.int("total_mobs_spawned", 0).coerceIn(0, Int.MAX_VALUE)
        ejectingLootTable = nbt.stringOrNull("ejecting_loot_table")?.let { AdventurePredicates.normalizeIdentifier(it) }

        val defaults = Config()
        var normal: Config? = null
        var ominous: Config? = null
        var cooldown: Int? = null
        var range: Int? = null
        var failed = false
        if (nbt.containsKey("normal_config")) {
            val decoded = decodeConfig(nbt["normal_config"])
            if (decoded == null) failed = true else {
                normal = decoded.config
                cooldown = decoded.targetCooldown
                range = decoded.requiredPlayerRange
            }
        }
        if (!failed && nbt.containsKey("ominous_config")) {
            val decoded = decodeConfig(nbt["ominous_config"])
            if (decoded == null) failed = true else ominous = decoded.config
        }
        if (!failed && nbt.containsKey("target_cooldown_length")) {
            val value = intValue(nbt["target_cooldown_length"])
            if (value == null || value < 0) failed = true else cooldown = value
        }
        if (!failed && nbt.containsKey("required_player_range")) {
            val value = intValue(nbt["required_player_range"])
            if (value == null || value !in 1..128) failed = true else range = value
        }
        if (failed) {
            normalConfig = defaults
            ominousConfig = defaults
            targetCooldownLength = defaults.targetCooldown()
            requiredPlayerRange = defaults.requiredPlayerRange()
        } else {
            normalConfig = normal ?: defaults
            ominousConfig = ominous ?: defaults
            targetCooldownLength = cooldown ?: 36000
            requiredPlayerRange = range ?: 14
        }

        if (session.world.getBlockEntityOrNull(position) === this) {
            BlockEntityNeighbours.changed(session.world, position)
            session.world.invalidate(position)
        }
    }

    private fun Config.targetCooldown() = 36000
    private fun Config.requiredPlayerRange() = 14

    private fun spawnData(data: Map<*, *>): SpawnData {
        val model = SpawnDataModel.parse(data)
        return SpawnData(model.entityId, model.toNbt(), model)
    }

    private fun intValue(value: Any?): Int? {
        val number = value as? Number ?: return null
        if (number is Float && number.isNaN() || number is Double && number.isNaN()) return 0
        return number.toDouble().let { if (it.isFinite()) kotlin.math.floor(it).coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt() else if (it > 0) Int.MAX_VALUE else Int.MIN_VALUE }
    }

    private fun uuids(data: Any?): Set<UUID> {
        val list = data as? List<*> ?: return emptySet()
        val out = LinkedHashSet<UUID>()
        for (value in list) {
            val array = when (value) {
                is IntArray -> value
                is List<*> -> value.mapNotNull { (it as? Number)?.toInt() }.toIntArray()
                else -> return emptySet()
            }
            if (array.size != 4) return emptySet()
            out += UUID((array[0].toLong() shl 32) or (array[1].toLong() and 0xFFFFFFFFL), (array[2].toLong() shl 32) or (array[3].toLong() and 0xFFFFFFFFL))
        }
        return out
    }

    private data class DecodedConfig(val config: Config, val targetCooldown: Int? = null, val requiredPlayerRange: Int? = null)

    private fun decodeConfig(value: Any?): DecodedConfig? {
        val data = value as? Map<*, *> ?: return null
        fun int(key: String, default: Int): Int? {
            if (!data.containsKey(key)) return default
            return intValue(data[key])
        }

        fun float(key: String, default: Float): Float? {
            if (!data.containsKey(key)) return default
            val number = data[key] as? Number ?: return null
            val result = number.toFloat()
            if (result.isNaN() || result.isInfinite() || java.lang.Float.compare(result, 0.0f) < 0) return null
            return result
        }

        val spawnRange = int("spawn_range", 4) ?: return null
        if (spawnRange !in 1..128) return null
        val ticks = int("ticks_between_spawn", 40) ?: return null
        if (ticks < 0) return null
        val totalMobs = float("total_mobs", 6.0f) ?: return null
        val simultaneousMobs = float("simultaneous_mobs", 2.0f) ?: return null
        val totalAdded = float("total_mobs_added_per_player", 2.0f) ?: return null
        val simultaneousAdded = float("simultaneous_mobs_added_per_player", 1.0f) ?: return null
        val potentials = if (data.containsKey("spawn_potentials")) {
            parseSpawnPotentials(data["spawn_potentials"]) ?: return null
        } else emptyList()
        val ejections = if (data.containsKey("loot_tables_to_eject")) {
            parseLootTables(data["loot_tables_to_eject"]) ?: return null
        } else DEFAULT_LOOT_TABLES
        val items = if (data.containsKey("items_to_drop_when_ominous")) {
            val raw = data["items_to_drop_when_ominous"] as? String ?: return null
            AdventurePredicates.normalizeIdentifier(raw) ?: return null
        } else DEFAULT_ITEMS_TO_DROP

        val cooldown = if (data.containsKey("target_cooldown_length")) {
            val parsed = intValue(data["target_cooldown_length"]) ?: return null
            if (parsed < 0) return null
            parsed
        } else null
        val range = if (data.containsKey("required_player_range")) {
            val parsed = intValue(data["required_player_range"]) ?: return null
            if (parsed !in 1..128) return null
            parsed
        } else null

        return DecodedConfig(
            Config(spawnRange, ticks, totalMobs, simultaneousMobs, totalAdded, simultaneousAdded, potentials, ejections, items),
            cooldown,
            range,
        )
    }

    private fun parseSpawnPotentials(value: Any?): List<Potential>? {
        val list = value as? List<*> ?: return null
        val out = ArrayList<Potential>(list.size)
        var total = 0L
        for (raw in list) {
            val entry = raw as? Map<*, *> ?: return null
            val data = entry["data"] as? Map<*, *> ?: return null
            val weight = intValue(entry["weight"]) ?: return null
            if (weight < 0) return null
            total += weight
            if (total > Int.MAX_VALUE) throw IllegalArgumentException("Weighted list sum exceeds ${Int.MAX_VALUE}")
            out += Potential(spawnData(data), weight)
        }
        return out
    }

    private fun parseLootTables(value: Any?): List<WeightedLootTable>? {
        val list = value as? List<*> ?: return null
        val out = ArrayList<WeightedLootTable>(list.size)
        var total = 0L
        for (raw in list) {
            val entry = raw as? Map<*, *> ?: return null
            val id = (entry["data"] as? String)?.let { AdventurePredicates.normalizeIdentifier(it) } ?: return null
            val weight = intValue(entry["weight"]) ?: return null
            if (weight < 0) return null
            total += weight
            if (total > Int.MAX_VALUE) throw IllegalArgumentException("Weighted list sum exceeds ${Int.MAX_VALUE}")
            out += WeightedLootTable(id, weight)
        }
        return out
    }

    val displaysMob get() = stateName == TrialSpawnerStates.WAITING_FOR_PLAYERS || stateName == TrialSpawnerStates.ACTIVE

    fun prepareRender() {
        if (!displaysMob || displayMob != null) return
        if (nextSpawnData == null) {
            val potentials = normalConfig.spawnPotentials
            val total = potentials.sumOf { it.weight.toLong() }
            nextSpawnData = if (total > 0) {
                var index = session.world.random.nextInt(total.toInt())
                var chosen = potentials.last()
                for (potential in potentials) {
                    if (index < potential.weight) {
                        chosen = potential
                        break
                    }
                    index -= potential.weight
                }
                chosen.data
            } else {
                SpawnData(null, null, SpawnDataModel(emptyMap(), null, null, null))
            }
            BlockEntityNeighbours.changed(session.world, position)
            session.world.invalidate(position)
        }
        val data = nextSpawnData ?: return
        displayMob = data.entityId ?: return
        displayEntity = data.raw?.map("entity")?.let { SpawnerEntity.load(this, it) }
    }

    override fun tick() {
        val gameTime = session.world.time.age
        val state = stateName
        val particle = session.world.particle
        if (particle != null) tickParticles(state, particle)
        val speed = when (state) {
            TrialSpawnerStates.WAITING_FOR_PLAYERS -> 200.0
            TrialSpawnerStates.ACTIVE -> 1000.0
            else -> return
        }
        val delay = maxOf(0L, nextMobSpawnsAt - gameTime)
        previousSpin = spin
        spin = (spin + speed / (delay + 200.0)) % 360.0
    }

    private fun tickParticles(state: TrialSpawnerStates, particle: org.libreblock.data.world.particle.AbstractParticleRenderer) {
        val random = session.world.random
        fun center() = Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5)
        fun jitter(f: Float, base: Vec3d = center()) = Vec3d(
            base.x + (random.nextFloat() - 0.5f) * f,
            base.y + (random.nextFloat() - 0.5f) * f,
            base.z + (random.nextFloat() - 0.5f) * f,
        )
        when (state) {
            TrialSpawnerStates.WAITING_FOR_PLAYERS, TrialSpawnerStates.WAITING_FOR_REWARD_EJECTION, TrialSpawnerStates.EJECTING_REWARD -> {
                if (random.nextInt(2) == 0) particle.insert(session, if (ominous) SOUL_FIRE_FLAME else SMALL_FLAME, jitter(0.9f))
            }

            TrialSpawnerStates.ACTIVE -> {
                val point = jitter(1.0f)
                particle.insert(session, if (ominous) SOUL_FIRE_FLAME else FLAME, point)
                particle.insert(session, SMOKE, point)
            }

            TrialSpawnerStates.COOLDOWN -> {
                val point = jitter(0.9f)
                if (random.nextInt(3) == 0) particle.insert(session, SMOKE, point)
                if (session.world.time.age % 20L == 0L) {
                    val count = 20 + random.nextInt(4)
                    val base = Vec3d(position.x + 0.5, position.y + 1.0, position.z + 0.5)
                    repeat(count) { particle.insert(session, SMOKE, base) }
                }
            }

            else -> Unit
        }
    }

    fun drawnRotation(partial: Float): Float = (previousSpin + (spin - previousSpin) * partial).toFloat()

    companion object : BlockEntityFactory<TrialSpawnerBlockEntity> {
        const val DEFAULT_ITEMS_TO_DROP = "minecraft:spawners/trial_chamber/items_to_drop_when_ominous"
        val DEFAULT_LOOT_TABLES = listOf(
            WeightedLootTable("minecraft:spawners/trial_chamber/consumables", 1),
            WeightedLootTable("minecraft:spawners/trial_chamber/key", 1),
        )

        override val identifier = minecraft("trial_spawner")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = TrialSpawnerBlockEntity(session, position, state)
    }
}
