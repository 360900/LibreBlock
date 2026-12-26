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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import java.util.UUID

object CommandPermissions {
    const val RESTRICTED = "client/commands/restricted"
    const val ENTITY_SELECTORS = "commands/entity_selectors"
    const val SELECTOR_PERMISSION_LEVEL = 2
}

sealed interface CustomSuggestionSpec {
    data object AskServer : CustomSuggestionSpec
    data object AvailableSounds : CustomSuggestionSpec
    data object SummonableEntities : CustomSuggestionSpec
    data object PostEffects : CustomSuggestionSpec
    data class Literal(val values: List<String>) : CustomSuggestionSpec
}

data class SuggestionItem(
    val start: Int,
    val end: Int,
    val text: String,
    val tooltip: ChatComponent? = null,
    /** The value of a number, which is listed by value and not by its text. */
    val number: Int? = null,
)

sealed interface SuggestionResult {
    data class Local(val start: Int, val end: Int, val items: List<SuggestionItem>) : SuggestionResult
    data object AskServer : SuggestionResult

    companion object {
        val EMPTY = Local(0, 0, emptyList())
    }
}

class SuggestionCollector(
    val input: String,
    val start: Int,
) {
    val remaining: String = input.substring(minOf(start, input.length))
    val remainingLowercase: String = remaining.lowercase()
    private val items = linkedMapOf<String, SuggestionItem>()

    fun suggest(text: String, tooltip: ChatComponent? = null): SuggestionCollector {
        if (text == remaining) return this
        items.putIfAbsent(text, SuggestionItem(start, input.length, text, tooltip))
        return this
    }

    fun suggestAll(texts: Iterable<String>): SuggestionCollector {
        for (text in texts) suggest(text)
        return this
    }

    /** Suggests the values of a block property. */
    fun suggestValues(values: Iterable<String>): SuggestionCollector {
        for (value in values) {
            if (value != remaining) items.putIfAbsent(value, SuggestionItem(start, input.length, value, number = value.toIntOrNull()))
        }
        return this
    }

    fun createOffset(newStart: Int): SuggestionCollector = SuggestionCollector(input, newStart)

    fun build(): SuggestionResult.Local = SuggestionResult.Local(start, input.length, items.values.toList())

    fun isEmpty(): Boolean = items.isEmpty()
}

interface CommandArgumentType<T> {
    val isSignedMessage: Boolean get() = false

    fun parse(reader: BrigadierReader, context: CommandParseContext): T

    fun listSuggestions(
        context: CommandParseContext,
        builder: SuggestionCollector,
    ): SuggestionResult = builder.build()
}

interface CommandRegistryView {
    fun hasLookupRegistry(registry: ResourceLocation): Boolean = false
    /** The elements commands look up and list: feature-filtered (other/gaps-6 statement 9). */
    fun elementIds(registry: ResourceLocation): Collection<ResourceLocation> = emptyList()

    /** Every element, hidden ones included (other/gaps-6 statement 10). */
    fun fullElementIds(registry: ResourceLocation): Collection<ResourceLocation> = elementIds(registry)
    fun tagIds(registry: ResourceLocation): Collection<ResourceLocation> = emptyList()

    fun isPlaceholderRegistry(registry: ResourceLocation): Boolean =
        registry in DEFAULT_PLACEHOLDER_REGISTRIES || !hasLookupRegistry(registry)

    fun hasElementInParseGetters(registry: ResourceLocation, id: ResourceLocation): Boolean {
        if (hasLookupRegistry(registry)) return id in elementIds(registry)
        return isPlaceholderRegistry(registry)
    }

    fun hasTagInParseGetters(registry: ResourceLocation, id: ResourceLocation): Boolean {
        if (hasLookupRegistry(registry)) return id in tagIds(registry)
        return isPlaceholderRegistry(registry)
    }

    fun blockProperties(blockId: ResourceLocation): Map<String, List<String>>? = null
    fun blockDefaultProperties(blockId: ResourceLocation): Map<String, String>? = null
    fun blockHasBlockEntity(blockId: ResourceLocation): Boolean = false
    fun blockTagBlocks(tagId: ResourceLocation): Collection<ResourceLocation>? = null

    fun entityTypeExists(id: ResourceLocation): Boolean =
        hasLookupRegistry(ENTITY_TYPE_REGISTRY) && id in fullElementIds(ENTITY_TYPE_REGISTRY)

    fun entityTypeName(id: ResourceLocation): ChatComponent? = TextComponent(id.toString())
    fun summonableEntityTypes(): List<Pair<ResourceLocation, ChatComponent?>> =
        elementIds(ENTITY_TYPE_REGISTRY).map { it to entityTypeName(it) }

    fun nonTransientComponentTypes(): Collection<ResourceLocation> =
        elementIds(DATA_COMPONENT_TYPE_REGISTRY).filter { it.toString() !in TRANSIENT_COMPONENTS }

    fun allComponentTypes(): Collection<ResourceLocation> =
        elementIds(DATA_COMPONENT_TYPE_REGISTRY)

    fun dataComponentPredicateTypes(): Collection<ResourceLocation> =
        elementIds(DATA_COMPONENT_PREDICATE_TYPE_REGISTRY)

    fun statTypes(): Collection<ResourceLocation> = DEFAULT_STAT_TYPES

    fun statTypeValues(statType: ResourceLocation): Collection<ResourceLocation>? {
        val targetRegistry = STAT_TYPE_TO_REGISTRY[statType] ?: return null
        return if (hasLookupRegistry(targetRegistry)) fullElementIds(targetRegistry) else null
    }

    companion object {
        val BLOCK_REGISTRY = minecraft("block")
        val ITEM_REGISTRY = minecraft("item")
        val ENTITY_TYPE_REGISTRY = minecraft("entity_type")
        val PARTICLE_TYPE_REGISTRY = minecraft("particle_type")
        val DATA_COMPONENT_TYPE_REGISTRY = minecraft("data_component_type")
        val DATA_COMPONENT_PREDICATE_TYPE_REGISTRY = minecraft("data_component_predicate_type")
        val CUSTOM_STAT_REGISTRY = minecraft("custom_stat")

        val TRANSIENT_COMPONENTS = setOf(
            "minecraft:creative_slot_lock",
            "minecraft:additional_trade_cost",
            "minecraft:map_post_processing",
        )

        val DEFAULT_PLACEHOLDER_REGISTRIES = setOf(
            minecraft("dimension"),
            minecraft("loot_table"),
            minecraft("predicate"),
            minecraft("item_modifier"),
            minecraft("advancement"),
            minecraft("recipe"),
            minecraft("context_float_provider"),
            minecraft("context_int_provider"),
            minecraft("slot_source"),
            minecraft("worldgen/configured_feature"),
            minecraft("worldgen/placed_feature"),
            minecraft("worldgen/structure"),
            minecraft("worldgen/structure_set"),
            minecraft("worldgen/template_pool"),
            minecraft("worldgen/processor_list"),
            minecraft("worldgen/biome"),
            minecraft("worldgen/noise"),
            minecraft("worldgen/noise_settings"),
            minecraft("worldgen/density_function"),
            minecraft("worldgen/carver"),
            minecraft("worldgen/flat_level_generator_preset"),
            minecraft("worldgen/world_preset"),
            minecraft("worldgen/multi_noise_biome_source_parameter_list"),
        )

        val DEFAULT_STAT_TYPES = listOf(
            minecraft("mined"),
            minecraft("crafted"),
            minecraft("used"),
            minecraft("broken"),
            minecraft("picked_up"),
            minecraft("dropped"),
            minecraft("killed"),
            minecraft("killed_by"),
            minecraft("custom"),
        )

        val STAT_TYPE_TO_REGISTRY = mapOf(
            minecraft("mined") to BLOCK_REGISTRY,
            minecraft("crafted") to ITEM_REGISTRY,
            minecraft("used") to ITEM_REGISTRY,
            minecraft("broken") to ITEM_REGISTRY,
            minecraft("picked_up") to ITEM_REGISTRY,
            minecraft("dropped") to ITEM_REGISTRY,
            minecraft("killed") to ENTITY_TYPE_REGISTRY,
            minecraft("killed_by") to ENTITY_TYPE_REGISTRY,
            minecraft("custom") to CUSTOM_STAT_REGISTRY,
        )

        val EMPTY = object : CommandRegistryView {}
    }
}

class CommandParseContext(
    val permissionCheck: (String) -> Boolean,
    val registries: CommandRegistryView = CommandRegistryView.EMPTY,
    val onlinePlayerNames: () -> Collection<String> = { emptyList() },
    val customChatCompletions: () -> Collection<String> = { emptyList() },
    val availableSounds: () -> Collection<ResourceLocation> = { emptyList() },
    val postEffects: () -> Collection<ResourceLocation> = { emptyList() },
    val knownDimensions: () -> Collection<ResourceLocation> = { emptyList() },
    val scoreboardTeams: () -> Collection<String> = { emptyList() },
    val targetedBlockPos: () -> IntArray? = { null },
    val targetedHitPos: () -> DoubleArray? = { null },
    val targetedEntityUuid: () -> UUID? = { null },
    val canSendCommands: () -> Boolean = { true },
    val canSendMessages: () -> Boolean = { true },
    val translate: (String) -> ChatComponent? = { null },
) {
    fun hasPermission(permission: String): Boolean = permissionCheck(permission)
    fun canUseRestricted(): Boolean = hasPermission(CommandPermissions.RESTRICTED)
    fun canUseSelectors(): Boolean = hasPermission(CommandPermissions.ENTITY_SELECTORS)

    fun asRestricted(): CommandParseContext = CommandParseContext(
        permissionCheck = { false },
        registries = registries,
        onlinePlayerNames = onlinePlayerNames,
        customChatCompletions = customChatCompletions,
        availableSounds = availableSounds,
        postEffects = postEffects,
        knownDimensions = knownDimensions,
        scoreboardTeams = scoreboardTeams,
        targetedBlockPos = targetedBlockPos,
        targetedHitPos = targetedHitPos,
        targetedEntityUuid = targetedEntityUuid,
        canSendCommands = canSendCommands,
        canSendMessages = canSendMessages,
        translate = translate,
    )

    companion object {
        fun normal(
            playerPermissionLevel: () -> Int?,
            registries: CommandRegistryView = CommandRegistryView.EMPTY,
            onlinePlayerNames: () -> Collection<String> = { emptyList() },
            customChatCompletions: () -> Collection<String> = { emptyList() },
            availableSounds: () -> Collection<ResourceLocation> = { emptyList() },
            postEffects: () -> Collection<ResourceLocation> = { emptyList() },
            knownDimensions: () -> Collection<ResourceLocation> = { emptyList() },
            scoreboardTeams: () -> Collection<String> = { emptyList() },
            targetedBlockPos: () -> IntArray? = { null },
            targetedHitPos: () -> DoubleArray? = { null },
            targetedEntityUuid: () -> UUID? = { null },
            canSendCommands: () -> Boolean = { true },
            canSendMessages: () -> Boolean = { true },
            translate: (String) -> ChatComponent? = { null },
        ): CommandParseContext = CommandParseContext(
            permissionCheck = { permission ->
                when (permission) {
                    CommandPermissions.RESTRICTED -> true
                    CommandPermissions.ENTITY_SELECTORS -> {
                        val level = playerPermissionLevel()
                        level != null && level >= CommandPermissions.SELECTOR_PERMISSION_LEVEL
                    }
                    else -> false
                }
            },
            registries = registries,
            onlinePlayerNames = onlinePlayerNames,
            customChatCompletions = customChatCompletions,
            availableSounds = availableSounds,
            postEffects = postEffects,
            knownDimensions = knownDimensions,
            scoreboardTeams = scoreboardTeams,
            targetedBlockPos = targetedBlockPos,
            targetedHitPos = targetedHitPos,
            targetedEntityUuid = targetedEntityUuid,
            canSendCommands = canSendCommands,
            canSendMessages = canSendMessages,
            translate = translate,
        )

        fun restricted(registries: CommandRegistryView = CommandRegistryView.EMPTY): CommandParseContext =
            CommandParseContext(permissionCheck = { false }, registries = registries)
    }
}
