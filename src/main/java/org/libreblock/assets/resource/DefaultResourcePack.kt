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

package org.libreblock.assets.resource

import java.net.URI
import java.nio.file.Path

object DefaultResourcePack {
    const val NAME = "Pixel Perfection Legacy"
    const val AUTHOR = "NovaWostra"
    const val LICENSE = "CC BY 4.0"
    const val LINK = "https://modrinth.com/resourcepack/pixel-perfection-legacy"
    const val FILE_NAME = "Pixel Perfection 26.3-97.2.zip"

    private const val URL = "https://cdn.modrinth.com/data/6w3F4SEu/versions/UT4foa3M/Pixel%20Perfection%2026.3-97.2.zip"
    private const val SIZE = 34_824_963L
    private const val SHA512 = "ea6a690ac750c01e836ce28c141faa30b0e7b90e4f6236c5873a32ee6c2bf3f290e9cddd5246ff93c3fd01ef42a6f82fb3476fb0dccc5f276e9b67781bcbca86"

    private val download = ResourcePackDownload(SIZE, SHA512)

    fun path(): Path? = download.path { URI.create(URL).toURL().openStream() }
}
