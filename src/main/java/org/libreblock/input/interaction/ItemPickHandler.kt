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

package org.libreblock.input.interaction

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.rate.RateLimiter
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.PlayerInventory
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.packets.c2s.play.item.ItemStackCreateC2SP

class ItemPickHandler(
    private val interactions: InteractionManager,
) {
    private val session = interactions.session
    val rateLimiter = RateLimiter()

    private fun getStack(copyNBT: Boolean): ItemStack? {
        val target = session.camera.target.target ?: return null

        if (target.distance >= session.player.reachDistance) {
            return null
        }

        when (target) {
            is BlockTarget -> {
                val block = target.state.block
                val data = BlockFlags[block.identifier]
                val itemId = when {
                    data?.dynamicPick == true -> if (target.state.properties.entries.firstOrNull { it.key.name == "type" }?.value?.toString()?.lowercase() == "sticky") minecraft("sticky_piston") else minecraft("piston")
                    data != null -> data.pick
                    block is BlockWithItem<*> -> block.item.identifier
                    else -> null
                } ?: return null
                val item = session.registries.item[itemId] ?: return null
                val nbt = if (copyNBT) session.world.getBlockEntity(target.blockPosition)?.toNbt() else null
                return ItemStackUtil.of(item, 1, session, nbt = nbt)
            }

            is EntityTarget -> {
                val entity = target.entity
                return entity.type.spawnEgg?.let { ItemStackUtil.of(it) } ?: entity.nullCast<LivingEntity>()?.equipment?.get(EquipmentSlots.MAIN_HAND)
            }

            else -> return null
        }
    }

    fun pickItem(copyNBT: Boolean) {
        if (session.player.gamemode != Gamemodes.CREATIVE) {
            return
        }
        val stack = getStack(copyNBT) ?: return
        for (i in 0 until PlayerInventory.HOTBAR_SLOTS) {
            val slot = session.player.items.inventory.getHotbarSlot(i) ?: continue
            if (!slot.matches(stack)) {
                continue
            }
            interactions.hotbar.selectSlot(i)
            return
        }
        var slot = session.player.items.hotbar
        if (session.player.items.inventory.getHotbarSlot(slot) != null) {
            for (i in 0 until PlayerInventory.HOTBAR_SLOTS) {
                val item = session.player.items.inventory.getHotbarSlot(i)
                if (item == null) {
                    slot = i
                    break
                }
            }
        }
        interactions.hotbar.selectSlot(slot)
        val selectedSlot = session.player.items.hotbar + PlayerInventory.HOTBAR_OFFSET

        rateLimiter += { session.connection.send(ItemStackCreateC2SP(selectedSlot, stack)) }
        session.player.items.inventory.items[selectedSlot] = stack

        // ToDo: Use ItemPickC2SP
    }

    fun draw() {
        rateLimiter.work()
    }
}
