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
package org.libreblock.data.text

import de.bixilon.kutil.enums.BitEnumSet
import de.bixilon.kutil.json.MutableJsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.events.hover.HoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.TextStyle
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.protocol.protocol.ProtocolDefinition


// TODO: make this one immutable
open class TextComponent(
    message: Any? = "",
    override var color: RGBAColor? = null,
    override val formatting: BitEnumSet<FormattingCodes> = FormattingCodes.set(),
    var font: ResourceLocation? = null,
    var clickEvent: ClickEvent? = null,
    var hoverEvent: HoverEvent? = null,
    var shadowColor: Int? = null,
    var insertion: String? = null,
) : ChatComponent, TextStyle {
    protected var text: String = message.toString().replace(ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX, '&')
    override var message: String
        get() = text
        set(value) { text = value }

    /** The text with its legacy codes, when it was read from legacy text, and the style it was read in. */
    var raw: String? = null
    var rawParent: TextComponent? = null

    /** The style of the decoded root this piece was the only child of, when the root had no text of its own and this piece overrides its style. */
    var root: TextComponent? = null

    /** Shares the budget slot of the piece right before it in the same parts list, as a later part of one source piece */
    var continuation = false

    /** The style line wrapping reads this piece in, set when its source text has a reset code */
    var wrap: WrapStyle? = null

    /** The flags set to false instead of being absent, as [flag]s; one that is in [formatting] again does not count. */
    var cleared = 0

    /** Set on a piece decoded inside an argument of a translatable text, null elsewhere. */
    var argument: TranslationArgument? = null

    override val plain: String get() = (raw ?: message).take(TextVisit.MAX_PLAIN_LENGTH)

    override fun obfuscate(): TextComponent {
        formatting += FormattingCodes.OBFUSCATED; return this
    }

    override fun bold(): TextComponent {
        formatting += FormattingCodes.BOLD; return this
    }

    override fun strikethrough(): TextComponent {
        formatting += FormattingCodes.STRIKETHROUGH; return this
    }

    override fun underline(): TextComponent {
        formatting += FormattingCodes.UNDERLINED; return this
    }

    override fun italic(): TextComponent {
        formatting += FormattingCodes.ITALIC; return this
    }

    fun clickEvent(clickEvent: ClickEvent?): TextComponent {
        this.clickEvent = clickEvent
        return this
    }

    fun hoverEvent(hoverEvent: HoverEvent?): TextComponent {
        this.hoverEvent = hoverEvent
        return this
    }

    fun color(color: RGBColor) = this.color(color.rgba())
    fun color(color: RGBAColor): TextComponent {
        this.color = color
        return this
    }

    override fun toString(): String {
        return legacy
    }

    override fun setFallbackColor(color: RGBAColor): TextComponent {
        if (this.color == null) {
            this.color = color
        }
        return this
    }

    override val ansi: String
        get() {
            val builder = StringBuilder()
            this.color?.let {
                builder.append(it.ansi)
            }

            for (formattingCode in this.formatting) {
                builder.append(formattingCode.ansi)
            }
            builder.append(this.message)
            builder.append(FormattingCodes.RESET.ansi)
            return builder.toString()
        }

    override val legacy: String
        get() {
            val builder = StringBuilder()
            ChatColors.getChar(color)?.let { builder.append(ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX).append(it) }
            for (formattingCode in this.formatting) {
                builder.append(ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX)
                builder.append(formattingCode.char)
            }
            builder.append(this.message)
            builder.append(ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX).append(FormattingCodes.RESET.char) // ToDo: This should not always be appended
            return builder.toString()
        }

    private fun serialize(boolean: Boolean): Map<String, Any> {
        if (message.isEmpty()) {
            return emptyMap()
        }
        val json: MutableJsonObject = mutableMapOf(
            "text" to message
        )

        for (formatting in formatting) {
            json[formatting.json] = if (boolean) true else 1.toByte()
        }

        color?.let { json["color"] = ChatColors.NAME_MAP.getKey(it) ?: it.toString() }

        clickEvent?.serialize(boolean)?.let { json["click_event"] = it }
        hoverEvent?.serialize(boolean)?.let { json["hover_event"] = it }

        return json
    }

    override fun toJson() = serialize(true)
    override fun toNbt() = serialize(false)

    open fun copy(message: Any? = this.message, color: RGBAColor? = this.color, formatting: BitEnumSet<FormattingCodes> = this.formatting, clickEvent: ClickEvent? = this.clickEvent, hoverEvent: HoverEvent? = this.hoverEvent, font: ResourceLocation? = this.font) = TextComponent(
        message = message,
        color = color,
        formatting = formatting,
        font = font,
        clickEvent = clickEvent,
        hoverEvent = hoverEvent,
        shadowColor = shadowColor,
        insertion = insertion,
    ).also { it.continuation = continuation; it.wrap = wrap; it.cleared = cleared }

    override val length: Int
        get() = message.length

    override fun getTextAt(pointer: Int): TextComponent {
        if (pointer < 0 || pointer > message.length) {
            throw IllegalArgumentException("Pointer out of bounds: $pointer")
        }
        return this
    }

    override fun cut(length: Int) {
        if (length <= 0) {
            throw IllegalArgumentException("Can not cut <= 0: $length")
        }
        if (length >= message.length) {
            throw IllegalArgumentException("Can not cut beyond length: $length >= ${message.length}")
        }

        message = message.substring(0, length)
    }

    override fun copy(): ChatComponent {
        return copy(message = message, formatting = formatting.copy()).also { it.raw = raw; it.rawParent = rawParent; it.root = root; it.argument = argument }
    }

    override fun hashCode(): Int {
        return message.hashCode()
    }

    override fun equals(other: Any?): Boolean {
        if (other === this) {
            return true
        }
        if (other !is TextComponent) {
            return false
        }
        return message == other.message && color == other.color && formatting == other.formatting && sameCleared(other) && font == other.font && clickEvent == other.clickEvent && hoverEvent == other.hoverEvent && shadowColor == other.shadowColor && insertion == other.insertion
    }

    /** Whether both components render with the same style, ignoring their message. */
    fun sameStyle(other: TextComponent?): Boolean {
        if (other == null) return false
        if (this is ObjectComponent || other is ObjectComponent) return false // each occurrence is a glyph of its own, also of one instance
        if (this === other) return true
        return color == other.color && formatting == other.formatting && sameCleared(other) && font == other.font && clickEvent == other.clickEvent && hoverEvent == other.hoverEvent && shadowColor == other.shadowColor && insertion == other.insertion
    }

    private fun sameCleared(other: TextComponent): Boolean {
        val different = cleared xor other.cleared
        return different == 0 || FLAGS.none { different and it.flag != 0 && it !in formatting }
    }

    override fun trim(): ChatComponent? {
        if (message.isEmpty() && raw.isNullOrEmpty()) return null
        return this
    }

    /** This style as the parent of a translatable argument: the argument inherits it, but only click events set inside the argument become its own. */
    fun asArgumentParent(): TextComponent = (copy() as TextComponent).also { it.argument = TranslationArgument(argument?.clickEvent) }

    companion object {
        private val FLAGS = FormattingCodes.VALUES.filter { it != FormattingCodes.RESET }
        val FormattingCodes.flag get() = 1 shl ordinal

        /** Every flag, as a legacy color code clears them */
        val ALL_CLEARED = FLAGS.sumOf { it.flag }
    }
}

/** Where a piece inside a translatable argument came from: [clickEvent] is the one set inside the argument, not one inherited from the text around it. */
class TranslationArgument(val clickEvent: ClickEvent?)

/** Explicit empty primitive argument piece: emits one empty piece and consumes visit budget. */
class EmptyPiece(color: RGBAColor? = null, formatting: BitEnumSet<FormattingCodes> = FormattingCodes.set(), font: ResourceLocation? = null, clickEvent: ClickEvent? = null, hoverEvent: HoverEvent? = null, shadowColor: Int? = null, insertion: String? = null) : TextComponent("", color, formatting, font, clickEvent, hoverEvent, shadowColor, insertion) {
    override fun copy(): ChatComponent = EmptyPiece(color, formatting.copy(), font, clickEvent, hoverEvent, shadowColor, insertion).also { it.argument = argument; it.cleared = cleared }
    override fun trim(): ChatComponent? = this
    companion object { fun of(parent: TextComponent?): EmptyPiece = EmptyPiece(parent?.color, parent?.formatting?.copy() ?: FormattingCodes.set(), parent?.font, parent?.clickEvent, parent?.hoverEvent, parent?.shadowColor, parent?.insertion).also { it.argument = parent?.argument; it.cleared = parent?.cleared ?: 0 } }
}
