/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container.types

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.container.Container
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.animal.horse.Donkey
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.entities.entities.animal.horse.Mule
import org.libreblock.data.entities.entities.animal.water.AbstractNautilus
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.registries.containers.ContainerType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.tags.entity.MinecraftEntityTags.isIn

/** The horse and nautilus menus opened by the mount-screen packet; the saddle and body slots are the equipment of [mount] itself. */
abstract class MountMenu(session: PlaySession, id: Int, val columns: Int, val mount: Entity, type: ContainerType) : Container(session, type, title(session, mount), id) {
    abstract fun saddleActive(): Boolean
    abstract fun bodyActive(): Boolean

    protected fun alive() = (mount as? LivingEntity)?.let { it.health > 0.0 } ?: true
    protected fun adult() = (mount as? AgeableMob)?.isBaby != true

    protected fun mountSlot(index: Int, y: Int, equipment: EquipmentSlots, icon: () -> String, active: () -> Boolean) = add(object : MenuSlot(items, index, 8, y, SlotSection.EQUIPMENT, limit = 1) {
        override var stack: ItemStack?
            get() = (mount as? LivingEntity)?.equipment?.get(equipment)
            set(value) {
                (mount as? LivingEntity)?.let { it.equipment[equipment] = value }
            }
        override val icon get() = icon()
        override val active get() = active()
        override fun mayPlace(stack: ItemStack) = (mount as? LivingEntity)?.let { VehicleEquipment.wearable(it, stack, equipment) } == true
        override fun mayPickup() = stack.let { it == null || infiniteMaterials || !ItemRules.preventsArmorChange(session, it) }
    })

    override fun saveState(): Any = MOUNT_SLOTS.map { this[it] }
    override fun restoreState(state: Any?) {
        for ((slot, stack) in MOUNT_SLOTS.zip(state as List<*>)) slots[slot].stack = stack as ItemStack?
    }

    override fun quickMove(index: Int): ItemStack? {
        val start = playerStart
        val stack = slots[index].stack ?: return null
        val chestEnd = minOf(2 + 3 * columns, slots.size)
        return when {
            index < start -> move(index, start, slots.size, true)
            slots[1].mayPlace(stack) && slots[1].stack == null -> move(index, 1, 2, false)
            slots[0].mayPlace(stack) && slots[0].stack == null -> move(index, 0, 1, false)
            else -> (if (columns > 0) move(index, 2, chestEnd, false) else null) ?: crossPlayer(index, start)
        }
    }

    /** The last step of a quick move, so nothing is returned. Servers before 1.15 leave the stack where it is and do not correct a wrong prediction. */
    private fun crossPlayer(index: Int, start: Int): ItemStack? {
        if (ViaTranslation.older(session.connection, ProtocolVersion.v1_15)) return null
        if (index >= start + 27) move(index, start, start + 27, false) else move(index, start + 27, start + 36, false)
        return null
    }

    companion object {
        private val MOUNT_SLOTS = 0..1

        /**
         * The title, taken once when the mount-screen packet builds the screen: the custom name without click events except those set inside translatable arguments, else the translated type name,
         * between the prefix and suffix of the mount's team and in its colour where a part sets none, with the mount's show_entity hover and its UUID as insertion.
         */
        fun title(session: PlaySession, mount: Entity): ChatComponent {
            val id = mount.type.identifier
            val name = mount.customName?.let { restyle(it) { part -> part.clickEvent = part.argument?.clickEvent } } ?: session.language.forceTranslate(minecraft("entity.${id.namespace}.${id.path}"))
            val uuid = mount.uuid
            val hover = uuid?.let { EntityHoverEvent(it, id, name.copy()) }
            val formatting = uuid?.let { session.scoreboard.getTeam(it.toString()) }?.formatting
            val decorated = formatting?.let { BaseComponent(listOfNotNull(it.prefix?.copy(), name, it.suffix?.copy()).toMutableList()).apply { it.color?.let { color -> setFallbackColor(color) } } } ?: name
            if (uuid == null) return decorated
            return restyle(decorated) { part ->
                if (part.hoverEvent == null) part.hoverEvent = hover
                if (part.insertion == null) part.insertion = uuid.toString()
            }
        }

        private fun restyle(text: ChatComponent, change: (TextComponent) -> Unit): ChatComponent = when (text) {
            is BaseComponent -> BaseComponent(text.parts.mapTo(ArrayList()) { restyle(it, change) })
            is TextComponent -> (text.copy() as TextComponent).apply(change)
            else -> text.copy()
        }
    }
}

class HorseMenu(session: PlaySession, id: Int, columns: Int, mount: AbstractHorse) : MountMenu(session, id, columns, mount, TYPE) {
    private val llama = mount is Llama

    init {
        mountSlot(0, 18, EquipmentSlots.SADDLE, { "container/slot/saddle" }) { saddleActive() }.narrationName = "narration.slot.name.saddle"
        mountSlot(1, 36, EquipmentSlots.BODY, { if (llama) "container/slot/llama_armor" else "container/slot/horse_armor" }) { bodyActive() }.narrationName = if (llama) "narration.slot.name.carpet" else "narration.slot.name.body"
        for (row in 0 until 3) for (column in 0 until columns) own(2 + column + columns * row, 80 + 18 * column, 18 + 18 * row, SlotSection.CONTAINER)
        playerBlock(8, 84)
    }

    private val restricted get() = mount is Donkey || mount is Mule || mount is Camel

    override fun saddleActive() = (!restricted || (alive() && adult() && (mount as AbstractHorse).isTame)) && mount.isIn(CAN_EQUIP_SADDLE)
    override fun bodyActive() = mount.isIn(CAN_WEAR_HORSE_ARMOR) || llama

    companion object {
        val TYPE = ContainerType(minecraft("horse"), MenuFactory("horse") { _, _, _, _ -> error("opened by the mount screen packet") })
        val CAN_EQUIP_SADDLE = minecraft("can_equip_saddle")
        val CAN_WEAR_HORSE_ARMOR = minecraft("can_wear_horse_armor")
    }
}

class NautilusMenu(session: PlaySession, id: Int, columns: Int, mount: AbstractNautilus) : MountMenu(session, id, columns, mount, TYPE) {
    init {
        mountSlot(0, 18, EquipmentSlots.SADDLE, { "container/slot/saddle" }) { saddleActive() }.narrationName = "narration.slot.name.saddle"
        mountSlot(1, 36, EquipmentSlots.BODY, { "container/slot/nautilus_armor_inventory" }) { bodyActive() }.narrationName = "narration.slot.name.body"
        playerBlock(8, 84)
    }

    private fun usable() = alive() && adult() && (mount as TamableAnimal).isTamed

    override fun saddleActive() = usable()
    override fun bodyActive() = usable()

    companion object {
        val TYPE = ContainerType(minecraft("nautilus"), MenuFactory("nautilus") { _, _, _, _ -> error("opened by the mount screen packet") })
    }
}
