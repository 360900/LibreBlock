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

package org.libreblock.gui.rendering.gui.gui.screen.title

import org.libreblock.assets.AssetsManager

/** The splash lines of the current resource reload. */
object SplashTexts {
    private data class Cached(val assets: AssetsManager, val locale: String, val lines: List<String>)

    @Volatile
    private var cached: Cached? = null

    @Volatile
    var revision = 0
        private set

    fun prepare(assets: AssetsManager, locale: String): List<String> = TitleScreen.loadSplashes(assets, locale)

    fun apply(assets: AssetsManager, locale: String, lines: List<String>) {
        cached = Cached(assets, locale, lines)
        revision++
    }

    fun lines(assets: AssetsManager, locale: String): List<String> {
        val current = cached
        if (current != null && current.assets === assets && current.locale == locale) return current.lines
        return prepare(assets, locale).also { cached = Cached(assets, locale, it) }
    }
}
