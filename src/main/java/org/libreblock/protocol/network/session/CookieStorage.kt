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

package org.libreblock.protocol.network.session

import org.libreblock.data.registries.identified.ResourceLocation
import java.util.concurrent.ConcurrentHashMap

class CookieStorage(cookies: Map<ResourceLocation, ByteArray> = emptyMap()) {
    private val cookies = ConcurrentHashMap(cookies)

    operator fun get(key: ResourceLocation): ByteArray? = cookies[key]

    operator fun set(key: ResourceLocation, value: ByteArray) {
        cookies[key] = value
    }

    fun copy() = CookieStorage(cookies)

    fun clear() = cookies.clear()

    companion object {
        const val MAX_PAYLOAD = 5120
    }
}
