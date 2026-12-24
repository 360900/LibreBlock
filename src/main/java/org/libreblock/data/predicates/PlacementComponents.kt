/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.predicates

import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BeaconBlockEntity
import org.libreblock.data.entities.block.BeehiveBlockEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.CampfireBlockEntity
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.EnchantingTableBlockEntity
import org.libreblock.data.entities.block.ShelfBlockEntity
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.entities.block.container.ChiseledBookshelfBlockEntity
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.entities.block.container.LecternBlockEntity
import org.libreblock.data.entities.block.container.storage.EnderChestBlockEntity
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate

/** Component absorption into placed block entities (spec `block/adventure-predicates`, Client save used by NBT). */
object PlacementComponents {
    val CUSTOM_NAME = minecraft("custom_name")
    val LOCK = minecraft("lock")
    val CONTAINER = minecraft("container")
    val CONTAINER_LOOT = minecraft("container_loot")
    val BLOCK_ENTITY_DATA = minecraft("block_entity_data")
    val BLOCK_STATE = minecraft("block_state")
    val BANNER_PATTERNS = minecraft("banner_patterns")
    val PROFILE = minecraft("profile")
    val NOTE_BLOCK_SOUND = minecraft("note_block_sound")
    val SIGN_FRONT = minecraft("sign_text_front")
    val SIGN_BACK = minecraft("sign_text_back")
    val WAXED = minecraft("waxed")
    val POT_DECORATIONS = minecraft("pot_decorations")
    val BEES = minecraft("bees")
    private fun absorbed(entity: BlockEntity): Set<ResourceLocation> = when (entity) {
        is SignBlockEntity -> setOf(SIGN_FRONT, SIGN_BACK, WAXED)
        is BannerBlockEntity -> setOf(CUSTOM_NAME, BANNER_PATTERNS)
        is SkullBlockEntity -> setOf(CUSTOM_NAME, PROFILE, NOTE_BLOCK_SOUND)
        is BeehiveBlockEntity -> setOf(BEES)
        is DecoratedPotBlockEntity -> setOf(CONTAINER, POT_DECORATIONS)
        is CampfireBlockEntity, is ShelfBlockEntity, is ChiseledBookshelfBlockEntity -> setOf(CONTAINER)
        is ContainerBlockEntity -> when {
            entity is EnderChestBlockEntity || entity is LecternBlockEntity -> emptySet()
            entity.lootCapable -> setOf(CUSTOM_NAME, LOCK, CONTAINER, CONTAINER_LOOT)
            else -> setOf(CUSTOM_NAME, LOCK, CONTAINER)
        }

        is BeaconBlockEntity -> setOf(CUSTOM_NAME, LOCK)
        is EnchantingTableBlockEntity, is CommandBlockEntity -> setOf(CUSTOM_NAME)
        else -> emptySet()
    }

    fun absorb(session: PlaySession, entity: BlockEntity, stack: ItemStack) {
        val absorbed = absorbed(entity)
        val stored = LinkedHashMap<ResourceLocation, Any?>()
        for ((type, value) in stack.components.added) {
            if (type in absorbed || type == BLOCK_ENTITY_DATA || type == BLOCK_STATE) continue
            val converted = BlockEntitySave.componentValueNbt(session, type, value, stack.components.dataForm) ?: continue
            stored[type] = converted
        }
        entity.replaceComponents(ItemComponents(stored, emptySet()))

        when (entity) {
            is SignBlockEntity -> {
                effective(stack, SIGN_FRONT, session)?.let { absorbSignSide(session, entity.front, it) }
                effective(stack, SIGN_BACK, session)?.let { absorbSignSide(session, entity.back, it) }
                if (effective(stack, WAXED, session) != null) entity.waxed = true
            }

            is BannerBlockEntity -> {
                effective(stack, CUSTOM_NAME, session)?.let { entity.customName = text(session, it) }
                val patterns = effective(stack, BANNER_PATTERNS, session) as? List<*> ?: return
                for (raw in patterns) {
                    val map = raw as? Map<*, *> ?: continue
                    val holder = map["pattern"] ?: continue
                    val asset = SyncedData.bannerPatternAsset(session.registries, holder) ?: continue
                    val color = DyeColors.entries.getOrNull((map["color"] as? Number)?.toInt() ?: 0) ?: continue
                    entity.patterns += BannerBlockEntity.Layer(asset, color, holder)
                }
            }

            is SkullBlockEntity -> {
                effective(stack, CUSTOM_NAME, session)?.let { entity.customName = text(session, it) }
                effective(stack, PROFILE, session)?.let { profile ->
                    entity.profile = BlockEntitySave.componentValueNbt(session, PROFILE, profile, stack.components.dataForm) ?: BlockEntitySave.normalizeNbt(profile)
                }
                (effective(stack, NOTE_BLOCK_SOUND, session) as? String)?.let { entity.noteBlockSound = it }
            }

            is BeehiveBlockEntity -> {
                val rawBees = effective(stack, BEES, session) as? List<*> ?: return
                val converted = BlockEntitySave.componentValueNbt(session, BEES, rawBees, stack.components.dataForm) as? List<*> ?: rawBees
                for (raw in converted) {
                    val map = raw as? Map<*, *> ?: continue
                    val data = (map["entity_data"] as? Map<*, *>)?.let { rawData ->
                        LinkedHashMap<String, Any>().also { data ->
                            for ((key, value) in rawData) BlockEntitySave.normalizeNbt(value)?.let { data[key.toString()] = it }
                        }
                    }
                    entity.bees += BeehiveBlockEntity.Bee(
                        data,
                        (map["ticks_in_hive"] as? Number)?.toInt() ?: 0,
                        (map["min_ticks_in_hive"] as? Number)?.toInt() ?: 0,
                    )
                }
            }

            is DecoratedPotBlockEntity -> {
                (effective(stack, CONTAINER, session) as? List<*>)?.firstOrNull()?.let { template ->
                    (template as? ItemStackTemplate)?.let { stackTemplate(session, it) }?.let { entity.item = it }
                }
                val decorations = effective(stack, POT_DECORATIONS, session) as? Map<*, *> ?: return
                for (side in listOf("back", "left", "right", "front")) {
                    val template = decorations[side] as? ItemStackTemplate ?: continue
                    val stackTemplate = stackTemplate(session, template) ?: continue
                    entity.setTemplate(side, stackTemplate)
                }
            }

            is CampfireBlockEntity -> absorbSlots(session, stack, entity.items)
            is ShelfBlockEntity -> absorbSlots(session, stack, entity.items)
            is ChiseledBookshelfBlockEntity -> absorbSlots(session, stack, entity.items)

            is ContainerBlockEntity -> {
                if (entity is EnderChestBlockEntity || entity is LecternBlockEntity) return
                effective(stack, CUSTOM_NAME, session)?.let { entity.customName = text(session, it) }
                effective(stack, LOCK, session)?.let { entity.lock = it }
                if (effective(stack, CONTAINER, session) is List<*>) {
                    val templates = effective(stack, CONTAINER, session) as List<*>
                    for (slot in entity.items.indices) {
                        entity.items[slot] = templates.getOrNull(slot)?.let { stackTemplate(session, it as? ItemStackTemplate) }
                    }
                }
                if (entity.lootCapable) {
                    val loot = effective(stack, CONTAINER_LOOT, session) as? Map<*, *>
                    if (loot != null) {
                        val table = (loot["loot_table"] as? String)?.let { AdventurePredicates.normalizeIdentifier(it) }
                        if (table != null) {
                            entity.lootTable = table
                            entity.lootTableSeed = (loot["seed"] as? Number)?.toLong() ?: 0L
                        }
                    }
                }
            }

            is BeaconBlockEntity -> {
                effective(stack, CUSTOM_NAME, session)?.let { entity.customName = text(session, it) }
                effective(stack, LOCK, session)?.let { entity.lock = it }
            }

            is EnchantingTableBlockEntity -> {
                effective(stack, CUSTOM_NAME, session)?.let { entity.customName = text(session, it) }
            }

            is CommandBlockEntity -> {
                effective(stack, CUSTOM_NAME, session)?.let { entity.customName = text(session, it) }
            }
        }
    }

    private fun effective(stack: ItemStack, type: ResourceLocation, session: PlaySession): Any? =
        org.libreblock.input.interaction.InteractionComponents[stack, type, session.registries]

    private fun absorbSlots(session: PlaySession, stack: ItemStack, items: Array<ItemStack?>) {
        val templates = effective(stack, CONTAINER, session) as? List<*> ?: return
        for (slot in items.indices) {
            items[slot] = templates.getOrNull(slot)?.let { stackTemplate(session, it as? ItemStackTemplate) }
        }
    }

    private fun stackTemplate(session: PlaySession, template: ItemStackTemplate?): ItemStack? {
        template ?: return null
        val item = session.registries.item.getOrNull(template.item) ?: return null
        if (template.count <= 0) return null
        return ItemStack(item, template.count, components = template.components)
    }

    private fun absorbSignSide(session: PlaySession, side: SignBlockEntity.SignTextProperties, value: Any?) {
        val map = value as? Map<*, *> ?: return
        val color = DyeColors.entries.getOrNull((map["color"] as? Number)?.toInt() ?: 0) ?: DyeColors.BLACK
        val glowing = (map["has_glowing_text"] as? Boolean) == true || (map["has_glowing_text"] as? Number)?.toInt() == 1
        side.update(color.name.lowercase(), glowing)
        val messages = map["messages"] as? List<*>
        val filtered = map["filtered_messages"] as? List<*>
        for (index in 0 until SignBlockEntity.LINES) {
            val message = messages?.getOrNull(index)
            side.text[index] = if (message != null) text(session, message) else EmptyComponent
            val filteredMessage = if (filtered == null) message else filtered.getOrNull(index)
            side.filtered[index] = if (filteredMessage != null) text(session, filteredMessage) else EmptyComponent
        }
        side.changed()
    }

    private fun text(session: PlaySession, value: Any?): ChatComponent =
        if (value == null) EmptyComponent else ChatComponent.ofTree(value, session.languageView, null, false)
}
