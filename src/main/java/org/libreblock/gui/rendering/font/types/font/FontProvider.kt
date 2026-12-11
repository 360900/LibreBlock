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


package org.libreblock.gui.rendering.font.types.font

import org.libreblock.gui.rendering.font.types.FontType

/**
 * A provider of a font that is only active if every option of its [filter] has the given state
 */
class FontProvider(
    val type: FontType,
    val filter: Map<FontOptions, Boolean> = emptyMap(),
) {

    fun isActive(options: Set<FontOptions>) = filter.all { (option, state) -> (option in options) == state }

    /** This provider imported by a reference with [filter], which overrides options of both */
    fun reference(filter: Map<FontOptions, Boolean>) = if (filter.isEmpty()) this else FontProvider(type, this.filter + filter)
}
