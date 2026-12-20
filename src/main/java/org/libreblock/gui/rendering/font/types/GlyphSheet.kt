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

package org.libreblock.gui.rendering.font.types

import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.concurrent.atomic.AtomicLong

/** A glyph page: its layer [texture] and whether it holds colour pixels; no pixels are kept, they are read back from the font texture array when needed. [order] grows with every page created. */
class GlyphSheet(val texture: Texture, val colored: Boolean) {
    val order = COUNTER.getAndIncrement()

    private companion object {
        val COUNTER = AtomicLong()
    }
}
