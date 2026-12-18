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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.data.Rarities
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.TextWrap
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.protocol.network.session.play.PlaySession
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.max

/** Item tooltips, bundle preview and active-effect sidebar (spec inventory/containers, Item tooltips and Active effects). */
object ContainerTooltips {
    val CUSTOM_NAME = minecraft("custom_name")
    val ITEM_NAME = minecraft("item_name")
    val RARITY = minecraft("rarity")
    val LORE = minecraft("lore")
    val CONTAINER = minecraft("container")
    val ATTRIBUTE_MODIFIERS = minecraft("attribute_modifiers")
    val UNBREAKABLE = minecraft("unbreakable")
    val DAMAGE = minecraft("damage")
    val TOOLTIP_DISPLAY = minecraft("tooltip_display")
    val TOOLTIP_STYLE = minecraft("tooltip_style")
    val WRITTEN_BOOK_CONTENT = minecraft("written_book_content")
    val INTANGIBLE_PROJECTILE = minecraft("intangible_projectile")
    val OMINOUS_BOTTLE_AMPLIFIER = minecraft("ominous_bottle_amplifier")
    val DYED_COLOR = minecraft("dyed_color")
    val POTION_CONTENTS = minecraft("potion_contents")
    val JUKEBOX_PLAYABLE = minecraft("jukebox_playable")

    val SLOT_GROUPS = listOf("any", "mainhand", "offhand", "hand", "feet", "legs", "chest", "head", "armor", "body", "saddle")

    private val MODIFIER_FORMAT = DecimalFormat("#.##", DecimalFormatSymbols(Locale.ROOT))
    private val BASE_VALUES = mapOf(minecraft("base_attack_damage") to 1.0, minecraft("base_attack_speed") to 4.0)
    private val KNOCKBACK_RESISTANCE = minecraft("knockback_resistance")
    private val SENTIMENT_COLORS = arrayOf(ChatColors.BLUE, ChatColors.GRAY, ChatColors.RED)
    private val SENTIMENTS = mapOf(
        minecraft("burning_time") to 2, minecraft("fall_damage_multiplier") to 2,
        minecraft("gravity") to 1, minecraft("scale") to 1, minecraft("waypoint_transmit_range") to 1, minecraft("waypoint_receive_range") to 1,
    )

    private const val COLOR_GRAY = 0xFFAAAAAA.toInt()
    private const val COLOR_DARK_GRAY = 0xFF555555.toInt()
    private const val COLOR_RED = 0xFFFF5555.toInt()
    private const val COLOR_BLUE = 0xFF5555FF.toInt()
    private const val COLOR_DARK_PURPLE = 0xFFAA00AA.toInt()

    fun Translator.tr(key: String, vararg args: Any?): ChatComponent = forceTranslate(minecraft(key), *args)
    fun ChatComponent.colored(color: RGBAColor): ChatComponent = apply { setFallbackColor(color) }

    /** Effective rarity (tooltip rule 1.1): base rarity raised by non-empty enchantments (not stored enchantments). */
    fun effectiveRarity(session: PlaySession, stack: ItemStack): Rarities {
        val base = when (val raw = ItemRules.component(session, stack, RARITY)) {
            is Int -> Rarities.entries.getOrNull(raw) ?: Rarities.COMMON
            is Number -> Rarities.entries.getOrNull(raw.toInt()) ?: Rarities.COMMON
            is String -> Rarities.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: Rarities.COMMON
            else -> stack.item.rarity
        }
        val hasEnchantments = stack.enchanting.enchantments.isNotEmpty() || (ItemRules.component(session, stack, ItemRules.ENCHANTMENTS) as? Map<*, *>)?.isNotEmpty() == true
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

    /** The tooltip context of [session] (item/client-behavior statements 43 to 49). */
    fun tooltipContext(session: PlaySession, advanced: Boolean = false, creative: Boolean = false) = ItemTooltipGenerator.TooltipContext(
        translator = session.language,
        registries = session.registries,
        tags = session.tags,
        advanced = advanced,
        creative = creative,
        gamemasterPermission = session.player.permissionLevel >= 2,
        tickRate = session.world.ticks.rate,
        difficulty = session.world.difficulty?.difficulty ?: Difficulties.NORMAL,
        isFeatureEnabled = { ItemRules.enabled(session, ItemStack(it)) },
        mapData = { id -> session.world.maps[id]?.let { ItemTooltipGenerator.MapData(it.scale.toInt(), it.locked) } },
    )

    /** The styled hover name (tooltip rule 1.1). */
    fun hoverName(session: PlaySession, stack: ItemStack): ChatComponent {
        val legacy = stack.display.displayName
        if (stack.components.customName == null && legacy != null) return legacy.copy().setFallbackColor(rarityColor(effectiveRarity(session, stack))).italic()
        return ItemTooltipGenerator.styledHoverName(stack, tooltipContext(session))
    }

    private fun tooltipDisplay(session: PlaySession, stack: ItemStack): Map<*, *>? = ItemRules.component(session, stack, TOOLTIP_DISPLAY) as? Map<*, *>

    fun hideTooltip(session: PlaySession, stack: ItemStack): Boolean = (tooltipDisplay(session, stack)?.get("hide_tooltip") as? Boolean) == true

    fun splitLines(session: PlaySession, stack: ItemStack): Boolean = (tooltipDisplay(session, stack)?.get("split_lines") as? Boolean) ?: true

    fun isHidden(session: PlaySession, stack: ItemStack, component: ResourceLocation): Boolean {
        val hidden = tooltipDisplay(session, stack)?.get("hidden_components") as? Collection<*> ?: return false
        val id = component.toString()
        val typeId = runCatching { session.registries.dataComponentType.getId(component) }.getOrNull()
        return hidden.any { it == component || it == id || (typeId != null && it == typeId) }
    }

    /** Resolves tooltip background & frame sprite ids (tooltip rule 9.6). */
    fun styleSprites(session: PlaySession, stack: ItemStack): Pair<String, String> {
        val style = ItemRules.component(session, stack, TOOLTIP_STYLE)?.toString() ?: return Pair("tooltip/background", "tooltip/frame")
        val id = ResourceLocation.of(style)
        val prefix = if (id.namespace == "minecraft") "tooltip/${id.path}" else "${id.namespace}:tooltip/${id.path}"
        return Pair("${prefix}_background", "${prefix}_frame")
    }

    /** Damage and maximum damage of a damaged stack (item/client-behavior statement 38.1): both components present, not unbreakable, damage clamped and above 0; else null. */
    fun durability(session: PlaySession, stack: ItemStack): Pair<Int, Int>? {
        val maxDamage = (ItemRules.component(session, stack, ItemRules.MAX_DAMAGE) as? Number)?.toInt() ?: return null
        val damage = ((ItemRules.component(session, stack, DAMAGE) as? Number)?.toInt() ?: return null).coerceIn(0, maxDamage)
        if (ItemRules.has(session, stack, UNBREAKABLE) || damage <= 0) return null
        return Pair(damage, maxDamage)
    }

    /** The bundle progress bar draw plan. Fill (nine-slice, 94 px max) inside the 96 x 13 border. */
    fun bundleBar(preview: BundlePreview, x: Int, y: Int): List<Draw> = buildList {
        if (preview.fillWidth > 0) add(Draw.Sprite(preview.fillSprite, x + 1, y, preview.fillWidth, 13))
        add(Draw.Sprite("container/bundle/bundle_progressbar_border", x, y, 96, 13))
    }

    /** Builds the tooltip lines of [stack] (tooltip rules 1 to 4); [extraLines] follow the name, [trailingLines] end the tooltip. */
    fun buildLines(session: PlaySession, stack: ItemStack, advanced: Boolean = false, creative: Boolean = false, extraLines: List<ChatComponent> = emptyList(), trailingLines: List<ChatComponent> = emptyList()): List<ChatComponent> {
        val lines = ItemTooltipGenerator.generate(stack, tooltipContext(session, advanced, creative)).toMutableList()
        if (hideTooltip(session, stack) && !creative) return lines
        lines[0] = hoverName(session, stack)
        lines.addAll(1, extraLines)
        lines += trailingLines
        return lines
    }

    /** One attribute modifier line (item/client-behavior statement 47.4), for a non-null player. */
    fun modifierLine(lang: Translator, entry: Map<*, *>): ChatComponent? {
        val display = entry["display"] as? Map<*, *>
        if (display?.get("type") == "override" || display?.get("type") == 2) return (display["value"] as? ChatComponent) ?: ChatComponent.of(display["value"])
        var amount = (entry["amount"] as? Number)?.toDouble() ?: ((entry["modifier"] as? Map<*, *>)?.get("amount") as? Number)?.toDouble() ?: 0.0
        val attribute = (entry["type"] ?: entry["attribute"])?.toString()?.let { ResourceLocation.of(it) } ?: return null
        val operation = when (val op = entry["operation"]) {
            is Number -> op.toInt()
            "add_multiplied_base" -> 1
            "add_multiplied_total" -> 2
            else -> 0
        }
        val base = BASE_VALUES[entry["id"]?.toString()?.let { ResourceLocation.of(it) }]
        if (base != null) amount += base
        val magnitude = when {
            operation == 1 || operation == 2 -> amount * 100.0
            attribute == KNOCKBACK_RESISTANCE -> amount * 10.0
            else -> amount
        }
        val name = lang.tr("attribute.name.${attribute.path}")
        if (base != null) return BaseComponent(TextComponent(" "), lang.tr("attribute.modifier.equals.$operation", MODIFIER_FORMAT.format(magnitude), name)).colored(ChatColors.DARK_GREEN)
        val sentiment = SENTIMENTS[attribute] ?: 0
        return when {
            amount > 0.0 -> lang.tr("attribute.modifier.plus.$operation", MODIFIER_FORMAT.format(magnitude), name).colored(SENTIMENT_COLORS[sentiment])
            amount < 0.0 -> lang.tr("attribute.modifier.take.$operation", MODIFIER_FORMAT.format(-magnitude), name).colored(SENTIMENT_COLORS[if (sentiment == 0) 2 else if (sentiment == 2) 0 else 1])
            else -> null
        }
    }

    /** Whether [stack] shows a bundle preview image (tooltip rules 5 to 7). */
    fun bundlePreview(session: PlaySession, stack: ItemStack): BundlePreview? {
        if (!ItemRules.bundle(session, stack)) return null
        if (isHidden(session, stack, ItemRules.BUNDLE_CONTENTS)) return null
        val contents = ItemRules.bundleContents(session, stack)
        val weight = ItemRules.bundleWeight(session, contents) ?: return null
        val shown = ContainerFormulas.bundleShown(contents.size)
        val rows = if (contents.isEmpty()) 0 else (minOf(contents.size, 12) + 3) / 4
        val hidden = if (contents.size > 12) contents.size - shown else 0
        return BundlePreview(contents, weight, shown, rows, hidden)
    }

    data class BundlePreview(
        val contents: List<ItemStack>,
        val weight: ItemRules.Fraction,
        val shown: Int,
        val rows: Int,
        val hidden: Int,
    ) {
        val full get() = weight >= ItemRules.Fraction.ONE
        val empty get() = contents.isEmpty()
        val fillWidth get() = (weight.toFloat() * 94.0f).toInt().coerceIn(0, 94)
        val fillSprite get() = if (full) "container/bundle/bundle_progressbar_full" else "container/bundle/bundle_progressbar_fill"
        val barKey: String?
            get() = when {
                empty -> "item.minecraft.bundle.empty"
                full -> "item.minecraft.bundle.full"
                else -> null
            }
    }

    /** The empty-bundle description, wrapped to the 96-pixel preview (tooltip rule 5). */
    fun emptyDescription(session: PlaySession, measure: (ChatComponent) -> Int): List<ChatComponent> = wrapText(session.language.tr("item.minecraft.bundle.empty.description").colored(ChatColors.GRAY), 96, measure)

    /** Title lines and body lines (tooltip rule 9.1): wrapped at 170 pixels with split-lines on, otherwise unwrapped with a one-line title. */
    fun splitTitle(rawLines: List<ChatComponent>, split: Boolean, measure: (ChatComponent) -> Int): Pair<List<ChatComponent>, List<ChatComponent>> {
        if (rawLines.isEmpty()) return Pair(emptyList(), emptyList())
        if (!split) return Pair(listOf(rawLines.first()), rawLines.drop(1))
        return Pair(wrapText(rawLines.first(), 170, measure), rawLines.drop(1).flatMap { wrapText(it, 170, measure) })
    }

    /** The y of the entry after [titleLines] title lines at tooltip y [y] (tooltip rules 9.2 and 9.3), with the 2-pixel gap when more of the [entries] follow. */
    fun imageY(y: Int, titleLines: Int, entries: Int) = y + titleLines * 10 + if (titleLines in 1 until entries) 2 else 0

    /** Wraps a component into plain lines of at most [maxWidth] pixels (tooltip rule 9.1) by the line splitting of rendering/text 42: at the last space, else before the glyph that overflows. */
    fun wrapText(text: ChatComponent, maxWidth: Int, measure: (ChatComponent) -> Int): List<ChatComponent> {
        val raw = text.message
        if (raw.isEmpty()) return listOf(ChatComponent.EMPTY)
        if (measure(text) <= maxWidth && '\n' !in raw) return listOf(text)
        val style = text as? TextComponent
        fun line(message: String): ChatComponent = TextComponent(message, style?.color, style?.formatting?.copy() ?: FormattingCodes.set(), style?.font)
        val widths = HashMap<Int, Int>()
        val glyphs = GlyphWidths { codePoint -> widths.getOrPut(codePoint) { measure(line(Character.toString(codePoint))) } }
        return TextWrap.wrap(raw, max(maxWidth, 1), glyphs).map { if (it.begin == it.end) ChatComponent.EMPTY else line(raw.substring(it.begin, it.end)) }
    }

    /** The longest prefix of [text] no wider than [maxWidth], keeping its style. */
    fun prefixText(text: ChatComponent, maxWidth: Int, measure: (ChatComponent) -> Int): ChatComponent {
        val raw = text.message
        if (raw.isEmpty() || measure(text) <= maxWidth) return text
        return TextLayout.prefix(text, maxWidth.toFloat()) { piece, codePoint ->
            measure(piece.copy(message = String(Character.toChars(codePoint)))).toFloat()
        }
    }

    /** Clips [text] to fit within [maxWidth] pixels, appending `...` when clipped (Active effects rule 6). */
    fun clipText(text: String, maxWidth: Int, measure: (String) -> Int): Pair<String, Boolean> {
        if (measure(text) <= maxWidth) return Pair(text, false)
        val ellipsis = measure("...")
        val limit = maxWidth - ellipsis
        if (limit <= 0) return Pair("...", true)
        var end = text.length
        while (end > 0 && measure(text.substring(0, end)) > limit) end--
        return Pair(text.substring(0, end) + "...", true)
    }

    /** Lays out and draws an item tooltip (tooltip rules 5 and 9). */
    fun drawItemTooltip(
        canvas: ContainerSprites.Canvas,
        session: PlaySession,
        stack: ItemStack,
        mouseX: Int,
        mouseY: Int,
        focusedCell: IntArray? = null,
        selectedBundleIndex: Int = -1,
        advanced: Boolean = false,
        creative: Boolean = false,
        extraLines: List<ChatComponent> = emptyList(),
        trailingLines: List<ChatComponent> = emptyList(),
        drawItem: (ItemStack, Int, Int) -> Unit,
    ) {
        val rawLines = buildLines(session, stack, advanced, creative, extraLines, trailingLines)
        if (rawLines.isEmpty()) return
        val preview = bundlePreview(session, stack)
        val hud = canvas.hud
        val (titleLines, bodyLines) = splitTitle(rawLines, splitLines(session, stack)) { hud.width(it) }
        val k = titleLines.size
        val style = styleSprites(session, stack)
        drawTooltip(canvas, titleLines, bodyLines, k, preview, selectedBundleIndex, session, style, mouseX, mouseY, focusedCell, drawItem)
    }

    /** Draws a simple multi-line tooltip with optional title gap (0 title lines = no gap, e.g. compact effects). */
    fun drawLines(
        canvas: ContainerSprites.Canvas,
        lines: List<ChatComponent>,
        mouseX: Int,
        mouseY: Int,
        focusedCell: IntArray? = null,
        titleLines: Int = if (lines.size > 1) 1 else 0,
    ) {
        if (lines.isEmpty()) return
        val head = lines.take(titleLines)
        val body = lines.drop(titleLines)
        drawTooltip(canvas, head, body, titleLines, null, -1, null, Pair("tooltip/background", "tooltip/frame"), mouseX, mouseY, focusedCell, null)
    }

    private fun drawTooltip(
        canvas: ContainerSprites.Canvas,
        titleLines: List<ChatComponent>,
        bodyLines: List<ChatComponent>,
        k: Int,
        preview: BundlePreview?,
        selectedIndex: Int,
        session: PlaySession?,
        style: Pair<String, String>,
        mouseX: Int,
        mouseY: Int,
        focusedCell: IntArray?,
        drawItem: ((ItemStack, Int, Int) -> Unit)?,
    ) {
        val hud = canvas.hud
        val measure = { c: ChatComponent -> hud.width(c) }
        val widths = ArrayList<Int>()
        val heights = ArrayList<Int>()
        for (line in titleLines) {
            widths += measure(line)
            heights += 10
        }
        val emptyDesc = if (preview != null && preview.empty && session != null) emptyDescription(session, measure) else emptyList()
        val selectedName = if (preview != null && !preview.empty && selectedIndex in 0 until preview.shown && session != null) {
            hoverName(session, preview.contents[selectedIndex])
        } else null
        val previewHeight = if (preview != null) {
            val contentH = if (preview.empty) emptyDesc.size * 10 else preview.rows * 24 + if (selectedName != null) 12 else 0
            contentH + 13 + 8
        } else 0
        if (preview != null) {
            widths += maxOf(96, selectedName?.let(measure) ?: 0)
            heights += previewHeight
        }
        for (line in bodyLines) {
            widths += measure(line)
            heights += 10
        }
        val (w, h) = ContainerFormulas.tooltipSize(widths, heights, k)
        val (x, y) = if (focusedCell != null) {
            ContainerFormulas.tooltipAtCell(focusedCell[0], focusedCell[1], focusedCell[2], focusedCell[3], w, h, hud.width, hud.height)
        } else {
            ContainerFormulas.tooltipAtMouse(mouseX, mouseY, w, h, hud.width, hud.height)
        }

        // Background & frame (rule 9.6); fallback to default tooltip sprites when custom style isn't loaded
        val bg = if (ContainerSprites.contains(hud.gui, style.first)) style.first else "tooltip/background"
        val frame = if (ContainerSprites.contains(hud.gui, style.second)) style.second else "tooltip/frame"
        canvas.sprite(bg, x - 12, y - 12, w + 24, h + 24)
        canvas.sprite(frame, x - 12, y - 12, w + 24, h + 24)

        var cy = y
        for (line in titleLines) {
            hud.text(line, x, cy)
            cy += 10
        }
        cy = imageY(y, titleLines.size, heights.size)
        val previewY = cy
        if (preview != null) cy += previewHeight
        for (line in bodyLines) {
            hud.text(line, x, cy)
            cy += 10
        }

        if (preview != null && session != null) {
            drawBundlePreview(canvas, session, preview, x, previewY, selectedIndex, selectedName, emptyDesc, drawItem)
        }
    }

    private fun drawBundlePreview(
        canvas: ContainerSprites.Canvas,
        session: PlaySession,
        preview: BundlePreview,
        x: Int,
        y: Int,
        selectedIndex: Int,
        selectedName: ChatComponent?,
        emptyDesc: List<ChatComponent>,
        drawItem: ((ItemStack, Int, Int) -> Unit)?,
    ) {
        val hud = canvas.hud
        var cy = y
        if (preview.empty) {
            for (line in emptyDesc) {
                hud.text(line, x, cy, COLOR_GRAY)
                cy += 10
            }
        } else {
            if (selectedName != null) {
                hud.text(selectedName, x + (96 - hud.width(selectedName)) / 2, cy)
                cy += 12
            }
            for (slot in 0 until preview.rows * 4) {
                val col = slot % 4
                val row = slot / 4
                val cx = x + col * 24
                val ry = cy + row * 24
                val isLastMore = preview.hidden > 0 && slot == preview.rows * 4 - 1
                if (isLastMore) {
                    val more = TextComponent("+${preview.hidden}")
                    hud.text(more, cx + (24 - hud.width(more)) / 2, ry + 8)
                } else if (slot < preview.shown) {
                    val selected = slot == selectedIndex
                    canvas.sprite(if (selected) "container/bundle/slot_highlight_back" else "container/bundle/slot_background", cx, ry, 24, 24)
                    drawItem?.invoke(preview.contents[slot], cx + 4, ry + 4)
                    if (selected) canvas.sprite("container/bundle/slot_highlight_front", cx, ry, 24, 24)
                }
            }
            cy += preview.rows * 24
        }
        cy += 4
        for (draw in bundleBar(preview, x, cy)) canvas.draw(draw)
        val barKey = preview.barKey
        if (barKey != null) {
            val label = session.language.tr(barKey)
            hud.text(label, x + (96 - hud.width(label)) / 2, cy + 3)
        }
    }

    /**
     * Draws active effects beside the player inventory or creative screen (Active effects rules 1 to 7).
     * Returns a compact hover tooltip `[name, duration]` when the mouse is over a compact row, else null.
     */
    fun effectDisplayName(lang: Translator, effect: StatusEffectInstance): ChatComponent {
        val base = (effect.type as? Identified)?.identifier?.let { lang.tr("effect.${it.namespace}.${it.path}") } ?: TextComponent(effect.type.toString())
        val suffix = ContainerFormulas.effectLevelSuffix(effect.amplifier) ?: return base
        return BaseComponent(base, TextComponent(" "), lang.tr(suffix))
    }

    private fun effectKey(effect: StatusEffectInstance) = HudSpec.EffectKey(
        effect.ambient,
        effect.infinite,
        if (effect.infinite) -1 else effect.remaining,
        (effect.type as? Colored)?.color?.rgb ?: 0,
    )

    fun loadEffectIcon(gui: GUIRenderer, icons: MutableMap<ResourceLocation, DynamicTexture>, id: ResourceLocation): DynamicTexture = icons.getOrPut(id) {
        val texture = ResourceLocation(id.namespace, "mob_effect/${id.path}").texture()
        val assets = gui.context.environment.assets
        gui.context.textures.dynamic.pushRaw("mob_effect:$id" to assets) { assets[texture].readAllBytes() }
    }
}
