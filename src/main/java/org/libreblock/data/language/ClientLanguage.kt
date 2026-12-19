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

package org.libreblock.data.language

import org.libreblock.data.language.translate.DynamicTranslator
import org.libreblock.data.language.translate.Translator

/** The client's game language, for components made away from a screen (server list status) */
object ClientLanguage {

    /** The last loaded client language, null before the first load */
    @Volatile
    var current: Translator? = null

    /** Follows [current] as it changes, falling back to the integrated language */
    val view: Translator = DynamicTranslator { current ?: IntegratedLanguage.LANGUAGE }
}
