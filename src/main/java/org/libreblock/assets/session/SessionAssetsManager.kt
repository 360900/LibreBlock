/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.assets.session

import org.libreblock.assets.AssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties

class SessionAssetsManager(
    override val properties: AssetsManagerProperties,
) : PriorityAssetsManager() {
    var packs: PackStackAssetsManager? = null

    /** True for the built-in fallback environment before the first resource reload. */
    var preReload: Boolean = false

    /** Whether these assets were made with the game's own sounds; the option may have changed since. */
    var vanillaSounds: Boolean = false

    /** Why assets of the game are missing (without a network at the first start, for example), null when they are here. */
    val missing: Exception? get() = (packs?.vanilla as? PriorityAssetsManager)?.failure
}

/** An identity that is replaced whenever these assets' packs are reloaded, so caches can tell they are stale */
val AssetsManager.packRevision: Any get() = (this as? SessionAssetsManager)?.packs?.revision ?: this
