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
    internal const val SIZE = 20_904_708L
    internal const val SHA512 = "242afb2968022015ea196451df32bd9898993b345abbc6cc851a4e32bcd42839a6d8a2fec48f1c8f0718843dc194f9feaefb2e75c205b5aa4e632aa030be185f"

    private val download = ResourcePackDownload(SIZE, SHA512)

    fun path(): Path? = download.path { URI.create(URL).toURL().openStream() }
}
