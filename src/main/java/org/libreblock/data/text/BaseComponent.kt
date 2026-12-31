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
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent.Companion.flag
import org.libreblock.data.text.events.click.ClickEvents
import org.libreblock.data.text.events.hover.HoverEvents
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors.toColor
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.util.KUtil.format
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.nbt.tag.NBTUtil.get
import java.util.*

class BaseComponent : ChatComponent, Iterable<ChatComponent> {
    private val _parts: MutableList<ChatComponent> = mutableListOf()
    private var dynamic: Dynamic<*>? = null
    @Volatile private var frozenParts: List<ChatComponent>? = null
    val parts: List<ChatComponent> get() = dynamic?.parts() ?: frozenParts ?: java.util.List.copyOf(_parts).also { frozenParts = it }

    /** The style of a decoded root without text of its own, with an empty message; its children may override it. Null otherwise. */
    var rootStyle: TextComponent? = null
        private set

    /** The key of a decoded translatable root. */
    var translationKey: String? = null
        private set

    constructor(parts: List<ChatComponent>) {
        _parts += parts
    }

    constructor(vararg parts: Any?) {
        for (part in parts) {
            this += part.format()
        }
    }

    constructor(translator: Translator? = null, parent: TextComponent? = null, json: Map<String, Any>, restricted: Boolean = false) {
        val style = style(json, parent, translator, restricted)
        // a root without text of its own shows only through its children, so its style is kept apart
        if (TextComponentDecoder.contentType(json) == "text" && (json["text", ""]?.nullCast<String>() ?: "").isEmpty()) rootStyle = style
        if (TextComponentDecoder.contentType(json) == "translatable") translationKey = json["translate"].toString()
        val extraData = json["extra"].toJsonList() ?: emptyList()
        fun extras(): List<ChatComponent> = extraData.map { ChatComponent.ofTree(it, translator, style, restricted) }

        when (TextComponentDecoder.contentType(json)) {
            "text" -> this += ChatComponent.plain(json["text", ""]?.nullCast<String>() ?: "", style, restricted)
            "translatable" -> if (translator?.dynamic == true) {
                val key = ResourceLocation(Namespaces.MINECRAFT, json["translate"].toString()); val fallback = json["fallback"]?.nullCast<String>(); val with = json["with"]
                dynamic = Dynamic({ translator.identity(key) }) { _ -> flatten(PlaceholderUtil.format(translator.template(key) ?: fallback ?: json["translate"].toString(), style, restricted, *(with?.let { arguments(it, translator, restricted) } ?: emptyArray()))) + extras() }
            } else {
                val key = json["translate"].toString(); val template = translator?.template(ResourceLocation(Namespaces.MINECRAFT, key)) ?: json["fallback"]?.nullCast<String>() ?: key
                this += PlaceholderUtil.format(template, style, restricted, *json["with"]?.let { arguments(it, translator, restricted) } ?: emptyArray())
            }
            "keybind" -> { val name = json["keybind"].toString(); val key = ResourceLocation(Namespaces.MINECRAFT, name); val lookup = KeybindContents.lookup(name); dynamic = Dynamic({ lookup() to translator?.identity(key) }) { (binding, _) -> flatten(PlaceholderUtil.format(binding ?: translator?.template(key) ?: name, style, restricted)) + extras() } }
            "selector" -> this += ChatComponent.plain(json["selector"].toString(), style, restricted)
            "object" -> objectSprite(json)?.let { sprite ->
                val fallback = json["fallback"]?.let { ChatComponent.ofTree(it, translator, null, restricted) }
                this += ObjectComponent(sprite, fallback?.message ?: sprite.fallback, style.color, style.formatting, null, style.clickEvent, style.hoverEvent, style.shadowColor, style.insertion, fallback).also { it.argument = style.argument }
            }
        }
        if (dynamic == null) extras().forEach { this += it }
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

        return BaseComponent(parts).also { it.rootStyle = rootStyle?.copy() as TextComponent? }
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

    override val message: String get() = TextVisit.styledText(this)
    override val plain: String get() = TextVisit.plainText(this)

    private fun format(code: FormattingCodes): BaseComponent {
        val dynamic = dynamic
        if (dynamic != null) {
            dynamic.format(code)
        } else {
            for (part in parts) part.applyFormatting(code)
        }
        return this
    }

    override fun obfuscate(): BaseComponent = format(FormattingCodes.OBFUSCATED)

    override fun bold(): BaseComponent = format(FormattingCodes.BOLD)

    override fun strikethrough(): BaseComponent = format(FormattingCodes.STRIKETHROUGH)

    override fun underline(): BaseComponent = format(FormattingCodes.UNDERLINED)

    override fun italic(): BaseComponent = format(FormattingCodes.ITALIC)

    override fun setFallbackColor(color: RGBAColor): BaseComponent {
        val dynamic = dynamic
        if (dynamic != null) {
            dynamic.setFallbackColor(color)
        } else {
            for (part in _parts) part.setFallbackColor(color)
        }
        rootStyle?.setFallbackColor(color)
        return this
    }

    override fun toString(): String {
        return legacy
    }

    operator fun plusAssign(component: ChatComponent) {
        check(dynamic == null) { "Cannot add parts to a dynamic component" }
        if (component === EmptyComponent) {
            return
        }
        _parts += component
        frozenParts = null
    }

    operator fun plusAssign(text: Any?) {
        this += text.format()
    }

    internal fun duplicateForSnapshot(): BaseComponent {
        val source = dynamic
        return if (source == null) copy() as BaseComponent else BaseComponent().also { it.dynamic = source.duplicate() }
    }

    internal fun trimTrailingNewlines() {
        check(dynamic == null) { "Cannot mutate a dynamic component" }
        val iterator = _parts.iterator()
        while (iterator.hasNext()) {
            val message = iterator.next().message
            if (message.isEmptyOrNewline()) {
                iterator.remove()
            } else {
                break
            }
        }
        for (index in _parts.size - 1 downTo 0) {
            val message = _parts[index].message
            if (message.isEmptyOrNewline()) {
                _parts.removeAt(index)
            } else {
                break
            }
        }
        frozenParts = null
    }

    private fun String.isEmptyOrNewline(): Boolean = isEmpty() || this == "\n" || this == "\r" || this == "\n\r" || this == "\r\n"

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
        val dynamic = dynamic
        if (dynamic != null) return if (dynamic.initialized && parts.isEmpty()) null else this
        return when {
            parts.isEmpty() -> null
            parts.size == 1 -> parts.first().trim()?.let { if (overridesRoot(it)) (it as TextComponent).also { piece -> piece.root = rootStyle } else it }
            else -> {
                val parts: MutableList<ChatComponent> = mutableListOf()
                for (part in this.parts) {
                    parts += part.trim() ?: continue
                }
                if (parts.isEmpty()) return null
                if (parts.size == 1) parts.first()
                if (this.parts.size == parts.size) return this
                return BaseComponent(parts).also { it.rootStyle = rootStyle }
            }
        }
    }

    /** Whether [part], the only one left, is styled apart from the root, so unwrapping it must keep the root style on it. */
    private fun overridesRoot(part: ChatComponent): Boolean {
        val root = rootStyle ?: return false
        return part is TextComponent && !part.sameStyle(root)
    }

    override fun iterator(): Iterator<ChatComponent> {
        return parts.iterator()
    }

    companion object {
        /** A component whose parts follow the active language or key binding without mutating shared old snapshots. */
        fun dynamic(token: () -> Any?, content: () -> ChatComponent): BaseComponent = BaseComponent().also { it.dynamic = Dynamic(token) { _ -> flatten(content()) } }

        private fun style(json: Map<String, Any>, parent: TextComponent?, translator: Translator?, restricted: Boolean): TextComponent {
            val formatting = parent?.formatting?.copy() ?: FormattingCodes.set()
            var cleared = parent?.cleared ?: 0
            for (code in FormattingCodes.VALUES) {
                if (code == FormattingCodes.RESET) continue
                val value = json[code.json]?.toBoolean() ?: continue
                formatting[code] = value
                if (!value) cleared = cleared or code.flag
            }
            val click = json["click_event", "clickEvent"]?.toJsonObject()?.let { ClickEvents.build(it, restricted) }
            return TextComponent(
                color = json["color"]?.nullCast<String>()?.toColor() ?: parent?.color,
                formatting = formatting,
                font = json["font"]?.toResourceLocation() ?: parent?.font,
                clickEvent = click ?: parent?.clickEvent,
                hoverEvent = json["hover_event", "hoverEvent"]?.toJsonObject()?.let { HoverEvents.build(it, restricted, translator) } ?: parent?.hoverEvent,
                shadowColor = json["shadow_color"]?.let { runCatching { TextComponentDecoder.shadowColor(it) }.getOrNull() } ?: parent?.shadowColor,
                insertion = json["insertion"]?.nullCast<String>() ?: parent?.insertion,
            ).also { style -> style.cleared = cleared; style.argument = parent?.argument?.let { TranslationArgument(click ?: it.clickEvent) } }
        }

        private fun arguments(raw: Any, translator: Translator?, restricted: Boolean): Array<Any?> {
            val list = raw.toJsonList() ?: raw.nullCast<IntArray>()?.toList() ?: return emptyArray()
            return Array(list.size) {
                when (val argument = list[it].let { node -> if (node is Map<*, *> && node.size == 1 && "" in node) node[""] else node }) {
                    is String, is Number, is Boolean -> argument
                    is Map<*, *> -> argument.plainText() ?: PlaceholderUtil.Argument { parent -> ChatComponent.ofTree(argument, translator, parent?.asArgumentParent(), restricted) }
                    else -> PlaceholderUtil.Argument { parent -> ChatComponent.ofTree(argument, translator, parent?.asArgumentParent(), restricted) }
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
            val properties = ResolvableProfile.properties(map["properties"])
            return ObjectComponent.PlayerSprite(map["name"]?.toString(), id, map["texture"]?.toResourceLocation(), when (val model = map["model"]) { is Boolean -> model; "slim" -> true; "wide" -> false; else -> null }, json["hat"]?.toBoolean() ?: true, map["cape"]?.toResourceLocation(), map["elytra"]?.toResourceLocation(), properties)
        }

        private fun flatten(component: ChatComponent): List<ChatComponent> = when (component) { is EmptyComponent -> emptyList(); is BaseComponent -> component.parts.toList(); else -> listOf(component) }
    }
}

private fun ChatComponent.applyFormatting(code: FormattingCodes) {
    when (code) {
        FormattingCodes.OBFUSCATED -> obfuscate()
        FormattingCodes.BOLD -> bold()
        FormattingCodes.STRIKETHROUGH -> strikethrough()
        FormattingCodes.UNDERLINED -> underline()
        FormattingCodes.ITALIC -> italic()
        FormattingCodes.RESET -> Unit
    }
}

private class Dynamic<T>(private val token: () -> T, private val build: (T) -> List<ChatComponent>) {
    private class Snapshot<T>(val token: T, val parts: List<ChatComponent>)
    @Volatile private var snapshot: Snapshot<T>? = null
    @Volatile private var fallbackColor: RGBAColor? = null
    private val formatting: MutableSet<FormattingCodes> = mutableSetOf()
    val initialized get() = snapshot != null

    @Synchronized
    fun duplicate(): Dynamic<T> = Dynamic(token, build).also {
        it.fallbackColor = fallbackColor
        it.formatting += formatting
    }

    @Synchronized
    fun setFallbackColor(color: RGBAColor) {
        fallbackColor = color
        snapshot = null
    }

    @Synchronized
    fun format(code: FormattingCodes) {
        if (formatting.add(code)) snapshot = null
    }

    fun parts(): List<ChatComponent> {
        val current = token(); snapshot?.let { if (it.token == current) return it.parts }
        synchronized(this) {
            snapshot?.let { if (it.token == current) return it.parts }
            val built = build(current)
            val color = fallbackColor
            val parts = built.map { part ->
                val fresh = when (part) {
                    is BaseComponent -> part.duplicateForSnapshot()
                    else -> part.copy()
                }
                if (color != null) fresh.setFallbackColor(color)
                for (code in formatting) fresh.applyFormatting(code)
                fresh
            }
            return Snapshot(current, java.util.List.copyOf(parts)).also { snapshot = it }.parts
        }
    }
}
