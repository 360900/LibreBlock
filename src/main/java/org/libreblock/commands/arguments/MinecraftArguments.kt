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

import de.bixilon.kutil.bit.BitByte.isBitMask
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import java.util.UUID
import java.util.regex.Pattern

// --- Rule 38: Primitives ---

object BoolArgumentType : CommandArgumentType<Boolean> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Boolean = reader.readBoolean()
    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestStrings(listOf("true", "false"), builder)
}

class IntegerArgumentType(
    val min: Int = Int.MIN_VALUE,
    val max: Int = Int.MAX_VALUE,
) : CommandArgumentType<Int> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Int {
        val start = reader.cursor
        val value = reader.readInt()
        if (value < min) CommandSyntaxError.resetAndThrow(reader, start, "argument.integer.low", min, value)
        if (value > max) CommandSyntaxError.resetAndThrow(reader, start, "argument.integer.big", max, value)
        return value
    }
}

class LongArgumentType(
    val min: Long = Long.MIN_VALUE,
    val max: Long = Long.MAX_VALUE,
) : CommandArgumentType<Long> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Long {
        val start = reader.cursor
        val value = reader.readLong()
        if (value < min) CommandSyntaxError.resetAndThrow(reader, start, "argument.long.low", min, value)
        if (value > max) CommandSyntaxError.resetAndThrow(reader, start, "argument.long.big", max, value)
        return value
    }
}

class FloatArgumentType(
    val min: Float = -Float.MAX_VALUE,
    val max: Float = Float.MAX_VALUE,
) : CommandArgumentType<Float> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Float {
        val start = reader.cursor
        val value = reader.readFloat()
        if (value < min) CommandSyntaxError.resetAndThrow(reader, start, "argument.float.low", min, value)
        if (value > max) CommandSyntaxError.resetAndThrow(reader, start, "argument.float.big", max, value)
        return value
    }
}

class DoubleArgumentType(
    val min: Double = -Double.MAX_VALUE,
    val max: Double = Double.MAX_VALUE,
) : CommandArgumentType<Double> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Double {
        val start = reader.cursor
        val value = reader.readDouble()
        if (value < min) CommandSyntaxError.resetAndThrow(reader, start, "argument.double.low", min, value)
        if (value > max) CommandSyntaxError.resetAndThrow(reader, start, "argument.double.big", max, value)
        return value
    }
}

// --- Rule 39: Strings ---

object GreedyStringArgumentType : CommandArgumentType<String> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): String {
        val rest = reader.remaining
        reader.cursor = reader.totalLength
        return rest
    }
}

object QuotedStringArgumentType : CommandArgumentType<String> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): String = reader.readString()
}

object WordArgumentType : CommandArgumentType<String> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): String = reader.readUnquotedString()
}

// --- Rule 40: Angle ---

data class ParsedAngle(val value: Float, val relative: Boolean)

object AngleArgumentType : CommandArgumentType<ParsedAngle> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedAngle {
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.angle.incomplete")
        }
        val relative = if (reader.peek() == '~') {
            reader.skip()
            true
        } else {
            false
        }
        val value = if (reader.canRead() && reader.peek() != ' ') reader.readFloat() else 0.0f
        if (!value.isFinite()) {
            throw CommandSyntaxError.at(reader, "argument.angle.invalid")
        }
        return ParsedAngle(value, relative)
    }
}

// --- Rules 41–43: Coordinates & Rotation ---

object BlockPosArgumentType : CommandArgumentType<ParsedCoordinates3D> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedCoordinates3D =
        CoordinateReader.read3D(reader, integer = true, autoCenter = false)

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        CoordinateSuggester.suggest3D(builder, integerTarget = true, context = context) { candidate ->
            try {
                val r = BrigadierReader(candidate)
                parse(r, context)
                !r.canRead()
            } catch (_: CommandSyntaxError) {
                false
            }
        }
}

object ColumnPosArgumentType : CommandArgumentType<ParsedCoordinates2D> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedCoordinates2D =
        CoordinateReader.read2D(reader, integer = true, autoCenter = false)

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        CoordinateSuggester.suggest2D(builder, integerTarget = true, context = context) { candidate ->
            try {
                val r = BrigadierReader(candidate)
                parse(r, context)
                !r.canRead()
            } catch (_: CommandSyntaxError) {
                false
            }
        }
}

class Vec3ArgumentType(val autoCenter: Boolean = true) : CommandArgumentType<ParsedCoordinates3D> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedCoordinates3D =
        CoordinateReader.read3D(reader, integer = false, autoCenter = autoCenter)

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        CoordinateSuggester.suggest3D(builder, integerTarget = false, context = context) { candidate ->
            try {
                val r = BrigadierReader(candidate)
                parse(r, context)
                !r.canRead()
            } catch (_: CommandSyntaxError) {
                false
            }
        }
}

class Vec2ArgumentType(val autoCenter: Boolean = true) : CommandArgumentType<ParsedCoordinates2D> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedCoordinates2D =
        CoordinateReader.read2D(reader, integer = false, autoCenter = autoCenter)

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        CoordinateSuggester.suggest2D(builder, integerTarget = false, context = context) { candidate ->
            try {
                val r = BrigadierReader(candidate)
                parse(r, context)
                !r.canRead()
            } catch (_: CommandSyntaxError) {
                false
            }
        }
}

data class ParsedRotation(val yaw: WorldCoordinate, val pitch: WorldCoordinate)

object RotationArgumentType : CommandArgumentType<ParsedRotation> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedRotation {
        val start = reader.cursor
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "argument.rotation.incomplete")
        }
        val yaw = CoordinateReader.readWorldDouble(reader, center = false)
        if (!reader.canRead() || reader.peek() != ' ') {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.rotation.incomplete")
        }
        reader.skip()
        val pitch = CoordinateReader.readWorldDouble(reader, center = false)
        return ParsedRotation(yaw, pitch)
    }
}

// --- Rule 44: Swizzle ---

object SwizzleArgumentType : CommandArgumentType<Set<Char>> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Set<Char> {
        val axes = linkedSetOf<Char>()
        while (reader.canRead() && reader.peek() != ' ') {
            val c = reader.read()
            if ((c != 'x' && c != 'y' && c != 'z') || !axes.add(c)) {
                throw CommandSyntaxError.at(reader, "arguments.swizzle.invalid")
            }
        }
        return axes
    }
}

// --- Rules 45–48: Entity, GameProfile, ScoreHolder, Message ---

class EntityArgumentType(
    val single: Boolean,
    val playersOnly: Boolean,
) : CommandArgumentType<ParsedEntitySelector> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedEntitySelector {
        val parser = EntitySelectorParser(reader, context.canUseSelectors(), context)
        val parsed = parser.parse()
        if (single && parsed.maxResults > 1) {
            val key = if (playersOnly) "argument.player.toomany" else "argument.entity.toomany"
            throw CommandSyntaxError.at(reader.input, 0, key)
        }
        if (playersOnly && parsed.includesEntities && !parsed.isSelf) {
            throw CommandSyntaxError.at(reader.input, 0, "argument.player.entities")
        }
        return parsed
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult {
        val reader = BrigadierReader(builder.input, builder.start)
        val parser = EntitySelectorParser(reader, context.canUseSelectors(), context)
        try {
            parser.parse()
        } catch (_: CommandSyntaxError) {
        }
        return parser.fillSuggestions(builder) { b ->
            val names = LinkedHashSet<String>()
            names.addAll(context.onlinePlayerNames())
            if (!playersOnly) {
                context.targetedEntityUuid()?.let { names += it.toString().lowercase() }
            }
            SuggestionMatcher.suggestStrings(names, b)
        }
    }
}

sealed interface ParsedGameProfile {
    data class Selector(val selector: ParsedEntitySelector) : ParsedGameProfile
    data class Name(val name: String) : ParsedGameProfile
}

object GameProfileArgumentType : CommandArgumentType<ParsedGameProfile> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedGameProfile {
        if (reader.canRead() && reader.peek() == '@') {
            val parser = EntitySelectorParser(reader, context.canUseSelectors(), context)
            val parsed = parser.parse()
            if (parsed.includesEntities) {
                throw CommandSyntaxError.at(reader, "argument.player.entities")
            }
            return ParsedGameProfile.Selector(parsed)
        }
        return ParsedGameProfile.Name(reader.readUntilSpace())
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult {
        val reader = BrigadierReader(builder.input, builder.start)
        val parser = EntitySelectorParser(reader, context.canUseSelectors(), context)
        try {
            parser.parse()
        } catch (_: CommandSyntaxError) {
        }
        return parser.fillSuggestions(builder) { b ->
            SuggestionMatcher.suggestStrings(context.onlinePlayerNames(), b)
        }
    }
}

sealed interface ParsedScoreHolder {
    data class Selector(val selector: ParsedEntitySelector) : ParsedScoreHolder
    data object Wildcard : ParsedScoreHolder
    data class FakeName(val name: String) : ParsedScoreHolder
    data class EntityUuid(val uuid: UUID) : ParsedScoreHolder
    data class Name(val name: String) : ParsedScoreHolder
}

class ScoreHolderArgumentType(val multiple: Boolean) : CommandArgumentType<ParsedScoreHolder> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedScoreHolder {
        if (reader.canRead() && reader.peek() == '@') {
            val parser = EntitySelectorParser(reader, context.canUseSelectors(), context)
            val parsed = parser.parse()
            if (!multiple && parsed.maxResults > 1) {
                throw CommandSyntaxError.at(reader, "argument.entity.toomany")
            }
            return ParsedScoreHolder.Selector(parsed)
        }
        val token = reader.readUntilSpace()
        if (token == "*") return ParsedScoreHolder.Wildcard
        if (token.startsWith("#")) return ParsedScoreHolder.FakeName(token)
        val uuid = try {
            UUID.fromString(token)
        } catch (_: IllegalArgumentException) {
            null
        }
        if (uuid != null) return ParsedScoreHolder.EntityUuid(uuid)
        return ParsedScoreHolder.Name(token)
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionResult.EMPTY
}

data class ParsedMessage(val text: String, val selectors: List<Pair<IntRange, ParsedEntitySelector>>)

object MessageArgumentType : CommandArgumentType<ParsedMessage> {
    const val MAX_LENGTH = 256
    override val isSignedMessage: Boolean = true

    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedMessage {
        val start = reader.cursor
        val remaining = reader.remaining
        if (remaining.length > MAX_LENGTH) {
            throw CommandSyntaxError.withoutPosition("argument.message.too_long", remaining.length, MAX_LENGTH)
        }
        val selectors = mutableListOf<Pair<IntRange, ParsedEntitySelector>>()
        if (context.canUseSelectors()) {
            while (reader.canRead()) {
                if (reader.peek() == '@') {
                    val selStart = reader.cursor
                    try {
                        val parsed = EntitySelectorParser(reader, allowSelectors = true, context = context).parse()
                        selectors += (selStart..reader.cursor) to parsed
                    } catch (e: CommandSyntaxError) {
                        if (e.key == "argument.entity.selector.missing" || e.key == "argument.entity.selector.unknown") {
                            reader.cursor = selStart + 1
                        } else {
                            throw e
                        }
                    }
                } else {
                    reader.skip()
                }
            }
        } else {
            reader.cursor = reader.totalLength
        }
        return ParsedMessage(reader.input.substring(start), selectors)
    }
}

// --- Rule 49: Resource types ---

class ResourceArgumentType(val registry: ResourceLocation) : CommandArgumentType<ResourceLocation> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ResourceLocation {
        val id = IdentifierReader.read(reader)
        if (!context.registries.hasElementInParseGetters(registry, id)) {
            throw CommandSyntaxError.at(reader, "argument.resource.not_found", id.toString(), registry.toString())
        }
        return id
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestRegistry(registry, RegistrySuggestionKind.ELEMENTS, context, builder)
}

data class ParsedResourceOrTag(val id: ResourceLocation, val isTag: Boolean)

class ResourceOrTagArgumentType(val registry: ResourceLocation) : CommandArgumentType<ParsedResourceOrTag> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedResourceOrTag {
        if (reader.canRead() && reader.peek() == '#') {
            val hashPos = reader.cursor
            reader.skip()
            val id = IdentifierReader.read(reader)
            if (!context.registries.hasTagInParseGetters(registry, id)) {
                val err = CommandSyntaxError.at(reader, "argument.resource_tag.not_found", id.toString(), registry.toString())
                reader.cursor = hashPos
                throw err
            }
            return ParsedResourceOrTag(id, isTag = true)
        }
        val id = IdentifierReader.read(reader)
        if (!context.registries.hasElementInParseGetters(registry, id)) {
            throw CommandSyntaxError.at(reader, "argument.resource.not_found", id.toString(), registry.toString())
        }
        return ParsedResourceOrTag(id, isTag = false)
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestRegistry(registry, RegistrySuggestionKind.ALL, context, builder)
}

class ResourceSelectorArgumentType(val registry: ResourceLocation) : CommandArgumentType<String> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): String {
        val start = reader.cursor
        while (reader.canRead() && (IdentifierReader.isAllowedChar(reader.peek()) || reader.peek() == '*' || reader.peek() == '?')) {
            reader.skip()
        }
        val raw = reader.input.substring(start, reader.cursor)
        return if (':' in raw) raw else "minecraft:$raw"
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestRegistry(registry, RegistrySuggestionKind.ELEMENTS, context, builder)
}

object ResourceLocationArgumentType : CommandArgumentType<ResourceLocation> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ResourceLocation =
        IdentifierReader.read(reader)
}

// --- Rule 50: Inline-or-reference & slot_source ---

sealed interface ParsedInlineOrRef {
    data class Reference(val id: ResourceLocation) : ParsedInlineOrRef
    data class Inline(val value: Any) : ParsedInlineOrRef
    data class SlotRange(val name: String, val slots: IntArray) : ParsedInlineOrRef
}

open class InlineOrReferenceArgumentType(
    val registry: ResourceLocation,
    val lootContextSet: Int? = null,
) : CommandArgumentType<ParsedInlineOrRef> {

    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedInlineOrRef {
        val start = reader.cursor
        val id = try {
            IdentifierReader.readNonEmpty(reader)
        } catch (_: CommandSyntaxError) {
            reader.cursor = start
            null
        }
        if (id != null) {
            if (!context.registries.hasElementInParseGetters(registry, id)) {
                CommandSyntaxError.resetAndThrow(reader, start, "argument.resource_or_id.no_such_element", id.toString(), registry.toString())
            }
            return ParsedInlineOrRef.Reference(id)
        }
        val value = try {
            SnbtGrammar.parseValue(reader)
        } catch (e: CommandSyntaxError) {
            throw e
        }
        val decodeError = validateInline(value, context)
        if (decodeError != null) {
            throw CommandSyntaxError.at(reader, "argument.resource_or_id.failed_to_parse", decodeError)
        }
        return ParsedInlineOrRef.Inline(value)
    }

    protected open fun validateInline(value: Any, context: CommandParseContext): String? = try {
        if (registry.path == "dialog") DialogCodec.decode(value, null, null, DialogCodec.ANY, registryAccess = true) else InlineRegistryValues(context.registries).decode(registry, value)
        null
    } catch (error: Exception) {
        decodeMessage(error, value)
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestRegistry(registry, RegistrySuggestionKind.ELEMENTS, context, builder)
}

class SlotSourceArgumentType(lootContextSet: Int) :
    InlineOrReferenceArgumentType(minecraft("slot_source"), lootContextSet) {

    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedInlineOrRef {
        val start = reader.cursor
        val token = reader.readUntilSpace()
        val slots = ItemSlotTable.ALL_SLOTS[token]
        if (slots != null) {
            return ParsedInlineOrRef.SlotRange(token, slots)
        }
        reader.cursor = start
        return super.parse(reader, context)
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult {
        SuggestionMatcher.suggestStrings(ItemSlotTable.ALL_SLOTS.keys, builder)
        return SuggestionMatcher.suggestRegistry(registry, RegistrySuggestionKind.ELEMENTS, context, builder)
    }
}

// --- Rule 51: Dimension ---

object DimensionArgumentType : CommandArgumentType<ResourceLocation> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ResourceLocation =
        IdentifierReader.read(reader)

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestIdentifiers(context.knownDimensions(), builder)
}

// --- Rules 73–76: NBT, Component, Style, NBT Path ---

object NbtTagArgumentType : CommandArgumentType<Any> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Any =
        SnbtGrammar.parseValue(reader)

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SnbtGrammar.suggest(builder)
}

object NbtCompoundTagArgumentType : CommandArgumentType<Map<String, Any>> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Map<String, Any> =
        SnbtGrammar.parseCompound(reader)
}

object ComponentArgumentType : CommandArgumentType<Any> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Any {
        val start = reader.cursor
        val value = SnbtGrammar.parseValue(reader)
        try {
            TextComponentDecoder.strict { TextComponentDecoder.decode(value) }
        } catch (e: Exception) {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.component.invalid", decodeMessage(e, value))
        }
        ComponentReferences.text(context.registries, value)?.let { CommandSyntaxError.resetAndThrow(reader, start, "argument.component.invalid", it) }
        return value
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SnbtGrammar.suggest(builder)
}

object StyleArgumentType : CommandArgumentType<Map<String, Any>> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Map<String, Any> {
        val start = reader.cursor
        val value = SnbtGrammar.parseValue(reader)
        if (value !is Map<*, *>) {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.style.invalid", "Not a map: $value")
        }
        try {
            NbtComponents.requireStyle(value)
        } catch (e: IllegalArgumentException) {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.style.invalid", decodeMessage(e, value))
        }
        ComponentReferences.style(context.registries, value)?.let { CommandSyntaxError.resetAndThrow(reader, start, "argument.style.invalid", it) }
        @Suppress("UNCHECKED_CAST")
        return value as Map<String, Any>
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SnbtGrammar.suggest(builder)
}

object NbtPathArgumentType : CommandArgumentType<List<NbtPathNode>> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): List<NbtPathNode> =
        NbtPathParser.parse(reader)
}

// --- Rule 82: Hex Color ---

object HexColorArgumentType : CommandArgumentType<Int> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Int {
        val text = reader.readUnquotedString()
        val r: Int
        val g: Int
        val b: Int
        when (text.length) {
            3 -> {
                r = (Integer.parseInt(text.substring(0, 1), 16) * 17) and 0xFF
                g = (Integer.parseInt(text.substring(1, 2), 16) * 17) and 0xFF
                b = (Integer.parseInt(text.substring(2, 3), 16) * 17) and 0xFF
            }

            6 -> {
                r = Integer.parseInt(text.substring(0, 2), 16) and 0xFF
                g = Integer.parseInt(text.substring(2, 4), 16) and 0xFF
                b = Integer.parseInt(text.substring(4, 6), 16) and 0xFF
            }

            else -> throw CommandSyntaxError.at(reader, "argument.hexcolor.invalid", text)
        }
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestStrings(listOf("F00", "FF0000"), builder)
}

// --- Rule 83: Time ---

class TimeArgumentType(
    val min: Int = Int.MIN_VALUE,
    val max: Int = Int.MAX_VALUE,
) : CommandArgumentType<Int> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Int {
        val value = reader.readDouble()
        val unit = reader.readUnquotedString()
        val factor = when (unit) {
            "d" -> 24000
            "s" -> 20
            "t", "" -> 1
            else -> throw CommandSyntaxError.at(reader, "argument.time.invalid_unit")
        }
        val ticks: Long = Math.round(value * factor)
        if (ticks < min) {
            throw CommandSyntaxError.at(reader, "argument.time.tick_count_too_low", min, ticks)
        }
        if (ticks > max) {
            throw CommandSyntaxError.at(reader, "argument.time.tick_count_too_high", max, ticks)
        }
        return ticks.toInt()
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult {
        val probe = BrigadierReader(builder.remaining)
        try {
            probe.readFloat()
        } catch (_: CommandSyntaxError) {
            return SuggestionResult.EMPTY
        }
        val unitBuilder = builder.createOffset(builder.start + probe.cursor)
        return SuggestionMatcher.suggestStrings(listOf("d", "s", "t", ""), unitBuilder)
    }
}

// --- Rule 84: UUID ---

object UuidArgumentType : CommandArgumentType<UUID> {
    private fun isUuidChar(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' || c == '-'

    override fun parse(reader: BrigadierReader, context: CommandParseContext): UUID {
        val start = reader.cursor
        while (reader.canRead() && isUuidChar(reader.peek())) {
            reader.skip()
        }
        val run = reader.input.substring(start, reader.cursor)
        return try {
            UUID.fromString(run)
        } catch (_: IllegalArgumentException) {
            CommandSyntaxError.resetAndThrow(reader, start, "argument.uuid.invalid")
        }
    }
}

// --- Rule 85: Named values ---

class NamedEnumArgumentType(
    val values: List<String>,
    val errorKey: String,
    val resetOnError: Boolean = false,
) : CommandArgumentType<String> {
    private val valueSet = values.toSet()

    override fun parse(reader: BrigadierReader, context: CommandParseContext): String {
        val start = reader.cursor
        val word = reader.readUnquotedString()
        if (word in valueSet) return word
        if (resetOnError) {
            CommandSyntaxError.resetAndThrow(reader, start, errorKey, word)
        }
        throw CommandSyntaxError.at(reader, errorKey, word)
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestStrings(values, builder)
}

object NamedValues {
    val TEAM_COLORS = listOf(
        "black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple",
        "gold", "gray", "dark_gray", "blue", "green", "aqua", "red", "light_purple",
        "yellow", "white",
    )

    val HEIGHTMAP = NamedEnumArgumentType(
        listOf("world_surface", "ocean_floor", "motion_blocking", "motion_blocking_no_leaves"),
        "argument.enum.invalid",
    )
    val TEMPLATE_MIRROR = NamedEnumArgumentType(
        listOf("none", "left_right", "front_back"),
        "argument.enum.invalid",
    )
    val TEMPLATE_ROTATION = NamedEnumArgumentType(
        listOf("none", "clockwise_90", "180", "counterclockwise_90"),
        "argument.enum.invalid",
    )
    val GAMEMODE = NamedEnumArgumentType(
        listOf("survival", "creative", "adventure", "spectator"),
        "argument.gamemode.invalid",
    )
    val SWING_ANIMATION = NamedEnumArgumentType(
        listOf("none", "whack", "stab"),
        "argument.swing_animation.invalid",
    )
    val TEAM_COLOR = NamedEnumArgumentType(
        TEAM_COLORS,
        "argument.color.invalid",
    )
    val ENTITY_ANCHOR = NamedEnumArgumentType(
        listOf("feet", "eyes"),
        "argument.anchor.invalid",
        resetOnError = true,
    )
}

// --- Rule 86: Scoreboard Slot ---

object ScoreboardSlotArgumentType : CommandArgumentType<String> {
    val SLOTS: List<String> = listOf("list", "sidebar", "below_name") +
        NamedValues.TEAM_COLORS.map { "sidebar.team.$it" }
    private val SLOT_SET = SLOTS.toSet()

    override fun parse(reader: BrigadierReader, context: CommandParseContext): String {
        val word = reader.readUnquotedString()
        if (word in SLOT_SET) return word
        throw CommandSyntaxError.at(reader, "argument.scoreboardDisplaySlot.invalid", word)
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestStrings(SLOTS, builder)
}

// --- Rule 87: Operation ---

enum class ScoreOperation(val symbol: String) {
    ASSIGN("="),
    ADD("+="),
    SUBTRACT("-="),
    MULTIPLY("*="),
    DIVIDE("/="),
    MODULO("%="),
    MIN("<"),
    MAX(">"),
    SWAP("><"),
    ;

    companion object {
        val BY_SYMBOL = entries.associateBy { it.symbol }
        val SYMBOLS = entries.map { it.symbol }
    }
}

object OperationArgumentType : CommandArgumentType<ScoreOperation> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): ScoreOperation {
        if (!reader.canRead()) {
            throw CommandSyntaxError.at(reader, "arguments.operation.invalid")
        }
        val token = reader.readUntilSpace()
        return ScoreOperation.BY_SYMBOL[token]
            ?: throw CommandSyntaxError.withoutPosition("arguments.operation.invalid")
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestStrings(ScoreOperation.SYMBOLS, builder)
}

// --- Rule 88: Objective ---

object ObjectiveArgumentType : CommandArgumentType<String> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): String = reader.readUnquotedString()
    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionResult.AskServer
}

// --- Rule 89: Team ---

object TeamArgumentType : CommandArgumentType<String> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): String = reader.readUnquotedString()
    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestStrings(context.scoreboardTeams(), builder)
}

// --- Rule 90: Objective Criteria ---

sealed interface ParsedObjectiveCriteria {
    data class Simple(val name: String) : ParsedObjectiveCriteria
    data class Stat(val statType: ResourceLocation, val value: ResourceLocation) : ParsedObjectiveCriteria
}

object ObjectiveCriteriaArgumentType : CommandArgumentType<ParsedObjectiveCriteria> {
    val SIMPLE_NAMES: List<String> = listOf(
        "dummy", "trigger", "deathCount", "playerKillCount", "totalKillCount",
        "health", "food", "air", "armor", "xp", "level",
    ) + NamedValues.TEAM_COLORS.map { "teamkill.$it" } +
        NamedValues.TEAM_COLORS.map { "killedByTeam.$it" }
    private val SIMPLE_SET = SIMPLE_NAMES.toSet()

    override fun parse(reader: BrigadierReader, context: CommandParseContext): ParsedObjectiveCriteria {
        val start = reader.cursor
        val token = reader.readUntilSpace()
        if (token in SIMPLE_SET) {
            return ParsedObjectiveCriteria.Simple(token)
        }
        val colon = token.indexOf(':')
        if (colon >= 0) {
            val statPart = replaceFirstDotWithColon(token.substring(0, colon))
            val valuePart = replaceFirstDotWithColon(token.substring(colon + 1))
            val statId = parseStrictIdOrThrowRuntime(statPart)
            val valueId = parseStrictIdOrThrowRuntime(valuePart)
            val values = context.registries.statTypeValues(statId)
            if (values != null && valueId in values) {
                return ParsedObjectiveCriteria.Stat(statId, valueId)
            }
            if (values == null && statId in context.registries.statTypes() && !context.registries.hasLookupRegistry(CommandRegistryView.STAT_TYPE_TO_REGISTRY[statId] ?: statId)) {
                return ParsedObjectiveCriteria.Stat(statId, valueId)
            }
        }
        CommandSyntaxError.resetAndThrow(reader, start, "argument.criteria.invalid", token)
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult {
        val candidates = mutableListOf<String>()
        candidates.addAll(SIMPLE_NAMES)
        for (statType in context.registries.statTypes()) {
            val values = context.registries.statTypeValues(statType) ?: continue
            val statText = "${statType.namespace}.${statType.path}"
            for (v in values) {
                candidates += "$statText:${v.namespace}.${v.path}"
            }
        }
        return SuggestionMatcher.suggestStrings(candidates, builder)
    }

    private fun replaceFirstDotWithColon(part: String): String {
        val dot = part.indexOf('.')
        return if (dot >= 0) part.substring(0, dot) + ":" + part.substring(dot + 1) else part
    }

    private fun parseStrictIdOrThrowRuntime(raw: String): ResourceLocation {
        return IdentifierReader.parseOrNull(raw)
            ?: throw IllegalArgumentException("Non [a-z0-9/._-] character in resource location: $raw")
    }
}

// --- Rule 91: Item Slot & Item Slots ---

object ItemSlotTable {
    val ALL_SLOTS: Map<String, IntArray>
    val SINGLE_SLOTS: Map<String, Int>

    init {
        val all = linkedMapOf<String, IntArray>()
        val single = linkedMapOf<String, Int>()

        fun addSingle(name: String, slot: Int) {
            all[name] = intArrayOf(slot)
            single[name] = slot
        }

        fun addRange(prefix: String, startSlot: Int, count: Int) {
            val range = IntArray(count) { startSlot + it }
            for (i in 0 until count) {
                addSingle("$prefix.$i", startSlot + i)
            }
            all["$prefix.*"] = range
        }

        addSingle("contents", 0)
        addRange("container", 0, 54)
        addRange("hotbar", 0, 9)
        addRange("inventory", 9, 27)
        addRange("enderchest", 200, 27)
        addRange("mob.inventory", 300, 8)
        addRange("horse", 500, 15)

        addSingle("weapon", 98)
        addSingle("weapon.mainhand", 98)
        addSingle("weapon.offhand", 99)
        all["weapon.*"] = intArrayOf(98, 99)

        addSingle("armor.feet", 100)
        addSingle("armor.legs", 101)
        addSingle("armor.chest", 102)
        addSingle("armor.head", 103)
        addSingle("armor.body", 105)
        all["armor.*"] = intArrayOf(103, 102, 101, 100, 105)

        addSingle("saddle", 106)
        addSingle("horse.chest", 499)
        addSingle("player.cursor", 499)
        addRange("player.crafting", 500, 4)

        ALL_SLOTS = all
        SINGLE_SLOTS = single
    }
}

object ItemSlotArgumentType : CommandArgumentType<Int> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): Int {
        val token = reader.readUntilSpace()
        val slots = ItemSlotTable.ALL_SLOTS[token]
            ?: throw CommandSyntaxError.at(reader, "slot.unknown", token)
        if (slots.size != 1) {
            throw CommandSyntaxError.at(reader, "slot.only_single_allowed", token)
        }
        return slots[0]
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestStrings(ItemSlotTable.SINGLE_SLOTS.keys, builder)
}

object ItemSlotsArgumentType : CommandArgumentType<IntArray> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): IntArray {
        val token = reader.readUntilSpace()
        return ItemSlotTable.ALL_SLOTS[token]
            ?: throw CommandSyntaxError.at(reader, "slot.unknown", token)
    }

    override fun listSuggestions(context: CommandParseContext, builder: SuggestionCollector): SuggestionResult =
        SuggestionMatcher.suggestStrings(ItemSlotTable.ALL_SLOTS.keys, builder)
}

// --- Rule 92: Pattern ---

class PatternArgumentType(
    val pattern: Pattern,
    val customErrorMessage: ChatComponent? = null,
) : CommandArgumentType<String> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): String {
        val start = reader.cursor
        val matcher = pattern.matcher(reader.input).region(start, reader.totalLength)
        if (matcher.lookingAt()) {
            reader.cursor = matcher.end()
            return matcher.group()
        }
        if (customErrorMessage != null) {
            throw CommandSyntaxError(
                key = "argument.pattern.not_matched",
                input = reader.input,
                position = start,
                customMessage = customErrorMessage,
            )
        }
        throw CommandSyntaxError.at(reader, "argument.pattern.not_matched")
    }
}

// --- Wire decoder for all 63 argument types (ids 0..62) ---

object MinecraftArgumentTypes {
    private const val MAX_LOOT_CONTEXT = 31

    fun read(typeId: ResourceLocation, buffer: PlayInByteBuffer): CommandArgumentType<*> = when (typeId.path) {
        "angle" -> AngleArgumentType
        "block_pos" -> BlockPosArgumentType
        "block_predicate" -> BlockArgumentType(allowTags = true)
        "block_state" -> BlockArgumentType(allowTags = false)
        "bool" -> BoolArgumentType
        "column_pos" -> ColumnPosArgumentType
        "component" -> ComponentArgumentType
        "context_float_provider" -> InlineOrReferenceArgumentType(minecraft("context_float_provider"), readLootContext(buffer))
        "context_int_provider" -> InlineOrReferenceArgumentType(minecraft("context_int_provider"), readLootContext(buffer))
        "dialog" -> InlineOrReferenceArgumentType(minecraft("dialog"))
        "dimension" -> DimensionArgumentType
        "double" -> {
            val flags = buffer.readUnsignedByte()
            val min = if (flags.isBitMask(0x01)) buffer.readDouble() else -Double.MAX_VALUE
            val max = if (flags.isBitMask(0x02)) buffer.readDouble() else Double.MAX_VALUE
            DoubleArgumentType(min, max)
        }
        "entity" -> {
            val flags = buffer.readUnsignedByte()
            EntityArgumentType(single = flags.isBitMask(0x01), playersOnly = flags.isBitMask(0x02))
        }
        "entity_anchor" -> NamedValues.ENTITY_ANCHOR
        "feature" -> InlineOrReferenceArgumentType(minecraft("worldgen/configured_feature"))
        "float" -> {
            val flags = buffer.readUnsignedByte()
            val min = if (flags.isBitMask(0x01)) buffer.readFloat() else -Float.MAX_VALUE
            val max = if (flags.isBitMask(0x02)) buffer.readFloat() else Float.MAX_VALUE
            FloatArgumentType(min, max)
        }
        "float_range" -> FloatRangeArgumentType
        "function" -> FunctionArgumentType
        "game_profile" -> GameProfileArgumentType
        "gamemode" -> NamedValues.GAMEMODE
        "greedy_string" -> GreedyStringArgumentType
        "heightmap" -> NamedValues.HEIGHTMAP
        "hex_color" -> HexColorArgumentType
        "int_range" -> IntRangeArgumentType
        "integer" -> {
            val flags = buffer.readUnsignedByte()
            val min = if (flags.isBitMask(0x01)) buffer.readInt() else Int.MIN_VALUE
            val max = if (flags.isBitMask(0x02)) buffer.readInt() else Int.MAX_VALUE
            IntegerArgumentType(min, max)
        }
        "item_predicate" -> ItemPredicateArgumentType
        "item_slot" -> ItemSlotArgumentType
        "item_slots" -> ItemSlotsArgumentType
        "item_stack" -> ItemStackArgumentType
        "long" -> {
            val flags = buffer.readUnsignedByte()
            val min = if (flags.isBitMask(0x01)) buffer.readLong() else Long.MIN_VALUE
            val max = if (flags.isBitMask(0x02)) buffer.readLong() else Long.MAX_VALUE
            LongArgumentType(min, max)
        }
        "loot_modifier" -> InlineOrReferenceArgumentType(minecraft("item_modifier"), readLootContext(buffer))
        "loot_predicate" -> InlineOrReferenceArgumentType(minecraft("predicate"), readLootContext(buffer))
        "loot_table" -> InlineOrReferenceArgumentType(minecraft("loot_table"), readLootContext(buffer))
        "message" -> MessageArgumentType
        "nbt_compound_tag" -> NbtCompoundTagArgumentType
        "nbt_path" -> NbtPathArgumentType
        "nbt_tag" -> NbtTagArgumentType
        "objective" -> ObjectiveArgumentType
        "objective_criteria" -> ObjectiveCriteriaArgumentType
        "operation" -> OperationArgumentType
        "particle" -> ParticleArgumentType
        "pattern" -> {
            val regex = try {
                Pattern.compile(buffer.readString())
            } catch (e: Exception) {
                throw IllegalArgumentException("Invalid command pattern", e)
            }
            val message = buffer.readOptional { buffer.readNbtChatComponent() }
            PatternArgumentType(regex, message)
        }
        "quoted_string" -> QuotedStringArgumentType
        "resource" -> ResourceArgumentType(buffer.readResourceLocation())
        "resource_location" -> ResourceLocationArgumentType
        "resource_or_tag" -> ResourceOrTagArgumentType(buffer.readResourceLocation())
        "resource_selector" -> ResourceSelectorArgumentType(buffer.readResourceLocation())
        "rotation" -> RotationArgumentType
        "score_holder" -> ScoreHolderArgumentType(buffer.readBoolean())
        "scoreboard_slot" -> ScoreboardSlotArgumentType
        "slot_source" -> SlotSourceArgumentType(readLootContext(buffer))
        "style" -> StyleArgumentType
        "swing_animation" -> NamedValues.SWING_ANIMATION
        "swizzle" -> SwizzleArgumentType
        "team" -> TeamArgumentType
        "team_color" -> NamedValues.TEAM_COLOR
        "template_mirror" -> NamedValues.TEMPLATE_MIRROR
        "template_rotation" -> NamedValues.TEMPLATE_ROTATION
        "time" -> {
            val flags = buffer.readUnsignedByte()
            val min = if (flags.isBitMask(0x01)) buffer.readInt() else Int.MIN_VALUE
            val max = if (flags.isBitMask(0x02)) buffer.readInt() else Int.MAX_VALUE
            TimeArgumentType(min, max)
        }
        "uuid" -> UuidArgumentType
        "vec2" -> Vec2ArgumentType(buffer.readBoolean())
        "vec3" -> Vec3ArgumentType(buffer.readBoolean())
        "word" -> WordArgumentType
        else -> throw IllegalArgumentException("Unknown command argument type: $typeId")
    }

    private fun readLootContext(buffer: PlayInByteBuffer): Int {
        val id = buffer.readVarInt()
        check(id in 0..MAX_LOOT_CONTEXT) { "Loot context set id outside 0..$MAX_LOOT_CONTEXT" }
        return id
    }
}

object IntRangeArgumentType : CommandArgumentType<IntBounds> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): IntBounds =
        RangeReader.readIntRange(reader)
}

object FloatRangeArgumentType : CommandArgumentType<DoubleBounds> {
    override fun parse(reader: BrigadierReader, context: CommandParseContext): DoubleBounds =
        RangeReader.readDoubleRange(reader)
}
