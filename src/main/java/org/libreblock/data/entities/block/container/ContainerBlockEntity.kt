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

package org.libreblock.data.entities.block.container

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.itemStack
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.nbt.tag.NBTUtil.listCast

/** A lockable container: `lock`, `CustomName`, `LootTable`, `LootTableSeed` and `Items`. */
abstract class ContainerBlockEntity(
    session: PlaySession,
    position: BlockPosition,
    state: BlockState,
    val slots: Int,
) : BlockEntity(session, position, state) {
    val items: Array<ItemStack?> = arrayOfNulls(slots)
    var lock: ItemStack? = null
    var customName: ChatComponent? = null
    var lootTable: String? = null
    var lootTableSeed: Long = 0

    override fun read(nbt: JsonObject) {
        lock = itemStack(session, nbt["lock"])
        customName = nbt["CustomName"]?.let { NbtComponents.of(it, session.language, session.registries) }
        lootTableSeed = nbt.long("LootTableSeed", 0)
        val table = nbt.stringOrNull("LootTable")
        lootTable = table?.takeIf { runCatching { it.toResourceLocation() }.isSuccess }
        for (index in items.indices) items[index] = null
        if (lootTable != null) return
        val data = nbt["Items"]?.listCast<JsonObject>() ?: return
        for (entry in data) {
            val slot = entry.int("Slot", 0)
            if (slot !in 0 until slots) continue
            items[slot] = itemStack(session, entry)
        }
    }

    /** Keeps the container keys but resets the type specific fields. */
    protected fun String.nbtBoolean(nbt: JsonObject) = nbt.boolean(this, false)
}
