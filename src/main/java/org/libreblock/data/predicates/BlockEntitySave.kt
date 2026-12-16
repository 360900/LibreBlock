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

package org.libreblock.data.predicates

import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityNbt
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.entities.block.BeaconBlockEntity
import org.libreblock.data.entities.block.BeehiveBlockEntity
import org.libreblock.data.entities.block.CalibratedSculkSensorBlockEntity
import org.libreblock.data.entities.block.CampfireBlockEntity
import org.libreblock.data.entities.block.ConduitBlockEntity
import org.libreblock.data.entities.block.CreakingHeartBlockEntity
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.EnchantingTableBlockEntity
import org.libreblock.data.entities.block.EndGatewayBlockEntity
import org.libreblock.data.entities.block.JigsawBlockEntity
import org.libreblock.data.entities.block.MobSpawnerBlockEntity
import org.libreblock.data.entities.block.sulfur.PotentSulfurBlockEntity
import org.libreblock.data.entities.block.SculkCatalystBlockEntity
import org.libreblock.data.entities.block.SculkSensorBlockEntity
import org.libreblock.data.entities.block.SculkShriekerBlockEntity
import org.libreblock.data.entities.block.ShelfBlockEntity
import org.libreblock.data.entities.block.BrushableBlockEntity
import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.entities.block.container.BrewingStandBlockEntity
import org.libreblock.data.entities.block.container.ChiseledBookshelfBlockEntity
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.entities.block.container.CrafterBlockEntity
import org.libreblock.data.entities.block.container.FurnaceBlockEntity
import org.libreblock.data.entities.block.container.HopperBlockEntity
import org.libreblock.data.entities.block.container.LecternBlockEntity
import org.libreblock.data.entities.block.container.storage.EnderChestBlockEntity
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.block.jukebox.JukeboxBlockEntity
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.test.TestBlockBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.entities.block.trial.TrialSpawnerBlockEntity
import org.libreblock.data.entities.block.vault.VaultBlockEntity
import org.libreblock.data.entities.block.ComparatorBlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.HashNode
import org.libreblock.protocol.protocol.buffers.codec.TextDataForm
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.UUID

/** The block entity client save used by NBT predicates (spec `block/adventure-predicates`, Client save used by NBT). */
object BlockEntitySave {
    private val NO_DATA_FORM = setOf("minecraft:creative_slot_lock", "minecraft:additional_trade_cost", "minecraft:map_post_processing")
    private val SORTED_SLOTS = listOf("mainhand", "offhand", "feet", "legs", "chest", "head", "body", "saddle")

    fun save(session: PlaySession, entity: BlockEntity): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        val type = entity.typeOrNull()?.identifier
            ?: BlockEntityTypes.typeOf(entity.state.block.identifier)?.identifier
            ?: entity.state.block.identifier
        out["id"] = type.toString()
        out["x"] = entity.position.x
        out["y"] = entity.position.y
        out["z"] = entity.position.z
        val components = LinkedHashMap<String, Any>()
        for ((id, value) in entity.components.added) {
            if (id.toString() in NO_DATA_FORM) continue
            try {
                val normalized = normalizeNbt(value) ?: emptyMap<String, Any>()
                components[id.toString()] = normalized
            } catch (error: Throwable) {
                Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not save block entity component $id: $error" }
            }
        }
        out["components"] = components
        try {
            saveFields(session, entity, out)
        } catch (error: Throwable) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not save block entity ${type} at ${entity.position}: $error" }
        }
        return out
    }

    fun saveFields(session: PlaySession, entity: BlockEntity, out: MutableMap<String, Any>) {
        when (entity) {
            is LecternBlockEntity -> {
                val book = entity.book
                if (book != null) {
                    out["Book"] = itemStackNbt(session, book)
                    out["Page"] = entity.page
                }
            }

            is EnderChestBlockEntity -> Unit
            is FurnaceBlockEntity -> {
                saveContainer(session, entity, out)
                out["cooking_time_spent"] = entity.cookingTimeSpent
                out["cooking_total_time"] = entity.cookingTotalTime
                out["lit_time_remaining"] = entity.litTimeRemaining
                out["lit_total_time"] = entity.litTotalTime
                out["speed_multiplier"] = entity.speedMultiplier
                out["RecipesUsed"] = LinkedHashMap<String, Any>().also { map ->
                    for ((recipe, count) in entity.recipesUsed) map[AdventurePredicates.normalizeIdentifier(recipe) ?: recipe] = count
                }
            }

            is BrewingStandBlockEntity -> {
                saveContainer(session, entity, out)
                out["BrewTime"] = entity.brewTime
                out["total_brew_time"] = entity.totalBrewTime
                out["Fuel"] = entity.fuel
                out["total_fuel"] = entity.totalFuel
                out["speed_multiplier"] = entity.speedMultiplier
            }

            is CrafterBlockEntity -> {
                saveContainer(session, entity, out)
                out["crafting_ticks_remaining"] = entity.craftingTicksRemaining
                out["triggered"] = entity.triggered
                out["disabled_slots"] = entity.disabledSlots.sorted().toIntArray()
            }

            is ChiseledBookshelfBlockEntity -> {
                saveContainer(session, entity, out)
                out["last_interacted_slot"] = entity.lastInteractedSlot
            }

            is HopperBlockEntity -> {
                saveContainer(session, entity, out)
                out["TransferCooldown"] = entity.transferCooldown
            }

            is ContainerBlockEntity -> saveContainer(session, entity, out)
            is CampfireBlockEntity -> {
                out["Items"] = itemsNbt(session, entity.items.asList())
                out["CookingTimes"] = entity.cookingTimes.copyOf()
                out["CookingTotalTimes"] = entity.cookingTotalTimes.copyOf()
            }

            is ShelfBlockEntity -> {
                out["Items"] = itemsNbt(session, entity.items.asList())
                out["align_items_to_bottom"] = bool(entity.alignToBottom)
            }

            is JukeboxBlockEntity -> {
                entity.item?.let { out["RecordItem"] = itemStackNbt(session, it) }
                if (entity.song != null) out["ticks_since_song_started"] = entity.elapsed
                entity.playlistPosition?.let { out["playlist_position"] = it }
            }

            is DecoratedPotBlockEntity -> {
                if (entity.sherds.isNotEmpty()) {
                    val map = LinkedHashMap<String, Any>()
                    for (side in listOf("back", "left", "right", "front")) entity.sherds[side]?.let { map[side] = AdventurePredicates.normalizeIdentifier(it) ?: it }
                    if (map.isNotEmpty()) out["sherds"] = map
                }
                val lootTable = entity.lootTable
                val item = entity.item
                if (lootTable != null) {
                    out["LootTable"] = AdventurePredicates.normalizeIdentifier(lootTable) ?: lootTable
                    if (entity.lootTableSeed != 0L) out["LootTableSeed"] = entity.lootTableSeed
                } else if (item != null) {
                    out["item"] = itemStackNbt(session, item)
                }
            }

            is BrushableBlockEntity -> {
                val lootTable = entity.lootTable
                val item = entity.item
                if (lootTable != null) {
                    out["LootTable"] = AdventurePredicates.normalizeIdentifier(lootTable) ?: lootTable
                    if (entity.lootTableSeed != 0L) out["LootTableSeed"] = entity.lootTableSeed
                } else if (item != null) {
                    out["item"] = itemStackNbt(session, item)
                }
            }

            is MobSpawnerBlockEntity -> {
                out["Delay"] = entity.delay.toShort()
                out["MinSpawnDelay"] = entity.minSpawnDelay.toShort()
                out["MaxSpawnDelay"] = entity.maxSpawnDelay.toShort()
                out["SpawnCount"] = entity.spawnCount.toShort()
                out["MaxNearbyEntities"] = entity.maxNearbyEntities.toShort()
                out["RequiredPlayerRange"] = entity.requiredPlayerRange.toShort()
                out["SpawnRange"] = entity.spawnRange.toShort()
                entity.nextSpawnData?.model?.let { out["SpawnData"] = it.toNbt() }
                out["SpawnPotentials"] = entity.potentials.map { potential ->
                    linkedMapOf<String, Any>(
                        "data" to (potential.data.model?.toNbt() ?: emptyMap<String, Any>()),
                        "weight" to potential.weight,
                    )
                }
            }

            is TrialSpawnerBlockEntity -> {
                val active = entity.state.properties.entries.firstOrNull { it.key.name == "trial_spawner_state" }?.value?.toString()?.lowercase() == "active"
                if (active) out["next_mob_spawns_at"] = entity.nextMobSpawnsAt
                entity.nextSpawnData?.model?.let { out["spawn_data"] = it.toNbt() }
                out["registered_players"] = entity.registeredPlayers.map(::uuidNbt)
                out["current_mobs"] = entity.currentMobs.map(::uuidNbt)
                out["cooldown_ends_at"] = entity.cooldownEndsAt
                out["total_mobs_spawned"] = entity.totalMobsSpawned
                entity.ejectingLootTable?.let { out["ejecting_loot_table"] = AdventurePredicates.normalizeIdentifier(it) ?: it }
                out["target_cooldown_length"] = entity.targetCooldownLength
                out["required_player_range"] = entity.requiredPlayerRange
                configNbt(entity.normalConfig)?.let { out["normal_config"] = it }
                configNbt(entity.ominousConfig)?.let { out["ominous_config"] = it }
            }

            is VaultBlockEntity -> {
                out["shared_data"] = vaultSharedNbt(session, entity.shared)
                out["config"] = vaultConfigNbt(session, entity.config)
                out["server_data"] = vaultServerNbt(session, entity.serverData, entity.totalEjectionsNeeded)
            }

            is BeaconBlockEntity -> {
                entity.primaryEffect?.let { out["primary_effect"] = it.toString() }
                entity.secondaryEffect?.let { out["secondary_effect"] = it.toString() }
                out["Levels"] = entity.levels
                entity.customName?.let { out["CustomName"] = textNbt(it) }
                entity.lock?.let { lock -> normalizeNbt(lock)?.let { out["lock"] = it } }
            }

            is EnchantingTableBlockEntity -> {
                entity.customName?.let { out["CustomName"] = textNbt(it) }
            }

            is SignBlockEntity -> {
                out["front_text"] = signSideNbt(session, entity.front)
                out["back_text"] = signSideNbt(session, entity.back)
                out["is_waxed"] = bool(entity.waxed)
                if (entity.allowOpFeatures) out["allow_op_features"] = bool(true)
            }

            is BannerBlockEntity -> {
                if (entity.patterns.isNotEmpty()) {
                    out["patterns"] = entity.patterns.map { layer ->
                        linkedMapOf<String, Any>(
                            "pattern" to bannerPatternNbt(session, layer),
                            "color" to layer.color.name.lowercase(),
                        )
                    }
                }
                entity.customName?.let { out["CustomName"] = textNbt(it) }
            }

            is SkullBlockEntity -> {
                entity.profile?.let { profile -> normalizeNbt(profile)?.let { out["profile"] = it } }
                entity.noteBlockSound?.let { out["note_block_sound"] = it }
                entity.customName?.let { out["custom_name"] = textNbt(it) }
            }

            is ComparatorBlockEntity -> {
                out["OutputSignal"] = entity.outputSignal
            }

            is CommandBlockEntity -> {
                out["Command"] = entity.command
                out["SuccessCount"] = entity.successCount
                entity.customName?.let { out["CustomName"] = textNbt(it) }
                out["TrackOutput"] = bool(entity.trackOutput)
                if (entity.trackOutput) entity.lastOutput?.let { out["LastOutput"] = textNbt(it) }
                out["UpdateLastExecution"] = bool(entity.updateLastExecution)
                if (entity.updateLastExecution && entity.lastExecution != -1L) out["LastExecution"] = entity.lastExecution
                out["powered"] = bool(entity.powered)
                out["conditionMet"] = bool(entity.conditionMet)
                out["auto"] = bool(entity.auto)
            }

            is EndGatewayBlockEntity -> {
                out["Age"] = entity.age
                entity.exitPortal?.let { out["exit_portal"] = it.copyOf() }
                if (entity.exactTeleport) out["ExactTeleport"] = bool(true)
            }

            is StructureBlockEntity -> {
                out["name"] = entity.name
                out["author"] = entity.author
                out["metadata"] = entity.metadata
                out["posX"] = entity.posX
                out["posY"] = entity.posY
                out["posZ"] = entity.posZ
                out["sizeX"] = entity.sizeX
                out["sizeY"] = entity.sizeY
                out["sizeZ"] = entity.sizeZ
                out["rotation"] = entity.rotation.name
                out["mirror"] = entity.mirror.name
                out["mode"] = entity.mode.name
                out["ignoreEntities"] = bool(entity.ignoreEntities)
                out["strict"] = bool(entity.strict)
                out["powered"] = bool(entity.powered)
                out["showair"] = bool(entity.showAir)
                out["showboundingbox"] = bool(entity.showBoundingBox)
                out["integrity"] = entity.integrity
                out["seed"] = entity.seed
            }

            is TestBlockBlockEntity -> {
                out["mode"] = entity.mode.name.lowercase()
                out["message"] = entity.message
                out["powered"] = bool(entity.powered)
            }

            is TestInstanceBlockBlockEntity -> {
                val data = LinkedHashMap<String, Any>()
                entity.test?.let { data["test"] = AdventurePredicates.normalizeIdentifier(it) ?: it }
                data["size"] = entity.size.copyOf()
                data["rotation"] = testRotationName(entity.rotation)
                data["ignore_entities"] = bool(entity.ignoreEntities)
                data["status"] = entity.status.name.lowercase()
                entity.errorMessage?.let { data["error_message"] = textNbt(it) }
                out["data"] = data
                if (entity.errors.isNotEmpty()) {
                    out["errors"] = entity.errors.map { error ->
                        linkedMapOf<String, Any>(
                            "pos" to error.position.copyOf(),
                            "text" to (error.text?.let(::textNbt) ?: ""),
                        )
                    }
                }
            }

            is JigsawBlockEntity -> {
                out["name"] = AdventurePredicates.normalizeIdentifier(entity.name) ?: entity.name
                out["target"] = AdventurePredicates.normalizeIdentifier(entity.target) ?: entity.target
                out["pool"] = AdventurePredicates.normalizeIdentifier(entity.pool) ?: entity.pool
                out["final_state"] = entity.finalState
                out["joint"] = entity.joint
                out["placement_priority"] = entity.placementPriority
                out["selection_priority"] = entity.selectionPriority
            }

            is PistonBlockEntity -> {
                out["blockState"] = blockStateNbt(entity.movedState)
                out["facing"] = entity.facing.ordinal.toByte()
                out["progress"] = entity.previousProgress
                out["extending"] = bool(entity.extending)
                out["source"] = bool(entity.source)
            }

            is ConduitBlockEntity -> {
                entity.target?.let { target -> uuidNbt(target)?.let { out["Target"] = it } }
            }

            is CreakingHeartBlockEntity -> {
                entity.creaking?.let { value -> uuidNbt(value)?.let { out["creaking"] = it } }
            }

            is BeehiveBlockEntity -> {
                out["bees"] = entity.bees.map { bee ->
                    val map = LinkedHashMap<String, Any>()
                    bee.entityData?.let { map["entity_data"] = normalizeNbt(it) ?: emptyMap<String, Any>() }
                    map["ticks_in_hive"] = bee.ticksInHive
                    map["min_ticks_in_hive"] = bee.minTicksInHive
                    map
                }
                entity.flowerPosition?.let { out["flower_pos"] = it.copyOf() }
            }

            is SculkSensorBlockEntity -> {
                out["last_vibration_frequency"] = entity.lastVibrationFrequency
                out["listener"] = entity.listenerData.toNbt()
            }

            is CalibratedSculkSensorBlockEntity -> {
                out["last_vibration_frequency"] = entity.lastVibrationFrequency
                out["listener"] = entity.listenerData.toNbt()
            }

            is SculkShriekerBlockEntity -> {
                out["warning_level"] = entity.warningLevel
                out["listener"] = entity.listenerData.toNbt()
            }

            is SculkCatalystBlockEntity -> {
                out["cursors"] = entity.cursors.map { cursor -> cursor.toNbt() }
            }

            is PotentSulfurBlockEntity -> {
                out["countdown"] = entity.countdown
            }

            else -> Unit
        }
    }

    private fun saveContainer(session: PlaySession, entity: ContainerBlockEntity, out: MutableMap<String, Any>) {
        entity.lock?.let { lock -> normalizeNbt(lock)?.let { out["lock"] = it } }
        entity.customName?.let { out["CustomName"] = textNbt(it) }
        val lootTable = entity.lootTable
        if (entity.lootCapable && lootTable != null) {
            out["LootTable"] = AdventurePredicates.normalizeIdentifier(lootTable) ?: lootTable
            if (entity.lootTableSeed != 0L) out["LootTableSeed"] = entity.lootTableSeed
            return
        }
        val items = itemsNbt(session, entity.items.asList())
        if (items.isNotEmpty() || entity !is ShulkerBoxBlockEntity) out["Items"] = items
    }

    fun itemsNbt(session: PlaySession, items: List<ItemStack?>): List<Map<String, Any>> {
        val out = ArrayList<Map<String, Any>>()
        for ((slot, stack) in items.withIndex()) {
            if (stack == null) continue
            val map = LinkedHashMap(itemStackNbt(session, stack))
            map["Slot"] = slot.toByte()
            out += map
        }
        return out
    }

    fun itemStackNbt(session: PlaySession, stack: ItemStack): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        out["id"] = stack.item.identifier.toString()
        out["count"] = stack.count
        val patch = patchNbt(session, stack.components)
        if (patch.isNotEmpty()) out["components"] = patch
        return out
    }

    fun itemTemplateNbt(session: PlaySession, template: ItemStackTemplate): Map<String, Any> {
        val item = session.registries.item.getOrNull(template.item)
        val out = LinkedHashMap<String, Any>()
        if (item != null) out["id"] = item.identifier.toString() else out["id"] = template.item.toString()
        out["count"] = template.count
        val patch = patchNbt(session, template.components)
        if (patch.isNotEmpty()) out["components"] = patch
        return out
    }

    private fun patchNbt(session: PlaySession, components: ItemComponents): Map<String, Any> {
        val patch = LinkedHashMap<String, Any>()
        for ((type, value) in components.added) {
            if (type.toString() in NO_DATA_FORM) continue
            val converted = if (components.dataForm) normalizeNbt(value) ?: emptyMap<String, Any>() else componentValueNbt(session, type, value) ?: continue
            patch[type.toString()] = converted
        }
        for (type in components.removed) {
            if (type.toString() in NO_DATA_FORM) continue
            patch["!${type}"] = emptyMap<String, Any>()
        }
        return patch
    }

    /** A component value in NBT data form using the registry-aware data form conversion. */
    fun componentValueNbt(session: PlaySession, type: ResourceLocation, value: Any?, dataForm: Boolean = false): Any? {
        if (dataForm) return normalizeNbt(value)
        return try {
            val node = ComponentDataForm.of(type, value, session.registries) ?: return null
            hashNodeNbt(node)
        } catch (error: Throwable) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not encode component $type: $error" }
            null
        }
    }

    private fun hashNodeNbt(node: HashNode): Any = when (node) {
        HashNode.Empty -> emptyMap<String, Any>()
        is HashNode.MapNode -> LinkedHashMap<String, Any>().also { out ->
            for ((key, value) in node.entries) {
                val name = (key as? HashNode.StringNode)?.value ?: continue
                out[name] = hashNodeNbt(value)
            }
        }

        is HashNode.ListNode -> node.elements.map(::hashNodeNbt)
        is HashNode.ByteNode -> node.value
        is HashNode.ShortNode -> node.value
        is HashNode.IntNode -> node.value
        is HashNode.LongNode -> node.value
        is HashNode.FloatNode -> node.value
        is HashNode.DoubleNode -> node.value
        is HashNode.StringNode -> node.value
        is HashNode.BooleanNode -> bool(node.value)
        is HashNode.ByteListNode -> node.value
        is HashNode.IntListNode -> node.value
        is HashNode.LongListNode -> node.value
    }

    fun normalizeNbt(value: Any?): Any? = when (value) {
        null -> null
        is Boolean -> bool(value)
        is Unit -> emptyMap<String, Any>()
        is Map<*, *> -> LinkedHashMap<String, Any>().also { out ->
            for ((key, child) in value) {
                val normalized = normalizeNbt(child) ?: continue
                out[key.toString()] = normalized
            }
        }

        is List<*> -> value.mapNotNull { normalizeNbt(it) }
        is Array<*> -> value.mapNotNull { normalizeNbt(it) }
        is UUID -> uuidInts(value)
        is Codecs.IdSet -> if (value.tag != null) "#${value.tag}" else value.ids?.toList() ?: emptyList<Any>()
        is Codecs.IdOr<*> -> if (value.id >= 0) value.id else normalizeNbt(value.value)
        else -> value
    }

    private fun textNbt(component: ChatComponent): Any = normalizeNbt(TextDataForm.of(component.toNbt())) ?: ""

    private fun signSideNbt(session: PlaySession, side: SignBlockEntity.SignTextProperties): Map<String, Any> {
        val messages = side.text.map { textNbt(it) }
        val filtered = side.filtered.map { textNbt(it) }
        val out = LinkedHashMap<String, Any>()
        out["messages"] = messages
        if (!sameTextArrays(messages, filtered)) out["filtered_messages"] = filtered
        out["color"] = side.dye.name.lowercase()
        out["has_glowing_text"] = bool(side.glowing)
        return out
    }

    private fun sameTextArrays(a: List<Any>, b: List<Any>): Boolean {
        if (a.size != b.size) return false
        for (index in a.indices) if (!AdventurePredicates.exactNbt(a[index], b[index])) return false
        return true
    }

    private fun bannerPatternNbt(session: PlaySession, layer: BannerBlockEntity.Layer): Any {
        val holder = layer.holder
        if (holder != null) {
            return when (holder) {
                is Map<*, *> -> normalizeNbt(holder) ?: emptyMap<String, Any>()
                is Number -> session.registries.bannerPattern.getOrNull(holder.toInt())?.toString() ?: holder.toString()
                is Codecs.IdOr<*> -> if (holder.id >= 0) {
                    session.registries.bannerPattern.getOrNull(holder.id)?.toString() ?: holder.id
                } else {
                    normalizeNbt(holder.value) ?: emptyMap<String, Any>()
                }

                else -> AdventurePredicates.normalizeIdentifier(holder.toString()) ?: holder.toString()
            }
        }
        return AdventurePredicates.normalizeIdentifier(layer.pattern) ?: layer.pattern
    }

    private fun configNbt(config: TrialSpawnerBlockEntity.Config): Map<String, Any>? {
        val map = LinkedHashMap<String, Any>()
        if (config.spawnRange != 4) map["spawn_range"] = config.spawnRange
        if (config.ticksBetweenSpawn != 40) map["ticks_between_spawn"] = config.ticksBetweenSpawn
        if (!floatEquals(config.totalMobs, 6.0f)) map["total_mobs"] = config.totalMobs
        if (!floatEquals(config.simultaneousMobs, 2.0f)) map["simultaneous_mobs"] = config.simultaneousMobs
        if (!floatEquals(config.totalMobsAddedPerPlayer, 2.0f)) map["total_mobs_added_per_player"] = config.totalMobsAddedPerPlayer
        if (!floatEquals(config.simultaneousMobsAddedPerPlayer, 1.0f)) map["simultaneous_mobs_added_per_player"] = config.simultaneousMobsAddedPerPlayer
        if (config.spawnPotentials.isNotEmpty()) {
            map["spawn_potentials"] = config.spawnPotentials.map { potential ->
                linkedMapOf<String, Any>("data" to (potential.data.model?.toNbt() ?: emptyMap<String, Any>()), "weight" to potential.weight)
            }
        }
        if (config.lootTablesToEject != TrialSpawnerBlockEntity.DEFAULT_LOOT_TABLES) {
            map["loot_tables_to_eject"] = config.lootTablesToEject.map { entry ->
                linkedMapOf<String, Any>("data" to entry.lootTable, "weight" to entry.weight)
            }
        }
        if (config.itemsToDropWhenOminous != TrialSpawnerBlockEntity.DEFAULT_ITEMS_TO_DROP) {
            map["items_to_drop_when_ominous"] = config.itemsToDropWhenOminous
        }
        return map.ifEmpty { null }
    }

    private fun vaultSharedNbt(session: PlaySession, shared: VaultBlockEntity.Shared): Map<String, Any> {
        val map = LinkedHashMap<String, Any>()
        shared.displayItem?.let { map["display_item"] = itemStackNbt(session, it) }
        if (shared.connectedPlayers.isNotEmpty()) map["connected_players"] = shared.connectedPlayers.map(::uuidNbt)
        if (shared.range != 4.5) map["connected_particles_range"] = shared.range
        return map
    }

    private fun vaultConfigNbt(session: PlaySession, config: VaultBlockEntity.Config): Map<String, Any> {
        val map = LinkedHashMap<String, Any>()
        if (config.lootTable != VaultBlockEntity.DEFAULT_LOOT_TABLE) map["loot_table"] = config.lootTable
        if (config.activationRange != 4.0) map["activation_range"] = config.activationRange
        if (config.deactivationRange != 4.5) map["deactivation_range"] = config.deactivationRange
        config.keyItem?.let { map["key_item"] = itemStackNbt(session, it) }
        config.overrideLootTable?.let { map["override_loot_table_to_display"] = it }
        return map
    }

    private fun vaultServerNbt(session: PlaySession, data: VaultBlockEntity.ServerData, totalEjectionsNeeded: Int): Map<String, Any> {
        val map = LinkedHashMap<String, Any>()
        if (data.rewardedPlayers.isNotEmpty()) map["rewarded_players"] = data.rewardedPlayers.map(::uuidNbt)
        if (data.resumeAt != 0L) map["state_updating_resumes_at"] = data.resumeAt
        if (data.itemsToEject.isNotEmpty()) map["items_to_eject"] = data.itemsToEject.map { itemStackNbt(session, it) }
        if (totalEjectionsNeeded != 0) map["total_ejections_needed"] = totalEjectionsNeeded
        return map
    }

    private fun blockStateNbt(state: BlockState?): Any {
        val actual = state ?: return mapOf("id" to "minecraft:air")
        val out = LinkedHashMap<String, Any>()
        out["id"] = actual.block.identifier.toString()
        if (actual.properties.isNotEmpty()) {
            val manager = actual.block.states as? org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
            val properties = LinkedHashMap<String, Any>()
            for ((property, value) in actual.properties.entries.sortedBy { it.key.name }) {
                properties[property.name] = manager?.name(property, value) ?: value.toString().lowercase()
            }
            out["properties"] = properties
        }
        return out
    }

    private fun testRotationName(rotation: TestInstanceBlockBlockEntity.Rotation) = when (rotation) {
        TestInstanceBlockBlockEntity.Rotation.NONE -> "none"
        TestInstanceBlockBlockEntity.Rotation.CLOCKWISE_90 -> "clockwise_90"
        TestInstanceBlockBlockEntity.Rotation.CLOCKWISE_180 -> "180"
        TestInstanceBlockBlockEntity.Rotation.COUNTERCLOCKWISE_90 -> "counterclockwise_90"
    }

    private fun bool(value: Boolean): Byte = if (value) 1 else 0
    fun floatEquals(a: Float, b: Float) = a.toRawBits() == b.toRawBits() || (a.isNaN() && b.isNaN())
    fun uuidInts(uuid: UUID): IntArray {
        val msb = uuid.mostSignificantBits
        val lsb = uuid.leastSignificantBits
        return intArrayOf((msb ushr 32).toInt(), msb.toInt(), (lsb ushr 32).toInt(), lsb.toInt())
    }

    private fun uuidNbt(value: Any): Any? = when (value) {
        is UUID -> uuidInts(value)
        is IntArray -> if (value.size == 4) value.copyOf() else null
        is String -> try {
            uuidInts(UUID.fromString(value))
        } catch (error: IllegalArgumentException) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Invalid UUID string in block entity save: $value ($error)" }
            null
        }
        is List<*> -> if (value.size == 4 && value.all { it is Number }) IntArray(4) { (value[it] as Number).toInt() } else null
        else -> null
    }
}
