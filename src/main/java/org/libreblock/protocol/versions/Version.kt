/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.versions

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.RegistriesLoader
import org.libreblock.protocol.packets.registry.PacketMapping
import org.libreblock.protocol.protocol.PacketDirections

class Version(
    val name: String,
    val versionId: Int,
    val protocolId: Int,
    val type: VersionTypes,
    private val packets: Lazy<Pair<PacketMapping, PacketMapping>>,
) {
    val s2c get() = packets.value.first
    val c2s get() = packets.value.second

    constructor(name: String, versionId: Int, protocolId: Int, type: VersionTypes, s2c: PacketMapping, c2s: PacketMapping) : this(name, versionId, protocolId, type, lazyOf(s2c to c2s))

    val sortingId: Int = if (versionId == -1) Int.MAX_VALUE else versionId


    fun load(profile: ResourcesProfile, latch: AbstractLatch): Registries {
        return RegistriesLoader.load(profile, this, latch)
    }

    override fun toString(): String {
        return name
    }

    operator fun compareTo(versionId: Int): Int {
        return this.versionId.compareTo(versionId)
    }

    operator fun get(directions: PacketDirections) = when (directions) {
        PacketDirections.CLIENT_TO_SERVER -> c2s
        PacketDirections.SERVER_TO_CLIENT -> s2c
    }

    operator fun compareTo(version: Version): Int {
        return this.versionId.compareTo(version.versionId)
    }

}
