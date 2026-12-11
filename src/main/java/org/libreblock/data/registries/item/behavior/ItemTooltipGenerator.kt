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

package org.libreblock.data.registries.item.behavior

import org.libreblock.data.Rarities
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.floor
import kotlin.math.min

/**
 * Full item stack tooltip line generation from item components (spec item/client-behavior statements 43-49).
 */
object ItemTooltipGenerator {

    data class MapData(val scale: Int, val locked: Boolean)

    data class PotionEffectEntry(
        val effectId: ResourceLocation,
        val amplifier: Int = 0,
        val duration: Int = 0,
        val harmful: Boolean = false,
        val attributeModifiers: List<EffectAttributeModifier> = emptyList(),
    )

    data class EffectAttributeModifier(
        val attributeId: ResourceLocation,
        val amount: Double,
        val operation: Int,
    )

    data class EnchantmentMeta(
        val id: ResourceLocation,
        val maxLevel: Int = 1,
        val isCurse: Boolean = false,
        val description: ChatComponent? = null,
        val attributeModifiers: Map<String, List<Map<String, Any?>>> = emptyMap(),
    )

    data class TooltipContext(
        val translator: Translator? = null,
        val registries: Registries? = null,
        val tags: TagManager? = null,
        val advanced: Boolean = false,
        val creative: Boolean = false,
        val hasPlayer: Boolean = true,
        val playerBaseAttackDamage: Double = 1.0,
        val playerBaseAttackSpeed: Double = 4.0,
        val gamemasterPermission: Boolean = false,
        val tickRate: Float = 20.0f,
        val difficulty: Difficulties = Difficulties.NORMAL,
        val isFeatureEnabled: (Item) -> Boolean = { true },
        val mapData: (Int) -> MapData? = { null },
        val itemLookup: (Any) -> Item? = { null },
        val enchantmentMeta: (Any) -> EnchantmentMeta? = { null },
        val tooltipOrder: List<ResourceLocation> = emptyList(),
        val potionBaseEffects: (Any) -> List<PotionEffectEntry> = { emptyList() },
        val potionName: (Any) -> String? = { null },
        val effectHarmful: (ResourceLocation) -> Boolean = { it.path in DEFAULT_HARMFUL_EFFECTS },
        val effectAttributes: (ResourceLocation, Int) -> List<EffectAttributeModifier> = ::defaultEffectAttributes,
        val isHostileInPeaceful: (ResourceLocation) -> Boolean = { it.path in DEFAULT_HOSTILE_ENTITIES },
        val isOpRestrictedBlockEntity: (ResourceLocation) -> Boolean = { it.path in OP_RESTRICTED_BLOCK_ENTITIES },
        val isOpRestrictedEntity: (ResourceLocation) -> Boolean = { it.path in OP_RESTRICTED_ENTITIES },
        val isBlockItem: (Item) -> Boolean = { it.identifier.path in OP_RESTRICTED_BLOCK_ITEMS },
    ) {
        fun resolveItem(key: Any): Item? = itemLookup(key) ?: when (key) {
            is Number -> registries?.item?.getOrNull(key.toInt())
            is String -> registries?.item?.get(ResourceLocation.of(key))
            is ResourceLocation -> registries?.item?.get(key)
            else -> null
        }

        fun resolveBlockName(key: Any): ChatComponent? {
            val id = when (key) {
                is Number -> registries?.block?.getOrNull(key.toInt())?.identifier
                is String -> ResourceLocation.of(key)
                is ResourceLocation -> key
                else -> null
            } ?: return null
            return translate("block.${id.namespace}.${id.path}")
        }

        fun translate(key: String, vararg args: Any?): ChatComponent {
            val t = translator
            if (t != null) return t.forceTranslate(ResourceLocation.of(key), data = args)
            if (args.isEmpty()) return TextComponent(key)
            val renderedArgs = args.joinToString(", ") { arg ->
                when (arg) {
                    is ChatComponent -> arg.message
                    else -> arg.toString()
                }
            }
            return TextComponent("$key($renderedArgs)")
        }

        fun textOf(raw: Any?): ChatComponent = ChatComponent.of(raw, translator)
    }

    data class TooltipDisplay(
        val splitLines: Boolean = true,
        val hideTooltip: Boolean = false,
        val hiddenComponents: Set<String> = emptySet(),
    ) {
        fun shows(componentId: String): Boolean = !hideTooltip && componentId !in hiddenComponents
    }

    private const val MAX_PROJECTILE_DEPTH = 8
    private const val MAX_LORE_LINES = 256
    private const val MAX_CONTAINER_LINES = 5
    private const val MAX_BANNER_LAYERS = 6

    private val DYE_NAMES = listOf(
        "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
        "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black",
    )

    private val FIREWORK_SHAPES = listOf("small_ball", "large_ball", "star", "creeper", "burst")

    private val FIREWORK_RGB_TO_DYE: Map<Int, String> = listOf(
        15790320, 15435844, 12801229, 6719955, 14602026, 4312372, 14188952, 4408131,
        11250603, 2651799, 8073150, 2437522, 5320730, 3887386, 11743532, 1973019,
    ).withIndex().associate { (i, rgb) -> rgb to DYE_NAMES[i] }

    private val TROPICAL_FISH_PATTERNS = listOf(
        "kob", "sunstreak", "snooper", "dasher", "brinely", "spotty",
        "flopper", "stripey", "glitter", "blockfish", "betty", "clayfish",
    )

    private val PREDEFINED_TROPICAL_FISH: Map<Triple<String, String, String>, Int> = listOf(
        Triple("stripey", "orange", "gray"),
        Triple("flopper", "gray", "gray"),
        Triple("flopper", "gray", "blue"),
        Triple("clayfish", "white", "gray"),
        Triple("sunstreak", "blue", "gray"),
        Triple("kob", "orange", "white"),
        Triple("spotty", "pink", "light_blue"),
        Triple("blockfish", "purple", "yellow"),
        Triple("clayfish", "white", "red"),
        Triple("spotty", "white", "yellow"),
        Triple("glitter", "white", "gray"),
        Triple("clayfish", "white", "orange"),
        Triple("dasher", "cyan", "pink"),
        Triple("brinely", "lime", "light_blue"),
        Triple("betty", "red", "white"),
        Triple("snooper", "gray", "red"),
        Triple("blockfish", "red", "white"),
        Triple("flopper", "white", "yellow"),
        Triple("kob", "red", "white"),
        Triple("sunstreak", "gray", "white"),
        Triple("dasher", "cyan", "yellow"),
        Triple("flopper", "yellow", "yellow"),
    ).withIndex().associate { (i, triple) -> triple to i }

    private val SLOT_GROUPS = listOf(
        "any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body", "saddle",
    )

    private val NEGATIVE_ATTRIBUTES = setOf("minecraft:burning_time", "minecraft:fall_damage_multiplier")
    private val NEUTRAL_ATTRIBUTES = setOf(
        "minecraft:gravity", "minecraft:scale", "minecraft:waypoint_transmit_range", "minecraft:waypoint_receive_range",
    )

    private val DEFAULT_HARMFUL_EFFECTS = setOf(
        "slowness", "mining_fatigue", "instant_damage", "nausea", "blindness", "hunger", "weakness",
        "poison", "wither", "levitation", "unluck", "darkness", "bad_omen", "wind_charged", "weaving",
        "oozing", "infested", "raid_omen", "trial_omen",
    )

    val DEFAULT_HOSTILE_ENTITIES = setOf(
        "blaze", "bogged", "breeze", "cave_spider", "creaking", "creeper", "drowned", "elder_guardian",
        "ender_dragon", "endermite", "evoker", "ghast", "giant", "guardian", "hoglin", "husk", "illusioner",
        "magma_cube", "phantom", "piglin_brute", "pillager", "ravager", "shulker", "silverfish", "skeleton",
        "slime", "spider", "stray", "vex", "vindicator", "warden", "witch", "wither", "wither_skeleton",
        "zoglin", "zombie", "zombie_villager", "parched", "frostbite",
    )

    private val OP_RESTRICTED_BLOCK_ENTITIES = setOf(
        "command_block", "structure_block", "jigsaw", "mob_spawner", "trial_spawner", "test_block", "test_instance_block",
    )

    private val OP_RESTRICTED_BLOCK_ITEMS = setOf(
        "command_block", "repeating_command_block", "chain_command_block", "structure_block", "jigsaw",
        "spawner", "trial_spawner", "test_block", "test_instance_block",
    )

    private val OP_RESTRICTED_ENTITIES = setOf("command_block_minecart")

    private val NUMBER_FORMAT: ThreadLocal<DecimalFormat> = ThreadLocal.withInitial {
        DecimalFormat("#.##", DecimalFormatSymbols(Locale.ROOT))
    }

    /** Statement 43: read `minecraft:tooltip_display`. */
    fun tooltipDisplay(stack: ItemStack, registries: Registries? = null): TooltipDisplay {
        val map = ItemData[stack, "minecraft:tooltip_display"] as? Map<*, *> ?: return TooltipDisplay()
        val splitLines = map["split_lines"] as? Boolean ?: true
        val hideTooltip = map["hide_tooltip"] as? Boolean ?: false
        val hiddenRaw = map["hidden_components"] as? Collection<*> ?: emptyList<Any?>()
        val hidden = hiddenRaw.mapNotNull { entry ->
            when (entry) {
                is String -> ResourceLocation.of(entry).toString()
                is Number -> registries?.dataComponentType?.getOrNull(entry.toInt())?.toString()
                    ?: COMPONENT_ID_TO_NAME[entry.toInt()]
                is ResourceLocation -> entry.toString()
                else -> null
            }
        }.toSet()
        return TooltipDisplay(splitLines, hideTooltip, hidden)
    }

    private val COMPONENT_ID_TO_NAME: Map<Int, String> by lazy {
        ItemComponentCodecs.COMPONENT_IDS.entries.associate { (k, v) -> v to k }
    }

    /** Statement 49.4: whether the bundle preview tooltip image is shown. */
    fun hasBundleTooltipImage(stack: ItemStack, registries: Registries? = null): Boolean =
        PerItemPredictions.isBundle(stack.item.identifier.path) &&
            tooltipDisplay(stack, registries).shows("minecraft:bundle_contents")

    /** Statement 49.5: whether container tooltips should wrap lines at 170 px. */
    fun shouldSplitLines(stack: ItemStack, registries: Registries? = null): Boolean =
        tooltipDisplay(stack, registries).splitLines

    /** Statement 44.3: effective rarity (non-empty `minecraft:enchantments` upgrades rarity; `stored_enchantments` does not). */
    fun effectiveRarity(stack: ItemStack): Rarities {
        val raw = ItemData[stack, "minecraft:rarity"]
        val base = when (raw) {
            is Number -> Rarities.VALUES.getOrElse(raw.toInt()) { stack.item.rarity }
            is String -> runCatching { Rarities.valueOf(raw.removePrefix("minecraft:").uppercase()) }.getOrDefault(stack.item.rarity)
            else -> stack.item.rarity
        }
        val enchants = ItemData[stack, "minecraft:enchantments"] as? Map<*, *>
        val hasEnchantments = !enchants.isNullOrEmpty() || stack.enchanting.enchantments.isNotEmpty()
        if (!hasEnchantments) return base
        return when (base) {
            Rarities.COMMON, Rarities.UNCOMMON -> Rarities.RARE
            Rarities.RARE, Rarities.EPIC -> Rarities.EPIC
        }
    }

    fun rarityColor(rarity: Rarities): RGBAColor = when (rarity) {
        Rarities.COMMON -> ChatColors.WHITE
        Rarities.UNCOMMON -> ChatColors.YELLOW
        Rarities.RARE -> ChatColors.AQUA
        Rarities.EPIC -> ChatColors.LIGHT_PURPLE
    }

    /** Statement 44: unstyled hover name (for containers, bundle, pot decorations, etc.). */
    fun hoverName(stack: ItemStack, ctx: TooltipContext): ChatComponent {
        val customName = ItemData[stack, "minecraft:custom_name"]
        if (customName != null) return ctx.textOf(customName)

        val writtenBook = ItemData[stack, "minecraft:written_book_content"] as? Map<*, *>
        if (writtenBook != null) {
            val titleRaw = extractRawTitle(writtenBook["title"])
            if (titleRaw != null && !isJavaBlank(titleRaw)) {
                return TextComponent(titleRaw)
            }
        }

        val path = stack.item.identifier.path
        val descId = descriptionId(stack.item)
        when (path) {
            "air" -> {
                val proto = stack.item.defaults["minecraft:item_name"]
                return if (proto != null) ctx.textOf(proto) else ctx.translate(descId)
            }

            "compass" -> if (ItemData.has(stack, "minecraft:lodestone_tracker")) {
                return ctx.translate("item.minecraft.lodestone_compass")
            }

            "player_head" -> {
                val profile = ItemData[stack, "minecraft:profile"] as? Map<*, *>
                val name = profile?.get("name") as? String
                if (!name.isNullOrEmpty()) return ctx.translate("$descId.named", name)
            }

            "potion", "splash_potion", "lingering_potion", "tipped_arrow" -> {
                val contents = ItemData[stack, "minecraft:potion_contents"] as? Map<*, *>
                if (contents != null) {
                    val customSuffix = contents["custom_name"] as? String
                    val potionSuffix = (contents["potion"] ?: contents["potion_id"])?.let { raw ->
                        ctx.potionName(raw) ?: raw.toString().removePrefix("minecraft:")
                    }
                    val suffix = customSuffix ?: potionSuffix ?: "empty"
                    return ctx.translate("$descId.effect.$suffix")
                }
            }

            "shield" -> {
                val baseColor = ItemData[stack, "minecraft:base_color"]
                if (baseColor != null) {
                    val colorName = dyeName(baseColor)
                    if (colorName != null) return ctx.translate("$descId.$colorName")
                }
            }
        }

        val itemName = ItemData[stack, "minecraft:item_name"]
        return if (itemName != null) ctx.textOf(itemName) else ctx.translate(descId)
    }

    /** Statement 44.3: styled line 0 hover name. */
    fun styledHoverName(stack: ItemStack, ctx: TooltipContext): ChatComponent {
        val base = hoverName(stack, ctx).copy()
        val color = rarityColor(effectiveRarity(stack))
        base.setFallbackColor(color)
        if (ItemData.has(stack, "minecraft:custom_name")) {
            base.italic()
        }
        return base
    }

    /** Bracketed rarity-colored display name (statement 46.10). */
    fun displayName(stack: ItemStack, ctx: TooltipContext): ChatComponent {
        val inner = styledHoverName(stack, ctx)
        val color = rarityColor(effectiveRarity(stack))
        return BaseComponent(TextComponent("[", color = color), inner, TextComponent("]", color = color))
    }

    /** Statement 43-49: full tooltip line generation. */
    fun generate(stack: ItemStack, ctx: TooltipContext): List<ChatComponent> {
        val display = tooltipDisplay(stack, ctx.registries)
        if (display.hideTooltip && !ctx.creative) {
            val opLines = mutableListOf<ChatComponent>()
            appendOpWarning(stack, ctx, opLines)
            return opLines
        }

        val lines = mutableListOf<ChatComponent>()
        lines += styledHoverName(stack, ctx)
        appendDetails(stack, ctx, display, lines, depth = 0)
        return lines
    }

    private fun appendDetails(
        stack: ItemStack,
        ctx: TooltipContext,
        display: TooltipDisplay,
        lines: MutableList<ChatComponent>,
        depth: Int,
    ) {
        appendItemHoverText(stack, ctx, display, lines)

        if (display.shows("minecraft:tropical_fish/pattern")) appendTropicalFish(stack, ctx, lines)
        if (display.shows("minecraft:instrument")) appendInstrument(stack, ctx, lines)
        if (display.shows("minecraft:map_id")) appendMapId(stack, ctx, lines)
        if (display.shows("minecraft:bees")) appendBees(stack, ctx, lines)
        if (display.shows("minecraft:container_loot")) appendContainerLoot(stack, ctx, lines)
        if (display.shows("minecraft:container")) appendContainer(stack, ctx, lines)
        if (display.shows("minecraft:banner_patterns")) appendBannerPatterns(stack, ctx, lines)
        if (display.shows("minecraft:pot_decorations")) appendPotDecorations(stack, ctx, lines)
        if (display.shows("minecraft:written_book_content")) appendWrittenBook(stack, ctx, lines)
        if (display.shows("minecraft:charged_projectiles")) appendChargedProjectiles(stack, ctx, lines, depth)
        if (display.shows("minecraft:fireworks")) appendFireworks(stack, ctx, lines)
        if (display.shows("minecraft:firework_explosion")) appendFireworkExplosion(stack, ctx, lines)
        if (display.shows("minecraft:potion_contents")) appendPotionContents(stack, ctx, lines)
        if (display.shows("minecraft:jukebox_playable")) appendJukeboxPlayable(stack, ctx, lines)
        if (display.shows("minecraft:trim")) appendTrim(stack, ctx, lines)
        if (display.shows("minecraft:stored_enchantments")) appendEnchantments(stack, "minecraft:stored_enchantments", ctx, lines)
        if (display.shows("minecraft:enchantments")) appendEnchantments(stack, "minecraft:enchantments", ctx, lines)
        if (display.shows("minecraft:dyed_color")) appendDyedColor(stack, ctx, lines)
        if (display.shows("minecraft:profile")) appendProfile(stack, ctx, lines)
        if (display.shows("minecraft:lore")) appendLore(stack, ctx, lines)
        if (display.shows("minecraft:sulfur_cube_content")) appendSulfurCubeContent(stack, ctx, lines)

        if (display.shows("minecraft:attribute_modifiers")) appendAttributeModifiers(stack, ctx, lines)

        if (display.shows("minecraft:intangible_projectile") && ItemData.has(stack, "minecraft:intangible_projectile")) {
            lines += styled(ctx.translate("item.intangible"), ChatColors.GRAY)
        }
        if (display.shows("minecraft:unbreakable") && ItemData.has(stack, "minecraft:unbreakable")) {
            lines += styled(ctx.translate("item.unbreakable"), ChatColors.BLUE)
        }
        if (display.shows("minecraft:sign_text_front")) appendSignText(stack, "minecraft:sign_text_front", "sign.front_text", ctx, lines)
        if (display.shows("minecraft:sign_text_back")) appendSignText(stack, "minecraft:sign_text_back", "sign.back_text", ctx, lines)
        if (display.shows("minecraft:ominous_bottle_amplifier")) appendOminousBottle(stack, ctx, lines)
        if (display.shows("minecraft:suspicious_stew_effects")) appendSuspiciousStew(stack, ctx, lines)
        if (display.shows("minecraft:block_state")) appendBlockState(stack, ctx, lines)
        if (display.shows("minecraft:entity_data")) appendEntityData(stack, ctx, lines)
        if (display.shows("minecraft:block_entity_data")) appendSpawnerData(stack, ctx, lines)
        if (display.shows("minecraft:can_break")) appendBlockPredicates(stack, "minecraft:can_break", "item.canBreak", ctx, lines)
        if (display.shows("minecraft:can_place_on")) appendBlockPredicates(stack, "minecraft:can_place_on", "item.canPlace", ctx, lines)

        appendAdvancedLines(stack, ctx, display, lines)
        if (ctx.hasPlayer && !ctx.isFeatureEnabled(stack.item)) {
            lines += styled(ctx.translate("item.disabled"), ChatColors.RED)
        }
        appendOpWarning(stack, ctx, lines)
    }

    private fun appendItemHoverText(stack: ItemStack, ctx: TooltipContext, display: TooltipDisplay, lines: MutableList<ChatComponent>) {
        val path = stack.item.identifier.path
        if (path == "painting" && display.shows("minecraft:painting/variant") && display.shows("minecraft:painting_variant")) {
            val raw = ItemData[stack, "minecraft:painting/variant"] ?: ItemData[stack, "minecraft:painting_variant"]
            val variant = when (raw) {
                is Codecs.IdOr<*> -> raw.value as? Map<*, *>
                is Map<*, *> -> raw
                else -> null
            }
            if (variant != null) {
                variant["title"]?.let { lines.add(ctx.textOf(it)) }
                variant["author"]?.let { lines.add(ctx.textOf(it)) }
                val w = (variant["width"] as? Number)?.toInt() ?: 1
                val h = (variant["height"] as? Number)?.toInt() ?: 1
                lines += ctx.translate("painting.dimensions", w, h)
            } else if (ctx.creative) {
                lines += styled(ctx.translate("painting.random"), ChatColors.GRAY)
            }
            return
        }

        if (path.startsWith("disc_fragment_")) {
            lines += styled(ctx.translate("${descriptionId(stack.item)}.desc"), ChatColors.GRAY)
            return
        }

        if (path == "netherite_upgrade_smithing_template" || path.endsWith("_armor_trim_smithing_template")) {
            val kind = if (path == "netherite_upgrade_smithing_template") "netherite_upgrade" else "armor_trim"
            lines += styled(ctx.translate("item.minecraft.smithing_template"), ChatColors.GRAY)
            lines += TextComponent("")
            lines += styled(ctx.translate("item.minecraft.smithing_template.applies_to"), ChatColors.GRAY)
            lines.add(BaseComponent(TextComponent(" "), styled(ctx.translate("item.minecraft.smithing_template.$kind.applies_to"), ChatColors.BLUE)))
            lines += styled(ctx.translate("item.minecraft.smithing_template.ingredients"), ChatColors.GRAY)
            lines.add(BaseComponent(TextComponent(" "), styled(ctx.translate("item.minecraft.smithing_template.$kind.ingredients"), ChatColors.BLUE)))
        }
    }

    private fun appendTropicalFish(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val rawPattern = ItemData[stack, "minecraft:tropical_fish/pattern"] ?: return
        val pattern = when (rawPattern) {
            is Number -> TROPICAL_FISH_PATTERNS.getOrNull(rawPattern.toInt()) ?: return
            is String -> rawPattern.removePrefix("minecraft:")
            else -> return
        }
        val baseColor = dyeName(ItemData[stack, "minecraft:tropical_fish/base_color"]) ?: "white"
        val patternColor = dyeName(ItemData[stack, "minecraft:tropical_fish/pattern_color"]) ?: "white"

        val predefined = PREDEFINED_TROPICAL_FISH[Triple(pattern, baseColor, patternColor)]
        if (predefined != null) {
            lines += styled(ctx.translate("entity.minecraft.tropical_fish.predefined.$predefined"), ChatColors.GRAY, italic = true)
            return
        }
        lines += styled(ctx.translate("entity.minecraft.tropical_fish.type.$pattern"), ChatColors.GRAY, italic = true)
        val colorLine = if (baseColor == patternColor) {
            styled(ctx.translate("color.minecraft.$baseColor"), ChatColors.GRAY, italic = true)
        } else {
            BaseComponent(
                styled(ctx.translate("color.minecraft.$baseColor"), ChatColors.GRAY, italic = true),
                styled(TextComponent(", "), ChatColors.GRAY, italic = true),
                styled(ctx.translate("color.minecraft.$patternColor"), ChatColors.GRAY, italic = true),
            )
        }
        lines += colorLine
    }

    private fun appendInstrument(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val raw = ItemData[stack, "minecraft:instrument"] ?: return
        val map = when (raw) {
            is Codecs.IdOr<*> -> raw.value as? Map<*, *>
            is Map<*, *> -> raw
            else -> null
        } ?: return
        val desc = map["description"] ?: return
        lines += styled(ctx.textOf(desc), ChatColors.GRAY)
    }

    private fun appendMapId(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val id = (ItemData[stack, "minecraft:map_id"] as? Number)?.toInt() ?: return
        val data = ctx.mapData(id)
        if (data == null) {
            lines += styled(ctx.translate("filled_map.unknown"), ChatColors.GRAY)
            return
        }
        val post = mapPostProcessing(ItemData[stack, "minecraft:map_post_processing"])
        if (!ItemData.has(stack, "minecraft:custom_name") && post == null) {
            lines += styled(ctx.translate("filled_map.id", id), ChatColors.GRAY)
        }
        if (data.locked || post == "lock") {
            lines += styled(ctx.translate("filled_map.locked"), ChatColors.GRAY)
        }
        if (ctx.advanced) {
            val scale = min(data.scale + if (post == "scale") 1 else 0, 4)
            lines += styled(ctx.translate("filled_map.scale", 1 shl scale), ChatColors.GRAY)
            lines += styled(ctx.translate("filled_map.level", scale, 4), ChatColors.GRAY)
        }
    }

    private fun mapPostProcessing(raw: Any?): String? = when (raw) {
        is Number -> when (raw.toInt()) {
            0 -> "lock"
            1 -> "scale"
            else -> null
        }

        is String -> raw.removePrefix("minecraft:")
        else -> null
    }

    private fun appendBees(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val bees = ItemData[stack, "minecraft:bees"] as? List<*> ?: return
        lines += styled(ctx.translate("container.beehive.bees", bees.size, 3), ChatColors.GRAY)
    }

    private fun appendContainerLoot(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        if (!ItemData.has(stack, "minecraft:container_loot")) return
        lines += ctx.translate("item.container.loot_table.unknown")
    }

    private fun appendContainer(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val entries = ItemData[stack, "minecraft:container"] as? List<*> ?: return
        var shown = 0
        var total = 0
        for (entry in entries) {
            val sub = decodeStackEntry(entry, ctx) ?: continue
            total++
            if (shown < MAX_CONTAINER_LINES) {
                lines += ctx.translate("item.container.item_count", hoverName(sub, ctx), sub.count)
                shown++
            }
        }
        if (total > MAX_CONTAINER_LINES) {
            lines += styled(ctx.translate("item.container.more_items", total - shown), color = null, italic = true)
        }
    }

    private fun appendBannerPatterns(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val layers = ItemData[stack, "minecraft:banner_patterns"] as? List<*> ?: return
        val count = min(layers.size, MAX_BANNER_LAYERS)
        for (i in 0 until count) {
            val layer = layers[i] as? Map<*, *> ?: continue
            val patternRaw = layer["pattern"]
            val key = when (patternRaw) {
                is Codecs.IdOr<*> -> (patternRaw.value as? Map<*, *>)?.get("translation_key")?.toString()
                is Map<*, *> -> patternRaw["translation_key"]?.toString()
                is String -> "block.minecraft.banner.${patternRaw.removePrefix("minecraft:")}"
                else -> null
            } ?: continue
            val color = dyeName(layer["color"]) ?: continue
            lines += styled(ctx.translate("$key.$color"), ChatColors.GRAY)
        }
    }

    private fun appendPotDecorations(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val raw = ItemData[stack, "minecraft:pot_decorations"] ?: return
        val ordered = when (raw) {
            is Map<*, *> -> listOf(raw["front"], raw["left"], raw["right"], raw["back"])
            is List<*> -> listOf(raw.getOrNull(3), raw.getOrNull(1), raw.getOrNull(2), raw.getOrNull(0))
            else -> return
        }.mapNotNull { decodeStackEntry(it, ctx) }
        if (ordered.isEmpty()) return
        lines += TextComponent("")
        for (side in ordered) {
            lines += styled(TextComponent(hoverName(side, ctx).message), ChatColors.GRAY)
        }
    }

    private fun appendWrittenBook(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val book = ItemData[stack, "minecraft:written_book_content"] as? Map<*, *> ?: return
        val author = book["author"] as? String
        if (author != null && !isJavaBlank(author)) {
            lines += styled(ctx.translate("book.byAuthor", author), ChatColors.GRAY)
        }
        val gen = (book["generation"] as? Number)?.toInt() ?: 0
        lines += styled(ctx.translate("book.generation.$gen"), ChatColors.GRAY)
    }

    private fun appendChargedProjectiles(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>, depth: Int) {
        val entries = ItemData[stack, "minecraft:charged_projectiles"] as? List<*> ?: return
        if (entries.isEmpty()) return
        val stacks = entries.mapNotNull { decodeStackEntry(it, ctx) }
        if (stacks.isEmpty()) return

        var i = 0
        while (i < stacks.size) {
            val first = stacks[i]
            var run = 1
            while (i + run < stacks.size &&
                first.count == stacks[i + run].count &&
                ItemData.sameItemAndComponents(first, stacks[i + run])
            ) {
                run++
            }
            if (run == 1) {
                lines += ctx.translate("item.minecraft.crossbow.projectile.single", displayName(first, ctx))
            } else {
                lines += ctx.translate("item.minecraft.crossbow.projectile.multiple", run, hoverName(first, ctx))
            }
            if (depth < MAX_PROJECTILE_DEPTH) {
                val childLines = mutableListOf<ChatComponent>()
                val childDisplay = tooltipDisplay(first, ctx.registries)
                val childCtx = ctx.copy(hasPlayer = false, advanced = false, creative = false)
                appendDetails(first, childCtx, childDisplay, childLines, depth + 1)
                for (childLine in childLines) {
                    lines.add(styled(BaseComponent(TextComponent("  "), childLine), ChatColors.GRAY))
                }
            }
            i += run
        }
    }

    private fun appendFireworks(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val fw = ItemData[stack, "minecraft:fireworks"] as? Map<*, *> ?: return
        val flight = (fw["flight_duration"] as? Number)?.toInt() ?: 0
        if (flight > 0) {
            lines += styled(ctx.translate("item.minecraft.firework_rocket.flight_duration", flight), ChatColors.GRAY)
        }
        val explosions = (fw["explosions"] as? List<*>)?.filterIsInstance<Map<*, *>>() ?: return
        var i = 0
        while (i < explosions.size) {
            val first = explosions[i]
            var run = 1
            while (i + run < explosions.size && explosions[i + run] == first) run++
            val shape = fireworkShapeName(first["shape"])
            val shapeComp = ctx.translate("item.minecraft.firework_star.shape.$shape")
            lines += if (run == 1) {
                styled(ctx.translate("item.minecraft.firework_rocket.single_star", shapeComp), ChatColors.GRAY)
            } else {
                styled(ctx.translate("item.minecraft.firework_rocket.multiple_stars", run, shapeComp), ChatColors.GRAY)
            }
            val details = mutableListOf<ChatComponent>()
            appendFireworkExplosionDetails(first, ctx, details)
            for (d in details) {
                lines.add(BaseComponent(TextComponent("  "), d))
            }
            i += run
        }
    }

    private fun appendFireworkExplosion(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val exp = ItemData[stack, "minecraft:firework_explosion"] as? Map<*, *> ?: return
        val shape = fireworkShapeName(exp["shape"])
        lines += styled(ctx.translate("item.minecraft.firework_star.shape.$shape"), ChatColors.GRAY)
        appendFireworkExplosionDetails(exp, ctx, lines)
    }

    private fun appendFireworkExplosionDetails(exp: Map<*, *>, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val colors = (exp["colors"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
        if (colors.isNotEmpty()) {
            lines += styled(joinFireworkColors(colors, ctx), ChatColors.GRAY)
        }
        val fades = (exp["fade_colors"] as? List<*>)?.mapNotNull { (it as? Number)?.toInt() } ?: emptyList()
        if (fades.isNotEmpty()) {
            lines += styled(
                BaseComponent(ctx.translate("item.minecraft.firework_star.fade_to"), TextComponent(" "), joinFireworkColors(fades, ctx)),
                ChatColors.GRAY,
            )
        }
        if (exp["has_trail"] == true) {
            lines += styled(ctx.translate("item.minecraft.firework_star.trail"), ChatColors.GRAY)
        }
        if (exp["has_twinkle"] == true) {
            lines += styled(ctx.translate("item.minecraft.firework_star.flicker"), ChatColors.GRAY)
        }
    }

    private fun joinFireworkColors(colors: List<Int>, ctx: TooltipContext): ChatComponent {
        val out = BaseComponent()
        for ((idx, rgb) in colors.withIndex()) {
            if (idx > 0) out += TextComponent(", ")
            val dye = FIREWORK_RGB_TO_DYE[rgb]
            out += if (dye != null) ctx.translate("item.minecraft.firework_star.$dye") else ctx.translate("item.minecraft.firework_star.custom_color")
        }
        return out
    }

    private fun fireworkShapeName(raw: Any?): String = when (raw) {
        is Number -> FIREWORK_SHAPES.getOrElse(raw.toInt()) { "small_ball" }
        is String -> raw.removePrefix("minecraft:")
        else -> "small_ball"
    }

    private fun appendPotionContents(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val contents = ItemData[stack, "minecraft:potion_contents"] as? Map<*, *> ?: return
        val scale = (ItemData[stack, "minecraft:potion_duration_scale"] as? Number)?.toFloat() ?: 1.0f
        val effects = mutableListOf<PotionEffectEntry>()

        val basePotion = contents["potion"] ?: contents["potion_id"]
        if (basePotion != null) {
            effects += ctx.potionBaseEffects(basePotion)
        }
        val custom = contents["custom_effects"] as? List<*>
        if (custom != null) {
            for (raw in custom) {
                decodePotionEffect(raw, ctx)?.let { effects += it }
            }
        }
        formatPotionEffects(effects, scale, ctx, lines)
    }

    fun formatPotionEffects(effects: List<PotionEffectEntry>, scale: Float, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        if (effects.isEmpty()) {
            lines += styled(ctx.translate("effect.none"), ChatColors.GRAY)
            return
        }
        val modifiers = mutableListOf<EffectAttributeModifier>()
        for (effect in effects) {
            var line = ctx.translate("effect.${effect.effectId.namespace}.${effect.effectId.path}")
            if (effect.amplifier > 0) {
                line = ctx.translate("potion.withAmplifier", line, ctx.translate("potion.potency.${effect.amplifier}"))
            }
            if (effect.duration == -1 || effect.duration > 20) {
                val durText = if (effect.duration == -1) {
                    ctx.translate("effect.duration.infinite")
                } else {
                    TextComponent(formatTickDuration(floor(effect.duration * scale).toInt(), ctx.tickRate))
                }
                line = ctx.translate("potion.withDuration", line, durText)
            }
            lines += styled(line, if (effect.harmful) ChatColors.RED else ChatColors.BLUE)
            val attrs = effect.attributeModifiers.ifEmpty { ctx.effectAttributes(effect.effectId, effect.amplifier) }
            modifiers += attrs
        }
        if (modifiers.isNotEmpty()) {
            lines += TextComponent("")
            lines += styled(ctx.translate("potion.whenDrank"), ChatColors.DARK_PURPLE)
            for (mod in modifiers) {
                if (mod.amount == 0.0) continue
                val display = if (mod.operation == 1 || mod.operation == 2) mod.amount * 100.0 else mod.amount
                val attrName = ctx.translate(attributeTranslationKey(mod.attributeId))
                if (mod.amount > 0.0) {
                    lines += styled(ctx.translate("attribute.modifier.plus.${mod.operation}", formatNumber(display), attrName), ChatColors.BLUE)
                } else {
                    lines += styled(ctx.translate("attribute.modifier.take.${mod.operation}", formatNumber(-display), attrName), ChatColors.RED)
                }
            }
        }
    }

    fun formatTickDuration(ticks: Int, tickRate: Float): String {
        val totalSeconds = floor(ticks.toDouble() / tickRate.toDouble()).toInt().coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
        }
    }

    private fun decodePotionEffect(raw: Any?, ctx: TooltipContext): PotionEffectEntry? {
        val map = raw as? Map<*, *> ?: return null
        val idRaw = map["id"] ?: map["type_id"] ?: return null
        val effectId = when (idRaw) {
            is Number -> ctx.registries?.statusEffect?.getOrNull(idRaw.toInt())?.identifier
            is String -> ResourceLocation.of(idRaw)
            is ResourceLocation -> idRaw
            else -> null
        } ?: return null
        val details = map["details"] as? Map<*, *> ?: map
        val amp = (details["amplifier"] as? Number)?.toInt() ?: 0
        val dur = (details["duration"] as? Number)?.toInt() ?: 0
        return PotionEffectEntry(effectId, amp, dur, ctx.effectHarmful(effectId))
    }

    private fun appendJukeboxPlayable(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val raw = ItemData[stack, "minecraft:jukebox_playable"] ?: return
        val desc: ChatComponent? = when (raw) {
            is Codecs.IdOr<*> -> if (raw.id >= 0) {
                ctx.registries?.jukeboxSong?.getOrNull(raw.id)?.let { song ->
                    ctx.translator?.let { song.translatedDescription(it) } ?: song.description
                }
            } else {
                (raw.value as? Map<*, *>)?.get("description")?.let { ctx.textOf(it) }
            }

            is Map<*, *> -> raw["description"]?.let { ctx.textOf(it) }
            is String -> ctx.registries?.jukeboxSong?.get(ResourceLocation.of(raw))?.let { song ->
                ctx.translator?.let { song.translatedDescription(it) } ?: song.description
            }

            else -> null
        }
        if (desc != null) lines += styled(desc, ChatColors.GRAY)
    }

    private fun appendTrim(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val trim = ItemData[stack, "minecraft:trim"] as? Map<*, *> ?: return
        val patternMap = (trim["pattern"] as? Codecs.IdOr<*>)?.value as? Map<*, *> ?: trim["pattern"] as? Map<*, *> ?: return
        val materialMap = (trim["material"] as? Codecs.IdOr<*>)?.value as? Map<*, *> ?: trim["material"] as? Map<*, *> ?: return
        val patternDesc = patternMap["description"]?.let { ctx.textOf(it) } ?: return
        val materialDesc = materialMap["description"]?.let { ctx.textOf(it) } ?: return
        val materialColor = (materialDesc as? TextComponent)?.color

        lines += styled(ctx.translate("item.minecraft.smithing_template.upgrade"), ChatColors.GRAY)
        val styledPattern = patternDesc.copy().apply { if (materialColor != null) setFallbackColor(materialColor) }
        lines.add(BaseComponent(TextComponent(" "), styledPattern))
        lines.add(BaseComponent(TextComponent(" "), materialDesc.copy()))
    }

    private fun appendEnchantments(stack: ItemStack, componentId: String, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val map = ItemData[stack, componentId] as? Map<*, *> ?: return
        if (map.isEmpty()) return

        val resolved = LinkedHashMap<ResourceLocation, Pair<EnchantmentMeta, Int>>()
        for ((k, v) in map) {
            val level = (v as? Number)?.toInt() ?: continue
            if (level <= 0) continue
            val meta = resolveEnchantment(k, ctx) ?: continue
            resolved[meta.id] = meta to level
        }
        if (resolved.isEmpty()) return

        val emitted = HashSet<ResourceLocation>()
        for (orderedId in ctx.tooltipOrder) {
            val entry = resolved[orderedId] ?: continue
            emitEnchantmentLine(entry.first, entry.second, ctx, lines)
            emitted += orderedId
        }
        for ((id, entry) in resolved) {
            if (id in emitted) continue
            emitEnchantmentLine(entry.first, entry.second, ctx, lines)
        }
    }

    private fun resolveEnchantment(key: Any?, ctx: TooltipContext): EnchantmentMeta? {
        if (key == null) return null
        ctx.enchantmentMeta(key)?.let { return it }
        val id = when (key) {
            is Number -> ctx.registries?.enchantment?.getOrNull(key.toInt())?.identifier
            is String -> ResourceLocation.of(key)
            is ResourceLocation -> key
            else -> null
        } ?: return null
        val isCurse = id.path.endsWith("_curse") ||
            ctx.tags?.get(minecraft("enchantment"))?.get(minecraft("curse"))?.any { it.identifier == id } == true
        val maxLevel = if (id.path in SINGLE_LEVEL_ENCHANTMENTS) 1 else 5
        return EnchantmentMeta(id, maxLevel = maxLevel, isCurse = isCurse)
    }

    private fun emitEnchantmentLine(meta: EnchantmentMeta, level: Int, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val color = if (meta.isCurse) ChatColors.RED else ChatColors.GRAY
        val base = (meta.description ?: ctx.translate("enchantment.${meta.id.namespace}.${meta.id.path}")).copy()
        val line = if (level == 1 && meta.maxLevel == 1) {
            styled(base, color)
        } else {
            styled(BaseComponent(base, TextComponent(" "), ctx.translate("enchantment.level.$level")), color)
        }
        lines += line
    }

    private fun appendDyedColor(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val raw = ItemData[stack, "minecraft:dyed_color"] ?: return
        val rgb = when (raw) {
            is Number -> raw.toInt()
            is Map<*, *> -> (raw["rgb"] as? Number)?.toInt() ?: return
            else -> return
        }
        if (ctx.advanced) {
            val hex = String.format(Locale.ROOT, "#%06X", rgb)
            lines += styled(ctx.translate("item.color", hex), ChatColors.GRAY)
        } else {
            lines += styled(ctx.translate("item.dyed"), ChatColors.GRAY, italic = true)
        }
    }

    private fun appendProfile(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val profile = ItemData[stack, "minecraft:profile"] as? Map<*, *> ?: return
        if (profile["complete"] == true) return
        val props = profile["properties"] as? Collection<*>
        if (!props.isNullOrEmpty()) return
        val hasName = profile["name"] != null
        val hasUuid = profile["uuid"] != null || profile["id"] != null
        if (hasName xor hasUuid) {
            lines += styled(ctx.translate("component.profile.dynamic"), ChatColors.GRAY)
        }
    }

    private fun appendLore(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val lore = ItemData[stack, "minecraft:lore"] as? List<*> ?: return
        val limit = min(lore.size, MAX_LORE_LINES)
        for (i in 0 until limit) {
            val line = ctx.textOf(lore[i]).copy()
            line.setFallbackColor(ChatColors.DARK_PURPLE)
            line.italic()
            lines += line
        }
    }

    private fun appendSulfurCubeContent(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val content = ItemData[stack, "minecraft:sulfur_cube_content"] ?: return
        val absorbed = decodeStackEntry(content, ctx) ?: return
        lines += styled(ctx.translate("entity.minecraft.sulfur_cube.content", hoverName(absorbed, ctx)), ChatColors.GRAY, italic = true)
    }

    private fun appendAttributeModifiers(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val rawModifiers = ItemData[stack, "minecraft:attribute_modifiers"] as? List<*> ?: emptyList<Any?>()
        val enchants = ItemData[stack, "minecraft:enchantments"] as? Map<*, *> ?: emptyMap<Any?, Any?>()

        for (group in SLOT_GROUPS) {
            val entries = mutableListOf<Map<*, *>>()
            for (raw in rawModifiers) {
                val map = raw as? Map<*, *> ?: continue
                if (slotGroupName(map["slot"]) == group) entries += map
            }
            for ((k, v) in enchants) {
                if (((v as? Number)?.toInt() ?: 0) <= 0) continue
                val meta = resolveEnchantment(k, ctx) ?: continue
                meta.attributeModifiers[group]?.let { entries += it }
            }

            var headerEmitted = false
            for (entry in entries) {
                val displayType = displayTypeName(entry["display_type"] ?: (entry["display"] as? Map<*, *>)?.get("type"))
                if (displayType == "hidden") continue

                if (!headerEmitted) {
                    headerEmitted = true
                    lines += TextComponent("")
                    lines += styled(ctx.translate("item.modifiers.$group"), ChatColors.GRAY)
                }

                if (displayType == "override") {
                    val value = entry["display_value"] ?: (entry["display"] as? Map<*, *>)?.get("value")
                    if (value != null) lines.add(ctx.textOf(value))
                    continue
                }

                val attrId = resolveAttributeId(entry["attribute"] ?: entry["type"], ctx.registries) ?: continue
                val id = entry["id"]?.toString()?.let { ResourceLocation.of(it).toString() } ?: ""
                var amount = (entry["amount"] as? Number)?.toDouble() ?: continue
                val op = operationId(entry["operation"])
                var withBase = false
                if (ctx.hasPlayer) {
                    if (id == "minecraft:base_attack_damage") {
                        amount += ctx.playerBaseAttackDamage
                        withBase = true
                    } else if (id == "minecraft:base_attack_speed") {
                        amount += ctx.playerBaseAttackSpeed
                        withBase = true
                    }
                }

                val displayAmount = when {
                    op == 1 || op == 2 -> amount * 100.0
                    attrId.toString() == "minecraft:knockback_resistance" -> amount * 10.0
                    else -> amount
                }
                val attrName = ctx.translate(attributeTranslationKey(attrId))
                if (withBase) {
                    lines.add(
                        BaseComponent(
                            TextComponent(" "),
                            styled(ctx.translate("attribute.modifier.equals.$op", formatNumber(displayAmount), attrName), ChatColors.DARK_GREEN),
                        ),
                    )
                } else if (amount > 0.0) {
                    val color = sentimentColor(attrId.toString(), increase = true)
                    lines += styled(ctx.translate("attribute.modifier.plus.$op", formatNumber(displayAmount), attrName), color)
                } else if (amount < 0.0) {
                    val color = sentimentColor(attrId.toString(), increase = false)
                    lines += styled(ctx.translate("attribute.modifier.take.$op", formatNumber(-displayAmount), attrName), color)
                }
            }
        }
    }

    private fun sentimentColor(attributeId: String, increase: Boolean): RGBAColor = when (attributeId) {
        in NEUTRAL_ATTRIBUTES -> ChatColors.GRAY
        in NEGATIVE_ATTRIBUTES -> if (increase) ChatColors.RED else ChatColors.BLUE
        else -> if (increase) ChatColors.BLUE else ChatColors.RED
    }

    private fun slotGroupName(raw: Any?): String? = when (raw) {
        is Number -> SLOT_GROUPS.getOrNull(raw.toInt())
        is String -> raw.removePrefix("minecraft:")
        else -> null
    }

    private fun displayTypeName(raw: Any?): String = when (raw) {
        is Number -> when (raw.toInt()) {
            1 -> "hidden"
            2 -> "override"
            else -> "default"
        }

        is String -> raw.removePrefix("minecraft:")
        else -> "default"
    }

    private fun operationId(raw: Any?): Int = when (raw) {
        is Number -> raw.toInt()
        is String -> when (raw.removePrefix("minecraft:")) {
            "add_multiplied_base" -> 1
            "add_multiplied_total" -> 2
            else -> 0
        }

        else -> 0
    }

    private fun resolveAttributeId(raw: Any?, registries: Registries?): ResourceLocation? = when (raw) {
        is Number -> registries?.attribute?.getOrNull(raw.toInt())
        is String -> ResourceLocation.of(raw)
        is ResourceLocation -> raw
        else -> null
    }

    private fun attributeTranslationKey(id: ResourceLocation): String = "attribute.name.${id.path}"

    private fun appendSignText(stack: ItemStack, componentId: String, headerKey: String, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val text = ItemData[stack, componentId] as? Map<*, *> ?: return
        val messages = (text["messages"] as? List<*>) ?: return
        val filtered = text["filtered_messages"] as? List<*>
        val color = dyeName(text["color"]) ?: "black"
        val glowing = text["has_glowing_text"] == true

        val rawComponents = List(4) { i -> ctx.textOf(messages.getOrNull(i)) }
        val filteredEmpty = filtered == null || filtered.all { ctx.textOf(it).message.isEmpty() }
        val isEmptySign = rawComponents.all { it.message.isEmpty() } && filteredEmpty && color == "black" && !glowing
        if (isEmptySign) return

        lines += styled(ctx.translate(headerKey), ChatColors.GRAY)
        for (msg in rawComponents) {
            lines.add(BaseComponent(TextComponent("  "), msg))
        }
    }

    private fun appendOminousBottle(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val amp = (ItemData[stack, "minecraft:ominous_bottle_amplifier"] as? Number)?.toInt() ?: return
        val badOmen = PotionEffectEntry(minecraft("bad_omen"), amplifier = amp, duration = 120000, harmful = ctx.effectHarmful(minecraft("bad_omen")))
        formatPotionEffects(listOf(badOmen), 1.0f, ctx, lines)
    }

    private fun appendSuspiciousStew(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        if (!ctx.creative) return
        val rawList = ItemData[stack, "minecraft:suspicious_stew_effects"] as? List<*> ?: return
        val entries = rawList.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val idRaw = map["id"] ?: map["type_id"] ?: return@mapNotNull null
            val effectId = when (idRaw) {
                is Number -> ctx.registries?.statusEffect?.getOrNull(idRaw.toInt())?.identifier
                is String -> ResourceLocation.of(idRaw)
                is ResourceLocation -> idRaw
                else -> null
            } ?: return@mapNotNull null
            val dur = (map["duration"] as? Number)?.toInt() ?: 160
            PotionEffectEntry(effectId, amplifier = 0, duration = dur, harmful = ctx.effectHarmful(effectId))
        }
        formatPotionEffects(entries, 1.0f, ctx, lines)
    }

    private fun appendBlockState(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val raw = ItemData[stack, "minecraft:block_state"] ?: return
        val honeyStr: String? = when (raw) {
            is Map<*, *> -> raw["honey_level"]?.toString()
            is List<*> -> raw.firstNotNullOfOrNull { entry ->
                val map = entry as? Map<*, *> ?: return@firstNotNullOfOrNull null
                if (map["name"] == "honey_level") map["value"]?.toString() else null
            }

            else -> null
        }
        val level = honeyStr?.toIntOrNull() ?: return
        if (level in 0..5) {
            lines += styled(ctx.translate("container.beehive.honey", level, 5), ChatColors.GRAY)
        }
    }

    private fun appendEntityData(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        if (ctx.difficulty != Difficulties.PEACEFUL) return
        val entityId = ItemData.entityType(stack, ctx.registries) ?: return
        if (ctx.isHostileInPeaceful(entityId)) {
            lines += styled(ctx.translate("item.spawn_egg.peaceful"), ChatColors.RED)
        }
    }

    private fun appendSpawnerData(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val path = stack.item.identifier.path
        if (path != "spawner" && path != "trial_spawner") return
        val beData = ItemData[stack, "minecraft:block_entity_data"] as? Map<*, *>
        val innerData = (beData?.get("data") as? Map<*, *>) ?: beData
        val spawnData = innerData?.get("SpawnData") as? Map<*, *>
        val entity = spawnData?.get("entity") as? Map<*, *>
        val entityIdStr = entity?.get("id") as? String
        if (entityIdStr != null) {
            val id = ResourceLocation.of(entityIdStr)
            lines += styled(ctx.translate("entity.${id.namespace}.${id.path}"), ChatColors.GRAY)
            return
        }
        lines += TextComponent("")
        lines += styled(ctx.translate("block.minecraft.spawner.desc1"), ChatColors.GRAY)
        lines.add(BaseComponent(TextComponent(" "), styled(ctx.translate("block.minecraft.spawner.desc2"), ChatColors.BLUE)))
    }

    private fun appendBlockPredicates(stack: ItemStack, componentId: String, headerKey: String, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        val raw = ItemData[stack, componentId] ?: return
        val predicates = when (raw) {
            is List<*> -> raw
            is Map<*, *> -> (raw["predicates"] as? List<*>) ?: listOf(raw)
            else -> return
        }
        if (predicates.isEmpty()) return

        lines += TextComponent("")
        lines += styled(ctx.translate(headerKey), ChatColors.GRAY)

        val names = LinkedHashSet<String>()
        val comps = mutableListOf<ChatComponent>()
        for (entry in predicates) {
            val map = entry as? Map<*, *> ?: continue
            val blocks = map["blocks"]
            if (blocks == null) {
                lines += styled(ctx.translate("item.canUse.unknown"), ChatColors.GRAY)
                return
            }
            for (blockComp in resolveBlockSetNames(blocks, ctx)) {
                if (names.add(blockComp.message)) {
                    comps += styled(blockComp, ChatColors.DARK_GRAY)
                }
            }
        }
        lines += comps
    }

    private fun resolveBlockSetNames(blocks: Any, ctx: TooltipContext): List<ChatComponent> = when (blocks) {
        is Codecs.IdSet -> {
            val tag = blocks.tag
            if (tag != null) {
                val key = ResourceLocation.of(tag.removePrefix("#"))
                ctx.tags?.get(MinecraftTagTypes.BLOCK)?.get(key)?.mapNotNull { ctx.resolveBlockName(it.identifier) } ?: emptyList()
            } else {
                blocks.ids?.toList()?.mapNotNull { id -> ctx.resolveBlockName(id) } ?: emptyList()
            }
        }

        is String -> {
            if (blocks.startsWith("#")) {
                val key = ResourceLocation.of(blocks.removePrefix("#"))
                ctx.tags?.get(MinecraftTagTypes.BLOCK)?.get(key)?.mapNotNull { ctx.resolveBlockName(it.identifier) } ?: emptyList()
            } else {
                listOfNotNull(ctx.resolveBlockName(blocks))
            }
        }

        is List<*> -> blocks.flatMap { if (it != null) resolveBlockSetNames(it, ctx) else emptyList() }
        else -> emptyList()
    }

    private fun appendAdvancedLines(stack: ItemStack, ctx: TooltipContext, display: TooltipDisplay, lines: MutableList<ChatComponent>) {
        if (!ctx.advanced) return
        if (ItemBarCalculator.isDurabilityBarVisible(stack) && display.shows("minecraft:damage")) {
            val max = ItemData.maxDamage(stack)!!
            val damage = (ItemData.damage(stack) ?: 0).coerceIn(0, max)
            lines += ctx.translate("item.durability", max - damage, max)
        }
        lines += TextComponent(stack.item.identifier.toString(), color = ChatColors.DARK_GRAY)
        val count = effectiveComponentCount(stack)
        if (count > 0) {
            lines += styled(ctx.translate("item.components", count), ChatColors.DARK_GRAY)
        }
    }

    private fun appendOpWarning(stack: ItemStack, ctx: TooltipContext, lines: MutableList<ChatComponent>) {
        if (!ctx.gamemasterPermission) return
        val restrictedBe = ctx.isBlockItem(stack.item) && resolveTypedBlockEntityId(ItemData[stack, "minecraft:block_entity_data"], ctx.registries)?.let { ctx.isOpRestrictedBlockEntity(it) } == true
        val restrictedEntity = PerItemPredictions.isSpawnEgg(stack.item.identifier.path) && ItemData.entityType(stack, ctx.registries)?.let { ctx.isOpRestrictedEntity(it) } == true
        if (!restrictedBe && !restrictedEntity) return

        lines += styled(ctx.translate("item.op_warning.line1"), ChatColors.RED, bold = true)
        lines += styled(ctx.translate("item.op_warning.line2"), ChatColors.RED)
        lines += styled(ctx.translate("item.op_warning.line3"), ChatColors.RED)
    }

    private fun effectiveComponentCount(stack: ItemStack): Int {
        val keys = HashSet<String>(stack.item.defaults.keys)
        for (removed in stack.components.removed) keys.remove(removed.toString())
        for (added in stack.components.added.keys) keys.add(added.toString())
        return keys.size
    }

    private fun resolveTypedBlockEntityId(raw: Any?, registries: Registries?): ResourceLocation? {
        val map = raw as? Map<*, *> ?: return null
        val type = map["block_entity_type"] ?: map["id"] ?: return null
        return when (type) {
            is Number -> registries?.blockEntityType?.getOrNull(type.toInt())?.identifier
            is String -> ResourceLocation.of(type)
            is ResourceLocation -> type
            else -> null
        }
    }

    private fun decodeStackEntry(entry: Any?, ctx: TooltipContext): ItemStack? = when (entry) {
        is ItemStack -> entry
        is ItemStackTemplate -> ctx.resolveItem(entry.item)?.let { ItemStack(it, entry.count, components = entry.components) }
        is Map<*, *> -> {
            val id = entry["id"] ?: return null
            val item = ctx.resolveItem(id) ?: return null
            val count = (entry["count"] as? Number)?.toInt() ?: 1
            @Suppress("UNCHECKED_CAST")
            val compsMap = entry["components"] as? Map<String, Any?>
            val comps = if (compsMap != null) {
                ItemComponents(added = compsMap.mapKeys { ResourceLocation.of(it.key) })
            } else {
                ItemComponents.EMPTY
            }
            ItemStack(item, count, components = comps)
        }

        is String -> ctx.resolveItem(entry)?.let { ItemStack(it, 1) }
        else -> null
    }

    private fun descriptionId(item: Item): String = item.translationKey.path

    private fun extractRawTitle(title: Any?): String? = when (title) {
        is String -> title
        is Map<*, *> -> title["raw"] as? String
        else -> null
    }

    private fun isJavaBlank(s: String): Boolean {
        for (i in 0 until s.length) {
            if (!Character.isWhitespace(s[i])) return false
        }
        return true
    }

    private fun dyeName(raw: Any?): String? = when (raw) {
        is Number -> DYE_NAMES.getOrNull(raw.toInt())
        is String -> raw.removePrefix("minecraft:")
        else -> null
    }

    private fun formatNumber(value: Double): String = NUMBER_FORMAT.get().format(value)

    private fun styled(component: ChatComponent, color: RGBAColor?, italic: Boolean = false, bold: Boolean = false): ChatComponent {
        val copy = component.copy()
        if (color != null) copy.setFallbackColor(color)
        if (italic) copy.italic()
        if (bold) copy.bold()
        return copy
    }

    private fun defaultEffectAttributes(effectId: ResourceLocation, amplifier: Int): List<EffectAttributeModifier> {
        val level = amplifier + 1
        return when (effectId.path) {
            "speed" -> listOf(EffectAttributeModifier(minecraft("movement_speed"), 0.2 * level, 2))
            "slowness" -> listOf(EffectAttributeModifier(minecraft("movement_speed"), -0.15 * level, 2))
            "haste" -> listOf(EffectAttributeModifier(minecraft("attack_speed"), 0.1 * level, 2))
            "mining_fatigue" -> listOf(EffectAttributeModifier(minecraft("attack_speed"), -0.1 * level, 2))
            "strength" -> listOf(EffectAttributeModifier(minecraft("attack_damage"), 3.0 * level, 0))
            "weakness" -> listOf(EffectAttributeModifier(minecraft("attack_damage"), -4.0 * level, 0))
            "health_boost" -> listOf(EffectAttributeModifier(minecraft("max_health"), 4.0 * level, 0))
            "luck" -> listOf(EffectAttributeModifier(minecraft("luck"), 1.0 * level, 0))
            "unluck" -> listOf(EffectAttributeModifier(minecraft("luck"), -1.0 * level, 0))
            else -> emptyList()
        }
    }

    private val SINGLE_LEVEL_ENCHANTMENTS = setOf(
        "aqua_affinity", "binding_curse", "channeling", "flame", "infinity", "mending", "multishot", "silk_touch", "vanishing_curse",
    )
}
