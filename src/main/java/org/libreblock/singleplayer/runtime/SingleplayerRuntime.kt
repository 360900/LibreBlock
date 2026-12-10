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

import org.libreblock.singleplayer.bridge.ViaProxyConfig
import org.libreblock.singleplayer.bridge.ViaProxyServer
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.pumpkin.PumpkinConfig
import org.libreblock.singleplayer.pumpkin.PumpkinServer
import java.nio.file.Path

interface SingleplayerRuntime {
    val pumpkinVersion: String
    val bridgeVersion: String
    val protocol: Int get() = RuntimeCompatibility.PUMPKIN_PROTOCOL
    val bridgeProtocol: Int get() = RuntimeCompatibility.BRIDGE_PROTOCOL

    fun compatibility(clientProtocol: Int): Compatibility = RuntimeCompatibility.check(clientProtocol, protocol, bridgeProtocol)

    fun installPumpkin()
    fun installBridge()
    fun pumpkin(directory: Path, config: PumpkinConfig): ServerHandle
    fun bridge(directory: Path, config: ViaProxyConfig): ServerHandle
}

class InstalledRuntime(
    private val installer: RuntimeInstaller = RuntimeInstaller(),
    private val manifest: RuntimeManifest = RuntimeManifest.installed(),
    private val local: LocalPumpkin? = LocalPumpkin.fromEnvironment(),
) : SingleplayerRuntime {
    override val pumpkinVersion: String get() = local?.version ?: manifest.pumpkin.version
    override val bridgeVersion: String get() = manifest.viaProxy.version
    override val protocol: Int get() = local?.protocol ?: manifest.pumpkin.protocol
    override val bridgeProtocol: Int get() = manifest.viaProxy.maxProtocol

    override fun installPumpkin() {
        if (local == null) installer.pumpkin(manifest = manifest)
    }

    override fun installBridge() {
        installer.bridge(manifest)
    }

    override fun pumpkin(directory: Path, config: PumpkinConfig): ServerHandle {
        val binary = local?.binary ?: installer.pumpkin(manifest = manifest)
        return PumpkinServer(directory, config, PumpkinServer.command(binary), protocol = protocol)
    }

    override fun bridge(directory: Path, config: ViaProxyConfig): ServerHandle {
        return ViaProxyServer(directory, config, ViaProxyServer.command(installer.bridge(manifest), config), protocol = protocol)
    }
}
