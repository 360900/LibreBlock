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

package org.libreblock.assets.pack

/** The selected packs need more memory than the client may use; noticed while the rest of it still has some, so dropping them recovers from it. */
open class PackMemoryError(message: String) : OutOfMemoryError(message)

/** The terrain of [packs] does not fit, which shows once they are loaded; [revision] is the state of them that failed. */
class TerrainPackError(private val packs: PackStackAssetsManager?, private val revision: Any?) : PackMemoryError("The terrain of the selected packs does not fit into the memory") {
    val ids = packs?.packs?.map { it.id }

    /** Whether these packs are still the loaded ones. */
    val current get() = packs == null || packs.revision === revision
}
