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

package org.libreblock.commands.arguments

import org.libreblock.assets.session.packRevision
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.registries.blocks.registry.codec.BlockStateDataCodec
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.gui.rendering.post.PostEffectParser
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ChatModes
import java.util.WeakHashMap

class SessionRegistryView(
    private val session: PlaySession,
) : CommandRegistryView {

    private fun lookupRegistry(registry: ResourceLocation): AbstractRegistry<*>? {
        if (registry == DIMENSION) return null
        session.registries[registry]?.let { return it }
        return when (registry) {
            CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY -> session.registries.dataComponentType
            minecraft("attribute") -> session.registries.attribute
            minecraft("menu") -> session.registries.containerType
            minecraft("game_event") -> session.registries.gameEvent
            else -> if (registry.namespace == Namespaces.MINECRAFT) BuiltinRegistries.find(registry.path)?.registry else null
        }
    }

    override fun hasLookupRegistry(registry: ResourceLocation): Boolean {
        if (registry in session.registries.synced || registry == GAME_RULE) return true
        val reg = lookupRegistry(registry) ?: return false
        return reg.size > 0
    }

    override fun elementIds(registry: ResourceLocation): Collection<ResourceLocation> {
        val all = fullElementIds(registry)
        if (registry !in FeatureFlags.FILTERED) return all
        val enabled = session.features
        return all.filter { FeatureFlags.visible(registry, it, enabled) }
    }

    override fun fullElementIds(registry: ResourceLocation): Collection<ResourceLocation> {
        session.registries.synced[registry]?.let { if (it.isNotEmpty()) return it.map { entry -> entry.first } }
        if (registry == GAME_RULE) return GameRules.RULES.map { it.identifier }
        val reg = lookupRegistry(registry) ?: return emptyList()
        val out = mutableListOf<ResourceLocation>()
        for (entry in reg) {
            when (entry) {
                is Identified -> out += entry.identifier
                is ResourceLocation -> out += entry
            }
        }
        return out
    }

    override fun tagIds(registry: ResourceLocation): Collection<ResourceLocation> {
        val list = session.tags[registry] ?: session.legacyTags[registry]
        // a list holds only the tags of registries with objects
        return (list?.identifiers ?: emptySet()) + (session.tags.ids[registry]?.keys ?: emptySet())
    }

    override fun blockProperties(blockId: ResourceLocation): Map<String, List<String>>? {
        val block = session.registries.block[blockId] ?: return null
        val manager = block.states as? PropertyStateManager ?: return emptyMap()
        val out = linkedMapOf<String, List<String>>()
        for ((prop, values) in manager.properties) {
            out[prop.name] = values.map { manager.name(prop, it) }
        }
        return out
    }

    override fun blockDefaultProperties(blockId: ResourceLocation): Map<String, String>? {
        val block = session.registries.block[blockId] ?: return null
        return BlockStateDataCodec.properties(block.states.default)
    }

    override fun blockHasBlockEntity(blockId: ResourceLocation): Boolean {
        val block = session.registries.block[blockId] ?: return false
        return block is BlockWithEntity<*> || BlockEntityTypes.typeOf(block.identifier) != null
    }

    override fun blockTagBlocks(tagId: ResourceLocation): Collection<ResourceLocation>? {
        val tagList = session.tags[CommandRegistryView.BLOCK_REGISTRY]
            ?: session.legacyTags[CommandRegistryView.BLOCK_REGISTRY]
            ?: return null
        val tag = tagList[tagId] ?: return null
        return tag.map { it.identifier }
    }

    override fun entityTypeName(id: ResourceLocation): ChatComponent? {
        val entityType = session.registries.entityType[id] ?: return TextComponent(id.toString())
        val key = entityType.translationKey ?: return TextComponent(id.toString())
        return try {
            session.language.forceTranslate(key)
        } catch (_: Throwable) {
            TextComponent(id.toString())
        }
    }

    override fun summonableEntityTypes(): List<Pair<ResourceLocation, ChatComponent?>> {
        val out = mutableListOf<Pair<ResourceLocation, ChatComponent?>>()
        for (entityType in session.registries.entityType) {
            if (!entityType.summonable || !FeatureFlags.visible(CommandRegistryView.ENTITY_TYPE_REGISTRY, entityType.identifier, session.features)) continue
            out += entityType.identifier to entityTypeName(entityType.identifier)
        }
        return out
    }

    private companion object {
        val GAME_RULE = minecraft("game_rule")
        val DIMENSION = minecraft("dimension")
    }
}

object SessionCommandContexts {
    private val postEffectCache = WeakHashMap<PlaySession, Pair<Any, Collection<ResourceLocation>>>()

    fun create(session: PlaySession, restricted: Boolean = false): CommandParseContext {
        val registries = SessionRegistryView(session)
        if (restricted) return CommandParseContext.restricted(registries)
        return CommandParseContext.normal(
            playerPermissionLevel = {
                try {
                    session.player.permissionLevel
                } catch (_: Throwable) {
                    null
                }
            },
            registries = registries,
            onlinePlayerNames = { session.tabList.exclusive { session.tabList.name.keys.toList() } },
            customChatCompletions = { session.customChatCompletions.snapshot() },
            availableSounds = { session.world.audio?.knownSounds() ?: emptySet() },
            postEffects = { postEffectIds(session) },
            knownDimensions = { session.knownDimensions },
            scoreboardTeams = {
                session.scoreboard.teams.lock.acquire()
                try {
                    session.scoreboard.teams.keys.toList()
                } finally {
                    session.scoreboard.teams.lock.release()
                }
            },
            targetedBlockPos = {
                val target = session.camera.target.target as? BlockTarget
                target?.blockPosition?.let { intArrayOf(it.x, it.y, it.z) }
            },
            targetedHitPos = {
                val target = session.camera.target.target as? BlockTarget
                target?.position?.let { doubleArrayOf(it.x, it.y, it.z) }
            },
            targetedEntityUuid = {
                val target = session.camera.target.target as? EntityTarget
                target?.entity?.uuid
            },
            canSendCommands = { session.profiles.gui.chat.chatMode != ChatModes.NOTHING },
            canSendMessages = { session.profiles.gui.chat.chatMode == ChatModes.EVERYTHING },
            translate = { key -> try { session.language.forceTranslate(minecraft(key)) } catch (_: Throwable) { null } },
        )
    }

    private fun postEffectIds(session: PlaySession): Collection<ResourceLocation> {
        val assets = session.assetsOrNull ?: return emptyList()
        val revision = assets.packRevision
        synchronized(postEffectCache) {
            postEffectCache[session]?.let { (cachedRevision, ids) ->
                if (cachedRevision === revision) return ids
            }
        }
        val ids = assets.listAssets("post_effect/", ".json").mapNotNull { path ->
            val json = try {
                assets.getOrNull(path)?.use { it.reader().use { reader -> reader.readText() } }
            } catch (_: Exception) {
                null
            } ?: return@mapNotNull null
            try {
                PostEffectParser.parse(json)
            } catch (_: Exception) {
                return@mapNotNull null
            }
            ResourceLocation(path.namespace, path.path.removePrefix("post_effect/").removeSuffix(".json"))
        }.toCollection(LinkedHashSet())
        synchronized(postEffectCache) { postEffectCache[session] = revision to ids }
        return ids
    }
}
