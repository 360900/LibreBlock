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
    internal const val URL = "https://github.com/360900/LibreBlock/releases/download/pack-1/libreblock-pack-1.zip"
    internal const val SIZE = 21_852_352L
    internal const val SHA512 = "9ef4fd46d8228d8618e38b03c0e29acccfe55d063974458434b9d87d35660331e92d3420fd2ea9f935af2f3692b4112d3dd026832c037307595d2ca657a91fd7"

    private val download = ResourcePackDownload(SIZE, SHA512)

    fun path(): Path? = download.path { URI.create(URL).toURL().openStream() }
}
