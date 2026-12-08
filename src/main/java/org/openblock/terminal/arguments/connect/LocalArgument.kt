/*
 * OpenBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.terminal.arguments.connect

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.defaultLazy
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.enum
import de.bixilon.kutil.enums.ValuesEnum
import de.bixilon.kutil.enums.ValuesEnum.Companion.names
import org.openblock.data.accounts.Account
import org.openblock.local.LocalConnection
import org.openblock.local.generator.ChunkGenerator
import org.openblock.local.generator.DebugGenerator
import org.openblock.local.generator.VoidGenerator
import org.openblock.local.generator.flat.FlatGenerator
import org.openblock.local.storage.DebugStorage
import org.openblock.local.storage.MemoryStorage
import org.openblock.local.storage.WorldStorage
import org.openblock.protocol.network.session.play.PlaySession
import org.openblock.protocol.versions.Version
import org.openblock.protocol.versions.Versions
import org.openblock.util.logging.Log
import org.openblock.util.logging.LogLevels
import org.openblock.util.logging.LogMessageType

class LocalArgument : OptionGroup(), AutoConnectFactory {
    val generator by option("--world-generator").enum<WorldGenerators>().default(WorldGenerators.DEFAULT)
    val storage by option("--world-storage").enum<WorldStorages>().defaultLazy { if (generator == WorldGenerators.DEBUG) WorldStorages.DEBUG else WorldStorages.MEMORY }


    override fun create(version: Version, account: Account): PlaySession {
        val version = if (version == Versions.AUTOMATIC) Versions["1.20.4"]!! else version
        Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "Starting local world (generator=${generator.name.lowercase()}, storage=${storage.name.lowercase()}) with version $version using account $account..." }
        return PlaySession(
            connection = LocalConnection(generator.factory, storage.factory),
            account = account,
            version = version,
        )
    }

    enum class WorldGenerators(val factory: (PlaySession) -> ChunkGenerator) {
        DEBUG(::DebugGenerator),
        FLAT(FlatGenerator.Companion::default),
        VOID({ VoidGenerator })
        ;

        companion object : ValuesEnum<WorldGenerators> {
            override val VALUES = values()
            override val NAME_MAP = names()

            val DEFAULT = FLAT
        }
    }

    enum class WorldStorages(val factory: (PlaySession) -> WorldStorage) {
        DEBUG(::DebugStorage),
        MEMORY(::MemoryStorage),
        ;

        companion object : ValuesEnum<WorldStorages> {
            override val VALUES = values()
            override val NAME_MAP = names()
        }
    }
}
