/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.language.translate

import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.LanguageUtil.rawKey
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import java.util.IllegalFormatException
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

interface Translator {
    val rightToLeft: Boolean get() = false

    /** True for the built-in language that is active before the first language load */
    val preReload: Boolean get() = false

    /** Plain-string formatting: looks up [key], defaulting to the key itself, and formats it with the root locale */
    fun formatPlain(key: ResourceLocation?, vararg data: Any?): String {
        val value = template(key) ?: key?.rawKey() ?: ""
        return try {
            String.format(Locale.ROOT, value, *data)
        } catch (_: IllegalFormatException) {
            "Format error: $value"
        }
    }

    /** Whether the active language instance can change behind this translator. */
    val dynamic: Boolean get() = false

    /** Identity of the active language for a lookup; changes when the language instance changes. */
    fun identity(key: ResourceLocation?): Any? = this

    fun forceTranslate(key: ResourceLocation?, vararg data: Any?): ChatComponent {
        return forceTranslate(key, null, false, null, *data)
    }

    fun forceTranslate(key: ResourceLocation?, parent: TextComponent? = null, restricted: Boolean = false, fallback: String? = null, vararg data: Any?): ChatComponent {
        if (!dynamic) {
            translate(key, parent, restricted, *data)?.let { return it }
            if (fallback != null) return PlaceholderUtil.format(fallback, parent, restricted, *data)
            return LanguageUtil.getFallbackTranslation(key, parent, restricted, *data)
        }
        return BaseComponent.dynamic({ identity(key) }) {
            translate(key, parent, restricted, *data) ?: (if (fallback != null) PlaceholderUtil.format(fallback, parent, restricted, *data) else LanguageUtil.getFallbackTranslation(key, parent, restricted, *data))
        }
    }

    /** The raw translation template of [key], or null when this translator does not know it. */
    fun template(key: ResourceLocation?): String? = null

    fun translate(key: ResourceLocation?, parent: TextComponent? = null, vararg data: Any?): ChatComponent? = translate(key, parent, false, *data)
    fun translate(key: ResourceLocation?, parent: TextComponent? = null, restricted: Boolean = false, vararg data: Any?): ChatComponent?


    fun translate(translatable: Any?): ChatComponent {
        return when (translatable) {
            is ChatComponent -> translatable
            is Translatable -> forceTranslate(translatable.translationKey)
            else -> ChatComponent.of(translatable)
        }
    }
}

/** A translator view that always delegates to the current active language instance. */
class DynamicTranslator(private val current: () -> Translator) : Translator {
    override val rightToLeft get() = current().rightToLeft
    override val preReload get() = current().preReload
    override val dynamic get() = true
    override fun identity(key: ResourceLocation?): Any? = current().identity(key)
    override fun template(key: ResourceLocation?): String? = current().template(key)
    override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = current().translate(key, parent, restricted, *data)
}

/** The translator view of a session. Texts that outlive the session keep this view, so it must not refer to the session. */
class LanguageView private constructor(private val active: AtomicReference<Translator>) : Translator by DynamicTranslator(active::get) {
    var language: Translator
        get() = active.get()
        set(value) = active.set(value)

    constructor(language: Translator) : this(AtomicReference(language))
}
