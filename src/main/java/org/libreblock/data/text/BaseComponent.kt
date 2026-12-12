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

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.json.JsonUtil.toJsonList
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.events.click.ClickEvents
import org.libreblock.data.text.events.hover.HoverEvents
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors.toColor
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.util.KUtil.format
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.nbt.tag.NBTUtil.get
import java.util.*

// TODO: make this one immutable
class BaseComponent : ChatComponent, Iterable<ChatComponent> {
    val parts: MutableList<ChatComponent> = mutableListOf()

    constructor(parts: MutableList<ChatComponent>) {
        this.parts += parts
    }

    constructor(vararg parts: Any?) {
        for (part in parts) {
            this.parts += part.format()
        }
    }

    constructor(translator: Translator? = null, parent: TextComponent? = null, json: Map<String, Any>, restricted: Boolean = false, budget: VisitBudget = VisitBudget()) {
        val style = style(json, parent, restricted)

        when (contentType(json)) {
            "text" -> this += ChatComponent.plain(json["text", ""]?.nullCast<String>() ?: "", style, restricted, budget)
            "translatable" -> {
                val key = json["translate"].toString()
                val template = translator?.template(ResourceLocation(Namespaces.MINECRAFT, key)) ?: json["fallback"]?.nullCast<String>() ?: key
                this += PlaceholderUtil.format(template, style, restricted, budget, *json["with"]?.let { arguments(it, translator, restricted) } ?: emptyArray())
            }

            "keybind" -> this += PlaceholderUtil.format(json["keybind"].toString().let { translator?.template(it.toResourceLocation()) ?: it }, style, restricted, budget)
            "selector" -> this += ChatComponent.plain(json["selector"].toString(), style, restricted, budget)
            "object" -> objectSprite(json)?.let { sprite ->
                if (!budget.take()) return@let
                val fallback = json["fallback"]?.let { ChatComponent.ofTree(it, translator, null, restricted).message } ?: sprite.fallback
                this += ObjectComponent(sprite, fallback, style.color, style.formatting, style.font, style.clickEvent, style.hoverEvent, style.shadowColor, style.insertion)
            }
        }

        json["extra"].toJsonList()?.let {
            for (data in it) {
                this += ChatComponent.ofTree(data, translator, style, restricted, budget)
            }
        }
    }

    override fun toJson(): Any {
        if (parts.isEmpty()) return emptyList<Any>()
        if (parts.size == 1) return parts.first().toJson()

        val list = mutableListOf<Any>()
        for (part in parts) {
            list += part.toJson()
        }
        return list
    }

    override fun toNbt(): Any {
        if (parts.isEmpty()) return emptyList<Any>()
        if (parts.size == 1) return parts.first().toNbt()

        val list = mutableListOf<Any>()
        for (part in parts) {
            list += part.toNbt()
        }
        return list
    }

    override fun cut(length: Int) {
        if (length <= 0) {
            throw IllegalArgumentException("Can not cut <= 0: $length")
        }
        var remaining = length
        for (part in parts) {
            val partLength = part.length
            if (remaining - partLength < 0) {
                part.cut(remaining)
                break
            }
            remaining -= partLength
        }
    }

    override fun copy(): ChatComponent {
        val parts: MutableList<ChatComponent> = mutableListOf()
        for (part in this.parts) {
            parts += part.copy()
        }

        return BaseComponent(parts)
    }

    override val ansi: String
        get() {
            val builder = StringBuilder()
            for (part in parts) {
                builder.append(part.ansi)
            }
            return builder.toString()
        }

    override val legacy: String
        get() {
            val stringBuilder = StringBuilder()
            for (part in parts) {
                stringBuilder.append(part.legacy)
            }
            // ToDo: Remove §r suffix
            return stringBuilder.toString()
        }

    override val message: String
        get() {
            val stringBuilder = StringBuilder()
            for (part in parts) {
                val message = part.message
                if (stringBuilder.length + message.length >= VisitBudget.MAX_PLAIN_LENGTH) {
                    stringBuilder.append(message, 0, VisitBudget.MAX_PLAIN_LENGTH - stringBuilder.length)
                    break
                }
                stringBuilder.append(message)
            }
            return stringBuilder.toString()
        }

    override val plain: String
        get() {
            val builder = StringBuilder()
            for (part in parts) {
                val plain = part.plain
                if (builder.length + plain.length >= VisitBudget.MAX_PLAIN_LENGTH) {
                    builder.append(plain, 0, VisitBudget.MAX_PLAIN_LENGTH - builder.length)
                    break
                }
                builder.append(plain)
            }
            return builder.toString()
        }

    override fun obfuscate(): BaseComponent {
        for (part in parts) part.obfuscate(); return this
    }

    override fun bold(): BaseComponent {
        for (part in parts) part.bold(); return this
    }

    override fun strikethrough(): BaseComponent {
        for (part in parts) part.strikethrough(); return this
    }

    override fun underline(): BaseComponent {
        for (part in parts) part.underline(); return this
    }

    override fun italic(): BaseComponent {
        for (part in parts) part.italic(); return this
    }

    override fun setFallbackColor(color: RGBAColor): BaseComponent {
        for (part in parts) part.setFallbackColor(color); return this
    }

    override fun toString(): String {
        return legacy
    }

    operator fun plusAssign(component: ChatComponent) {
        if (component.length == 0 && component.plain.isEmpty()) {
            return
        }
        parts += component
    }

    operator fun plusAssign(text: Any?) {
        this += text.format()
    }

    private fun <T> MutableSet<T>.addOrRemove(value: T, addOrRemove: Boolean?) {
        if (addOrRemove == null) {
            return
        }
        if (addOrRemove) {
            this.add(value)
        } else {
            this.remove(value)
        }
    }

    override fun hashCode(): Int {
        return parts.hashCode()
    }

    override fun equals(other: Any?): Boolean {
        if (other === this) {
            return true
        }
        if (other !is BaseComponent) {
            return false
        }
        return parts == other.parts
    }

    override val length: Int
        get() {
            var length = 0
            for (part in parts) {
                length += part.length
            }
            return length
        }

    override fun getTextAt(pointer: Int): TextComponent {
        var pointer = pointer
        for (part in parts) {
            val length = part.length
            if (pointer <= length) {
                return part.getTextAt(pointer)
            }
            pointer -= length
        }
        throw IllegalArgumentException("Pointer out of bounds!")
    }

    override fun trim(): ChatComponent? {
        return when {
            parts.isEmpty() -> null
            parts.size == 1 -> parts.first().trim()
            else -> {
                val parts: MutableList<ChatComponent> = mutableListOf()
                for (part in this.parts) {
                    parts += part.trim() ?: continue
                }
                if (parts.isEmpty()) return null
                if (parts.size == 1) parts.first()
                if (this.parts.size == parts.size) return this
                return BaseComponent(parts)
            }
        }
    }

    override fun iterator(): Iterator<ChatComponent> {
        return parts.iterator()
    }

    companion object {
        private val CONTENTS = TextComponentDecoder.CONTENTS.toSet()

        private fun contentType(json: Map<String, Any>): String? = json["type"]?.nullCast<String>()?.takeIf { it in CONTENTS } ?: when {
            "text" in json || "" in json -> "text"
            "translate" in json -> "translatable"
            "keybind" in json -> "keybind"
            "score" in json -> "score"
            "selector" in json -> "selector"
            "nbt" in json -> "nbt"
            "object" in json || "sprite" in json || "player" in json -> "object"
            else -> null
        }

        private fun style(json: Map<String, Any>, parent: TextComponent?, restricted: Boolean): TextComponent {
            val formatting = parent?.formatting?.copy() ?: FormattingCodes.set()
            for (code in FormattingCodes.VALUES) {
                if (code == FormattingCodes.RESET) continue
                json[code.json]?.toBoolean()?.let { formatting[code] = it }
            }
            return TextComponent(
                color = json["color"]?.nullCast<String>()?.toColor() ?: parent?.color,
                formatting = formatting,
                font = json["font"]?.toResourceLocation() ?: parent?.font,
                clickEvent = json["click_event", "clickEvent"]?.toJsonObject()?.let { ClickEvents.build(it, restricted) } ?: parent?.clickEvent,
                hoverEvent = json["hover_event", "hoverEvent"]?.toJsonObject()?.let { HoverEvents.build(it, restricted) } ?: parent?.hoverEvent,
                shadowColor = json["shadow_color"]?.let { runCatching { TextComponentDecoder.shadowColor(it) }.getOrNull() } ?: parent?.shadowColor,
                insertion = json["insertion"]?.nullCast<String>() ?: parent?.insertion,
            )
        }

        private fun arguments(raw: Any, translator: Translator?, restricted: Boolean): Array<Any?> {
            val list = raw.toJsonList() ?: raw.nullCast<IntArray>()?.toList() ?: return emptyArray()
            return Array(list.size) {
                when (val argument = list[it].let { node -> if (node is Map<*, *> && node.size == 1 && "" in node) node[""] else node }) {
                    is String, is Number, is Boolean -> argument
                    is Map<*, *> -> argument.plainText() ?: PlaceholderUtil.Argument { parent, budget -> ChatComponent.ofTree(argument, translator, parent, restricted, budget) }
                    else -> PlaceholderUtil.Argument { parent, budget -> ChatComponent.ofTree(argument, translator, parent, restricted, budget) }
                }
            }
        }

        private fun Map<*, *>.plainText(): String? {
            val text = this["text"] as? String ?: return null
            return if (keys.all { it == "text" || (it == "type" && this["type"] == "text") }) text else null
        }

        private fun objectSprite(json: Map<String, Any>): ObjectComponent.ObjectSprite? {
            val kind = json["object"]?.toString() ?: if ("sprite" in json) "atlas" else "player"
            if (kind == "atlas") {
                val sprite = json["sprite"]?.toResourceLocation() ?: return null
                return ObjectComponent.AtlasSprite(json["atlas"]?.toResourceLocation() ?: ObjectComponent.BLOCKS, sprite)
            }
            val profile = json["player"] ?: return null
            val map = profile as? Map<*, *> ?: mapOf("name" to profile.toString())
            val id = when (val raw = map["id"]) {
                is UUID -> raw
                is IntArray -> UUID((raw[0].toLong() shl 32) or (raw[1].toLong() and 0xFFFFFFFFL), (raw[2].toLong() shl 32) or (raw[3].toLong() and 0xFFFFFFFFL))
                else -> null
            }
            return ObjectComponent.PlayerSprite(map["name"]?.toString(), id, map["texture"]?.toResourceLocation(), map["model"]?.let { it == "slim" }, json["hat"]?.toBoolean() ?: true)
        }
    }
}
