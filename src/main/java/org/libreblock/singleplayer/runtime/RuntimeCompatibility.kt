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

    private val PROTOCOLS = mapOf(
        "26.3" to PUMPKIN_PROTOCOL,
        "26.4" to CLIENT_PROTOCOL,
    )
    private val BRIDGE_PROTOCOLS = mapOf(
        "3.4.14" to BRIDGE_PROTOCOL,
    )

    fun check(
        clientProtocol: Int = CLIENT_PROTOCOL,
        pumpkinProtocol: Int = PUMPKIN_PROTOCOL,
        bridgeProtocol: Int = BRIDGE_PROTOCOL,
        pumpkinVersion: String = PUMPKIN_VERSION,
    ): Compatibility = Compatibility(clientProtocol, pumpkinProtocol, bridgeProtocol, pumpkinVersion)

    fun check(
        clientProtocol: Int,
        manifest: RuntimeManifest,
    ): Compatibility = Compatibility(
        clientProtocol,
        manifest.pumpkin.protocol,
        manifest.viaProxy.maxProtocol,
        manifest.pumpkin.gameVersion,
    )

    fun installed(clientProtocol: Int = CLIENT_PROTOCOL): Compatibility = check(clientProtocol, RuntimeManifest.installed())

    fun protocol(gameVersion: String): Int? = PROTOCOLS[gameVersion]

    fun bridgeProtocol(version: String): Int? = BRIDGE_PROTOCOLS[version]
}

data class Compatibility(
    val clientProtocol: Int,
    val pumpkinProtocol: Int,
    val bridgeProtocol: Int,
    val pumpkinVersion: String = RuntimeCompatibility.PUMPKIN_VERSION,
) {
    val isSupported = clientProtocol == pumpkinProtocol || bridgeProtocol >= maxOf(clientProtocol, pumpkinProtocol)
    val requiresBridge = isSupported && clientProtocol != pumpkinProtocol
    val reason = if (isSupported) null else "Protocol $clientProtocol can not be translated to Pumpkin $pumpkinProtocol (ViaProxy supports up to $bridgeProtocol)"
    val recommendedAction = if (isSupported) null else "Wait for a release supporting protocol ${maxOf(clientProtocol, pumpkinProtocol)}"
}
