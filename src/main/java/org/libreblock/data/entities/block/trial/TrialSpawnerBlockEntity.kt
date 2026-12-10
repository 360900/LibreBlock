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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNeighbours
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.TrialSpawnerStates
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.types.render.texture.simple.fire.SmokeParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.slowing.FlameParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.slowing.SmallFlameParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.slowing.SoulFireFlameParticle
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.UUID

class TrialSpawnerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    data class SpawnData(val entityId: String?, val raw: JsonObject?)
    data class Potential(val data: SpawnData, val weight: Int)
    data class Config(
        val spawnPotentials: List<Potential> = emptyList(),
        val lootTable: String = "minecraft:empty",
        val targetCooldown: Int = 36000,
        val requiredPlayerRange: Int = 14,
    )

    var nextMobSpawnsAt = 0L
        private set
    var spawnData: SpawnData? = null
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
    var spin = 0.0
        private set
    var previousSpin = 0.0
        private set

    private val stateName get() = state.getOrNull(BlockProperties.TRIAL_SPAWNER_STATE) as? TrialSpawnerStates ?: TrialSpawnerStates.INACTIVE
    private val ominous get() = state.properties.entries.firstOrNull { it.key.name == "ominous" }?.value == true

    override fun read(nbt: JsonObject) {
        nextMobSpawnsAt = nbt.long("next_mob_spawns_at", 0)
        spawnData = nbt.map("spawn_data")?.let { spawnData(it) }
        registeredPlayers = runCatching { uuids(nbt.list("registered_players")) }.getOrDefault(emptySet())
        currentMobs = runCatching { uuids(nbt.list("current_mobs")) }.getOrDefault(emptySet())
        cooldownEndsAt = nbt.long("cooldown_ends_at", 0)
        totalMobsSpawned = nbt.int("total_mobs_spawned", 0).coerceIn(0, Int.MAX_VALUE)
        ejectingLootTable = nbt.stringOrNull("ejecting_loot_table")

        val defaults = Config()
        var normal = defaults
        var ominous = defaults
        var cooldown = defaults.targetCooldown
        var range = defaults.requiredPlayerRange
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
            val value = nbt["target_cooldown_length"]
            if (value !is Number || value.toInt() < 0) failed = true else cooldown = value.toInt()
        }
        if (!failed && nbt.containsKey("required_player_range")) {
            val value = nbt["required_player_range"]
            if (value !is Number || value.toInt() !in 1..128) failed = true else range = value.toInt()
        }
        if (failed) {
            normalConfig = defaults
            ominousConfig = defaults
            targetCooldownLength = defaults.targetCooldown
            requiredPlayerRange = defaults.requiredPlayerRange
        } else {
            normalConfig = normal
            ominousConfig = ominous
            targetCooldownLength = cooldown
            requiredPlayerRange = range
        }

        if (session.world.getBlockEntityOrNull(position) === this) {
            BlockEntityNeighbours.changed(session.world, position)
            session.world.invalidate(position)
        }
    }

    private fun spawnData(data: JsonObject): SpawnData? {
        val entity = data.map("entity") ?: return SpawnData(null, data)
        return SpawnData(entity.stringOrNull("id"), data)
    }

    private fun uuids(data: List<Any?>?): Set<UUID> {
        if (data == null) return emptySet()
        val out = LinkedHashSet<UUID>()
        for (value in data) {
            val array = (value as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: continue
            if (array.size != 4) continue
            out += UUID((array[0].toLong() shl 32) or (array[1].toLong() and 0xFFFFFFFFL), (array[2].toLong() shl 32) or (array[3].toLong() and 0xFFFFFFFFL))
        }
        return out
    }

    private data class DecodedConfig(val config: Config, val targetCooldown: Int, val requiredPlayerRange: Int)

    private fun decodeConfig(value: Any?): DecodedConfig? {
        val data = value?.toJsonObject() ?: return null
        val potentials = data.list("spawn_potentials")?.mapNotNull { raw ->
            val entry = raw?.toJsonObject() ?: return@mapNotNull null
            val data = entry.map("data")?.let { spawnData(it) } ?: return@mapNotNull null
            Potential(data, entry.int("weight", 1))
        } ?: emptyList()
        val cooldown = (data["target_cooldown_length"] as? Number)?.toInt() ?: 36000
        val range = (data["required_player_range"] as? Number)?.toInt() ?: 14
        if (cooldown < 0 || range !in 1..128) return null
        return DecodedConfig(Config(potentials, data.stringOrNull("loot_table") ?: "minecraft:empty", cooldown, range), cooldown, range)
    }

    fun prepareRender() {
        if (stateName != TrialSpawnerStates.WAITING_FOR_PLAYERS && stateName != TrialSpawnerStates.ACTIVE) return
        if (displayMob == null && nextSpawnData == null) {
            val potentials = normalConfig.spawnPotentials
            val total = potentials.sumOf { it.weight }
            nextSpawnData = if (total > 0) {
                var index = session.world.random.nextInt(total)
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
                SpawnData(null, null)
            }
            BlockEntityNeighbours.changed(session.world, position)
            session.world.invalidate(position)
        }
        if (displayMob == null) displayMob = nextSpawnData?.entityId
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
                if (random.nextInt(2) == 0) particle += if (ominous) SoulFireFlameParticle(session, jitter(0.9f), MVec3d.EMPTY) else SmallFlameParticle(session, jitter(0.9f), MVec3d.EMPTY)
            }

            TrialSpawnerStates.ACTIVE -> {
                val point = jitter(1.0f)
                if (ominous) SoulFireFlameParticle(session, point, MVec3d.EMPTY) else FlameParticle(session, point, MVec3d.EMPTY)
                particle += SmokeParticle(session, point, MVec3d.EMPTY)
            }

            TrialSpawnerStates.COOLDOWN -> {
                val point = jitter(0.9f)
                if (random.nextInt(3) == 0) particle += SmokeParticle(session, point, MVec3d.EMPTY)
                if (session.world.time.age % 20L == 0L) {
                    val count = 20 + random.nextInt(4)
                    val base = Vec3d(position.x + 0.5, position.y + 1.0, position.z + 0.5)
                    repeat(count) { particle += SmokeParticle(session, base, MVec3d.EMPTY) }
                }
            }

            else -> Unit
        }
    }

    fun drawnRotation(partial: Float): Float = (previousSpin + (spin - previousSpin) * partial).toFloat()

    companion object : BlockEntityFactory<TrialSpawnerBlockEntity> {
        override val identifier = minecraft("trial_spawner")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = TrialSpawnerBlockEntity(session, position, state)
    }
}
