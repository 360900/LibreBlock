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

package org.libreblock.singleplayer.runtime

import org.libreblock.protocol.versions.VersionLoader

object RuntimeCompatibility {
    const val CLIENT_PROTOCOL = VersionLoader.PROTOCOL
    const val PUMPKIN_PROTOCOL = 777
    const val BRIDGE_PROTOCOL = 777
    const val PUMPKIN_VERSION = "26.3"

    fun check(
        clientProtocol: Int = CLIENT_PROTOCOL,
        pumpkinProtocol: Int = PUMPKIN_PROTOCOL,
        bridgeProtocol: Int = BRIDGE_PROTOCOL,
    ): Compatibility = Compatibility(clientProtocol, pumpkinProtocol, bridgeProtocol)
}

data class Compatibility(
    val clientProtocol: Int,
    val pumpkinProtocol: Int,
    val bridgeProtocol: Int,
) {
    val isSupported = clientProtocol == pumpkinProtocol || bridgeProtocol >= maxOf(clientProtocol, pumpkinProtocol)
    val requiresBridge = isSupported && clientProtocol != pumpkinProtocol
    val reason = if (isSupported) null else "Protocol $clientProtocol can not be translated to Pumpkin $pumpkinProtocol (ViaProxy supports up to $bridgeProtocol)"
    val recommendedAction = if (isSupported) null else "Wait for a release supporting protocol ${maxOf(clientProtocol, pumpkinProtocol)}"
}
