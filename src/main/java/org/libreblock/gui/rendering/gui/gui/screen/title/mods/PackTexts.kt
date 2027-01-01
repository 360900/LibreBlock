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

package org.libreblock.gui.rendering.gui.gui.screen.title.mods

import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.pack.PackText
import org.libreblock.client.Client
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent

/** Game texts of the pack screens: the session's language, else our own English texts; keys of LibreBlock are its own texts */
object PackTexts {
    private const val OWN = "${Namespaces.LIBREBLOCK}:"
    private val defaults: Translator? by lazy { LanguageUtil.loadLanguage(LanguageUtil.FALLBACK_LANGUAGE, IntegratedAssets.DEFAULTS, true, ResourceLocation("minecraft", "lang/")) }

    /** A [PackText] or any text component source */
    fun of(value: Any): ChatComponent = if (value is PackText) text(value.key) else ChatComponent.of(value)

    /** The text of a `libreblock:` [key] from LibreBlock's own files alone, null for any other key. */
    fun own(key: String, vararg args: Any?, parent: TextComponent? = null): ChatComponent? {
        if (!key.startsWith(OWN)) return null
        return IntegratedLanguage.LANGUAGE.forceTranslate(ResourceLocation.of(key), parent, data = args)
    }

    fun text(key: String, vararg args: Any?): ChatComponent {
        own(key, *args)?.let { return it }
        val translator = Client.active?.session?.takeIf { runCatching { it.language }.isSuccess }?.languageView ?: defaults
        return translator?.forceTranslate(minecraft(key), *args) ?: ChatComponent.of(key)
    }
}
