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

package org.libreblock.data.entities.block.vault

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.itemStack
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.UUID

class VaultBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    data class Config(
        val lootTable: String = DEFAULT_LOOT_TABLE,
        val activationRange: Double = 4.0,
        val deactivationRange: Double = 4.5,
        val keyItem: ItemStack? = null,
        val overrideLootTable: String? = null,
    )

    data class Shared(val displayItem: ItemStack?, val connectedPlayers: LinkedHashSet<UUID>, val range: Double)
    data class ServerData(val rewardedPlayers: LinkedHashSet<UUID>, val resumeAt: Long, val itemsToEject: List<ItemStack>)

    var shared: Shared = Shared(null, LinkedHashSet(), 4.5)
    var config: Config = Config(keyItem = session.registries.item["minecraft:trial_key"]?.let { ItemStack(it) })
    var serverData: ServerData = ServerData(LinkedHashSet(), 0, emptyList())
    var totalEjectionsNeeded = 0
    var spin = 0.0f
        private set
    var previousSpin = 0.0f
        private set

    override fun read(nbt: JsonObject) {
        val sharedData = nbt["shared_data"] as? Map<*, *>
        if (sharedData != null) {
            shared = Shared(
                displayItem = itemStack(session, sharedData["display_item"]),
                connectedPlayers = uuids(sharedData["connected_players"]) ?: LinkedHashSet(),
                range = number(sharedData["connected_particles_range"])?.toDouble() ?: 4.5,
            )
        }
        val configData = nbt["config"] as? Map<*, *>
        config = if (configData != null) decodeConfig(configData) ?: defaultConfig else defaultConfig
        val server = nbt["server_data"] as? Map<*, *>
        if (server != null) {
            val rewarded = uuids(server["rewarded_players"])
            val resume = number(server["state_updating_resumes_at"])?.toLong() ?: 0L
            val items = (server["items_to_eject"] as? List<*>)?.mapNotNull { itemStack(session, it) } ?: emptyList()
            serverData = ServerData(rewarded ?: LinkedHashSet(), resume, items)
            // total_ejections_needed is never replaced by server_data.
        }
    }

    private fun number(value: Any?): Number? = value as? Number

    private fun decodeConfig(data: Map<*, *>): Config? {
        val loot = (data["loot_table"] as? String)?.let { AdventurePredicates.normalizeIdentifier(it) } ?: DEFAULT_LOOT_TABLE
        val activation = number(data["activation_range"])?.toDouble() ?: 4.0
        val deactivation = number(data["deactivation_range"])?.toDouble() ?: 4.5
        if (activation > deactivation) return null
        val keyItem = itemStack(session, data["key_item"])
        val override = (data["override_loot_table_to_display"] as? String)?.let { AdventurePredicates.normalizeIdentifier(it) }
        return Config(loot, activation, deactivation, keyItem, override)
    }

    private fun uuids(data: Any?): LinkedHashSet<UUID>? {
        val list = data as? List<*> ?: return null
        val out = LinkedHashSet<UUID>()
        for (value in list) {
            val array = when (value) {
                is IntArray -> value
                is List<*> -> value.mapNotNull { (it as? Number)?.toInt() }.toIntArray()
                else -> return null
            }
            if (array.size != 4) return null
            out += UUID((array[0].toLong() shl 32) or (array[1].toLong() and 0xFFFFFFFFL), (array[2].toLong() shl 32) or (array[3].toLong() and 0xFFFFFFFFL))
        }
        return out
    }

    fun setSpin(value: Float) {
        spin = value
    }

    override fun tick() {
        previousSpin = spin
        var next = spin + 10.0f
        if (next >= 180.0f) next -= 360.0f
        if (next < -180.0f) next += 360.0f
        spin = next
        tickEffects()
    }

    fun drawn(partial: Float): Float {
        var delta = spin - previousSpin
        if (delta >= 180.0f) delta -= 360.0f
        if (delta < -180.0f) delta += 360.0f
        return previousSpin + delta * partial
    }

    fun copies(): Int = when {
        (shared.displayItem?.count ?: 0) <= 1 -> 1
        shared.displayItem!!.count <= 16 -> 2
        shared.displayItem!!.count <= 32 -> 3
        shared.displayItem!!.count <= 48 -> 4
        else -> 5
    }

    fun jitterSeed(): Int {
        val item = shared.displayItem ?: return 187
        val id = session.registries.item.getId(item.item)
        return id + (item.components.int(minecraft("damage")) ?: 0)
    }

    private fun tickEffects() {
        val world = session.world
        val random = world.random
        val particle = world.particle
        val display = shared.displayItem
        val center = Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5)
        if (world.time.age % 20L == 0L && particle != null) {
            val facing = state.getOrNull(BlockProperties.FACING) ?: Directions.NORTH
            val keyhole = Vec3d(position.x + 0.5 + 0.5 * facing.x, position.y + 1.75, position.z + 0.5 + 0.5 * facing.z)
            for (uuid in shared.connectedPlayers) {
                val player = world.entities[uuid] as? PlayerEntity ?: continue
                val blockPosition = player.physics.positionInfo.position
                val dx = (blockPosition.x - position.x).toDouble(); val dy = (blockPosition.y - position.y).toDouble(); val dz = (blockPosition.z - position.z).toDouble()
                if (dx * dx + dy * dy + dz * dz > shared.range * shared.range) continue
                val aabb = player.physics.aabb ?: continue
                val halfHeight = ((aabb.max.y - aabb.min.y).toFloat() / 2.0f).toDouble()
                val target = Vec3d(player.physics.position.x, player.physics.position.y + halfHeight, player.physics.position.z)
                repeat(2 + random.nextInt(4)) {
                    val jx = ((random.nextFloat() - 0.5f) * 1.0f).toDouble(); val jy = ((random.nextFloat() - 0.5f) * 1.0f).toDouble(); val jz = ((random.nextFloat() - 0.5f) * 1.0f).toDouble()
                    particle.insert(session, VAULT_CONNECTION, keyhole, MVec3d(target.x - keyhole.x + jx, target.y - keyhole.y + jy, target.z - keyhole.z + jz))
                }
            }
        }
        if (random.nextFloat() <= 0.5f) {
            val point = Vec3d(position.x + 0.1 + random.nextDouble() * 0.8, position.y + 0.25 + random.nextDouble() * 0.5, position.z + 0.1 + random.nextDouble() * 0.8)
            if (particle != null) {
                val ominous = state.properties.entries.firstOrNull { it.key.name == "ominous" }?.value == true
                particle.insert(session, SMOKE, point)
                if (display != null) particle.insert(session, if (ominous) SOUL_FIRE_FLAME else SMALL_FLAME, point)
            }
        }
        if (display != null && random.nextFloat() <= 0.02f) world.audio?.play(AMBIENT, center, 0.75f + random.nextFloat() * 0.25f, 0.5f + random.nextFloat())
    }

    private val defaultConfig get() = Config(keyItem = session.registries.item["minecraft:trial_key"]?.let { ItemStack(it) })

    companion object : BlockEntityFactory<VaultBlockEntity> {
        const val DEFAULT_LOOT_TABLE = "minecraft:chests/trial_chambers/reward"
        private val VAULT_CONNECTION = minecraft("vault_connection")
        private val SMOKE = minecraft("smoke")
        private val SMALL_FLAME = minecraft("small_flame")
        private val SOUL_FIRE_FLAME = minecraft("soul_fire_flame")
        private val AMBIENT = minecraft("block.vault.ambient")

        override val identifier = minecraft("vault")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = VaultBlockEntity(session, position, state)
    }
}
