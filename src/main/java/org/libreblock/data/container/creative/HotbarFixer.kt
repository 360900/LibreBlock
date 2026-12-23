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

package org.libreblock.data.container.creative

import org.libreblock.datafixer.stack.ItemStackFixer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Upgrades saved hotbars from data version 3818 on. */
object HotbarFixer {
    const val MINIMUM = 3818

    /** Upgrades one hotbar (a list of stacks); a file at a step's version skips it. A stack that fails is empty. */
    fun upgrade(hotbar: Any?, version: Int): Any? {
        if (version >= SavedHotbars.VERSION || hotbar !is List<*>) return hotbar
        val fixer = ItemStackFixer(version)
        return hotbar.map { if (it is Map<*, *> && it.isNotEmpty()) fix(fixer, it) else it }
    }

    private fun fix(fixer: ItemStackFixer, stack: Map<*, *>): Any = try {
        fixer.fix(stack)
    } catch (error: Throwable) {
        Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not upgrade a saved hotbar stack: $error" }
        emptyMap<String, Any>()
    }
}
