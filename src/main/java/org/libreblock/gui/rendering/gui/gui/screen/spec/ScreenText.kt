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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.assets.AssetsManager
import org.libreblock.client.Client
import org.libreblock.data.language.ClientLanguage
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.protocol.network.session.play.PlaySession

/** Looks up a game translation key: the session's language, else the client's game language (no world loaded), else the client's own copy of the English string. */
object ScreenText {
    private class Loaded(val assets: AssetsManager?, val code: String, val language: Translator?)

    @Volatile
    private var loaded: Loaded? = null
        set(value) {
            field = value
            ClientLanguage.current = value?.language
        }

    /** The load [attach] replaced, for the menus after the session */
    @Volatile
    private var menus: Loaded? = null

    /** Counts the resource reloads, for screens that keep translated labels */
    @Volatile
    var revision = 0
        private set

    /** [key] translated; the text follows the active language of the menu or session that made it. */
    fun tr(context: RenderContext?, key: String, vararg data: Any?, parent: TextComponent? = null): ChatComponent {
        return translate(context, key, data, parent, true)!!
    }

    /** A copy of [text] styled by [style], keeping a dynamic translation following its language. */
    fun styled(text: ChatComponent, style: (ChatComponent) -> ChatComponent): ChatComponent {
        val copy = if (text is BaseComponent) text.duplicateForSnapshot() else text.copy()
        return style(copy)
    }

    /** [key] translated like [tr], or null when no language knows it */
    fun trOrNull(context: RenderContext?, key: String, vararg data: Any?, parent: TextComponent? = null): ChatComponent? {
        return translate(context, key, data, parent, false)
    }

    /** [key] translated for [tr] and [trOrNull]: null when no language knows it, unless [fallback] gives the integrated English text then */
    private fun translate(context: RenderContext?, key: String, data: Array<out Any?>, parent: TextComponent?, fallback: Boolean): ChatComponent? {
        val language: () -> Translator? = session(context)?.languageView?.let { view -> { view } } ?: { client(context) }
        val start = language()
        val initialIdentity = identity(start, key)
        // The first build reuses this translation while the language that produced it is still active.
        var first: ChatComponent? = lookup(start, key, data, parent) ?: if (fallback) integrated(key, data, parent) else return null
        return BaseComponent.dynamic({ identity(language(), key) }) {
            val current = language()
            val seed = first?.takeIf { identity(current, key) == initialIdentity }
            first = null
            seed ?: lookup(current, key, data, parent) ?: integrated(key, data, parent)
        }
    }

    /** The language [tr] reads for [context]: the session's language view, else the client language; null leaves the integrated language. */
    fun translator(context: RenderContext?): Translator? = session(context)?.languageView ?: client(context)

    private fun session(context: RenderContext?): PlaySession? = try {
        context?.session
    } catch (_: UninitializedPropertyAccessException) {
        null
    }

    private fun client(context: RenderContext?): Translator? = context?.environmentOrNull?.let { client(it.assets, it.profiles.eros.general.language) }

    private fun lookup(language: Translator?, key: String, data: Array<out Any?>, parent: TextComponent?): ChatComponent? {
        return language?.translate(minecraft(key), parent, false, *data) ?: IntegratedLanguage.LANGUAGE.translate(libreblock(key), parent, false, *data) ?: IntegratedLanguage.LANGUAGE.translate(minecraft(key), parent, false, *data)
    }

    private fun integrated(key: String, data: Array<out Any?>, parent: TextComponent?) = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(key), parent, false, key, *data)

    /** Changes whenever a language a lookup of [key] reads from is replaced */
    private fun identity(view: Translator?, key: String) = Triple(view?.identity(minecraft(key)), IntegratedLanguage.LANGUAGE.identity(libreblock(key)), IntegratedLanguage.LANGUAGE.identity(minecraft(key)))

    /** [key] in the client language of the last [client] load, for text made away from a screen (server list status, disconnect reasons). */
    fun current(key: String, vararg data: Any?, parent: TextComponent? = null): ChatComponent {
        return loaded?.language?.translate(minecraft(key), parent, false, *data) ?: IntegratedLanguage.LANGUAGE.translate(libreblock(key), parent, false, *data) ?: IntegratedLanguage.LANGUAGE.forceTranslate(minecraft(key), parent, false, key, *data)
    }

    class ClientLoad(val assets: AssetsManager, val code: String, val language: Translator?, val missing: String?)

    /** The language of the last client load, a snapshot that a reload preparation can carry off the render thread. */
    fun loadedLanguage(): Translator? = loaded?.language

    /** The game language [code] of the client's [assets], used while no world is loaded; loaded again when the assets or the code change, a failed load keeping the previous language (data/resource-packs rule 44). */
    fun client(assets: AssetsManager, code: String): Translator? {
        val loaded = loaded
        if (loaded != null && loaded.assets === assets && loaded.code == code) return loaded.language
        menus?.takeIf { it.assets === assets && it.code == code }?.let {
            this.loaded = it
            menus = null
            return it.language
        }
        val load = prepareClient(assets, code, loaded?.language)
        applyClient(load)
        return load.language
    }

    /** The menus read the assets of [session] from now on, and it already loaded their language [code]: loading it again would stop the frame */
    fun attach(session: PlaySession, code: String) {
        val profiles = session.profiles
        if ((profiles.session.language ?: profiles.eros.general.language) != code) return
        val language = session.languageOrNull?.takeUnless { it.preReload } ?: return // the builtin one stands for a failed load, which keeps the previous
        menus = menus ?: loaded
        loaded = Loaded(session.assets, code, language)
    }

    /** Loads the language [code] of the menus' [assets] before a world is left, unless it is kept; the frame that shows the menus would wait for it otherwise */
    internal fun prepareMenus(assets: AssetsManager, code: String) {
        if (listOf(menus, loaded).any { it != null && it.assets === assets && it.code == code }) return
        val load = prepareClient(assets, code)
        if (load.missing == null) menus = Loaded(assets, code, load.language)
    }

    fun prepareClient(assets: AssetsManager, code: String, previous: Translator? = loaded?.language): ClientLoad {
        var missing: String? = null
        val language = LanguageUtil.reload(code, assets) { missing = it } ?: previous
        return ClientLoad(assets, code, language, missing)
    }

    fun applyClient(load: ClientLoad) {
        loaded = Loaded(load.assets, load.code, load.language)
        menus = null
        load.missing?.let { missing ->
            Client.active?.openScreen { LanguageErrorMenu.open(it, load.language ?: LanguageUtil.loadBuiltin(load.assets), missing) }
        }
    }

    /** A resource reload finished: the next lookup loads the language again. */
    fun invalidate() {
        loaded = loaded?.let { Loaded(null, it.code, it.language) }
        menus = null
        revision++
    }
}
