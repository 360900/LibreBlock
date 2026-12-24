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

import org.libreblock.assets.AssetsProgress
import org.libreblock.util.http.DownloadUtil
import java.net.URI
import java.nio.file.Path

object DefaultResourcePack {
    internal const val URL = "https://github.com/360900/LibreBlock/releases/download/pack-3/libreblock-pack-3.zip"
    internal const val SIZE = 13_106_902L
    internal const val SHA512 = "02c594c063308d91889caa153b62a09959394dafec31e193c746c51ad76cc436846bcb474a5a00a1bdb3842d24e9dd65fb5124c2caef13a1c8cf6a013f47505f"

    private val download = ResourcePackDownload(SIZE, SHA512, name = "the default resource pack")

    private val enabled get() = System.getenv("LIBREBLOCK_DEFAULT_PACK") != "off"

    val steps get() = if (enabled) download.steps else 0

    fun path(progress: AssetsProgress? = null): Path? {
        if (!enabled) return null
        return download.path(progress) { DownloadUtil.open(URI.create(URL).toURL()) }
    }

    /** The pack if it was downloaded before. */
    fun stored(): Path? = if (enabled) download.stored() else null
}
