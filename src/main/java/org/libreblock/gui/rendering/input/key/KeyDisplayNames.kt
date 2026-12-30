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

package org.libreblock.gui.rendering.input.key

import org.libreblock.config.key.InputKey
import org.libreblock.config.key.InputKey.Companion.displayName
import org.libreblock.config.key.InputKey.Companion.toCode
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.protocol.network.session.play.PlaySession

/** The names keys are shown by (ui/controls 11). */
object KeyDisplayNames {

    fun of(code: KeyCodes, window: Window?, language: Translator?): String = of(InputKey.of(code), window?.keyName(code), language)

    /** The first key of [binding] outside its modifiers, the unbound key when it has none. */
    fun of(binding: KeyBinding?, window: Window?, language: Translator?): String {
        val code = binding?.action?.entries?.firstOrNull { it.key != KeyActions.MODIFIER }?.value?.firstOrNull() ?: return of(InputKey.UNKNOWN, null, language)
        return of(code, window, language)
    }

    fun of(session: PlaySession, binding: ResourceLocation): String = of(session.profiles.controls.bindings[binding], Rendering.current?.window, session.languageOrNull)

    fun of(context: RenderContext, code: KeyCodes): String = of(code, context.window, context.session?.languageOrNull)

    /** The name of a saved key, also for keys that have no key code. */
    fun of(context: RenderContext, key: InputKey): String = of(key, key.toCode()?.let { context.window.keyName(it) }, context.session?.languageOrNull)

    /** The name of the key of the key mapping [id], null for unknown ones. */
    fun keybind(context: RenderContext, id: String): String? {
        val binding = OptionKeys.BINDINGS[id] ?: return null
        return of(context, InputKey.parse(GameOptionsManager.key(id, context.environment.profiles.controls, context.input.bindings.isRegistered(binding))))
    }

    fun of(context: RenderContext, binding: ResourceLocation): String = of(context.environment.profiles.controls.bindings[binding], context.window, context.session?.languageOrNull)

    private fun of(key: InputKey, layoutName: String?, language: Translator?): String {
        val translator = language ?: IntegratedLanguage.LANGUAGE
        return key.displayName(layoutName) { translator.translate(minecraft(it))?.message }
    }
}
