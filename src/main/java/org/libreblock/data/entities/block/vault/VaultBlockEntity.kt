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

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.double
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.intArray
import org.libreblock.data.entities.block.BlockEntityNbt.itemStack
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation
import java.util.UUID

class VaultBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    data class Config(
        val lootTable: String = "minecraft:chests/trial_chambers/reward",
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
        val sharedData = nbt.map("shared_data")
        if (sharedData != null) {
            shared = Shared(
                displayItem = itemStack(session, sharedData["display_item"]),
                connectedPlayers = uuids(sharedData.list("connected_players")) ?: LinkedHashSet(),
                range = sharedData.double("connected_particles_range", 4.5),
            )
        }
        val configData = nbt.map("config")
        config = if (configData != null) decodeConfig(configData) ?: defaultConfig else defaultConfig
        val server = nbt.map("server_data")
        if (server != null) {
            val rewarded = uuids(server.list("rewarded_players"))
            val resume = server["state_updating_resumes_at"]
            val items = server.list("items_to_eject")?.mapNotNull { itemStack(session, it) }
            serverData = ServerData(rewarded ?: LinkedHashSet(), (resume as? Number)?.toLong() ?: 0, items ?: emptyList())
            // total_ejections_needed is never replaced by server_data.
        }
    }

    private fun decodeConfig(data: JsonObject): Config? {
        val loot = data.stringOrNull("loot_table") ?: "minecraft:chests/trial_chambers/reward"
        val activation = data.double("activation_range", 4.0)
        val deactivation = data.double("deactivation_range", 4.5)
        if (activation > deactivation) return null
        return Config(
            lootTable = loot,
            activationRange = activation,
            deactivationRange = deactivation,
            keyItem = itemStack(session, data["key_item"]),
            overrideLootTable = data.stringOrNull("override_loot_table_to_display"),
        )
    }

    private fun uuids(data: List<Any?>?): LinkedHashSet<UUID>? {
        if (data == null) return null
        val out = LinkedHashSet<UUID>()
        for (value in data) {
            val array = (value as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: continue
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

    private val defaultConfig get() = Config(keyItem = session.registries.item["minecraft:trial_key"]?.let { ItemStack(it) })

    companion object : BlockEntityFactory<VaultBlockEntity> {
        override val identifier = minecraft("vault")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = VaultBlockEntity(session, position, state)
    }
}
