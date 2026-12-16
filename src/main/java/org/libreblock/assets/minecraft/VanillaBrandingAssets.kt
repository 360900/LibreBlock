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

package org.libreblock.assets.minecraft

import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation

/** Vanilla branding assets that the client.jar and asset-index fallbacks must refuse to serve. */
object VanillaBrandingAssets {
    private val EXACT = setOf(
        "textures/gui/title/minecraft.png",
        "textures/gui/title/minecraft.png.mcmeta",
        "textures/gui/title/minceraft.png",
        "textures/gui/title/minceraft.png.mcmeta",
        "textures/gui/title/edition.png",
        "textures/gui/title/edition.png.mcmeta",
        "textures/gui/title/mojangstudios.png",
        "textures/gui/title/mojangstudios.png.mcmeta",
        "textures/gui/title/mojang.png",
        "textures/gui/title/mojang.png.mcmeta",
        "textures/gui/title/realms.png",
        "textures/gui/title/realms.png.mcmeta",
        "texts/splashes.txt",
        "texts/credits.json",
        "texts/end.txt",
        "texts/postcredits.txt",
    )
    private const val PANORAMA_PREFIX = "textures/gui/title/background/panorama_"

    fun isBlocked(path: String): Boolean = path in EXACT || path.startsWith(PANORAMA_PREFIX)

    fun isBlocked(location: ResourceLocation): Boolean = location.namespace == Namespaces.MINECRAFT && isBlocked(location.path)
}
