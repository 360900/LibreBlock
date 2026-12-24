/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.properties

import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.properties.general.GeneralP
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType


object LibreBlockPropertiesLoader {
    val type = Jackson.MAPPER.constructType(LibreBlockP::class.java)
    val reader = Jackson.MAPPER.readerFor(type)

    val UNKNOWN = LibreBlockP(GeneralP("unknown", 0L, false, false), null)

    /** Straight from the classpath, so it does not wait for the integrated assets (--version runs before they are loaded) */
    fun read(): LibreBlockP? = LibreBlockPropertiesLoader::class.java.getResourceAsStream("/assets/libreblock/version.json")?.readJson<LibreBlockP>(reader = reader)

    fun load() {
        val properties = read()
        LibreBlockProperties = if (properties == null) {
            // it should be fatal, but then users report it as error if they use an ide or ...
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not load build info! Do you have git installed and compiled with gradle? Updater will not work." }
            UNKNOWN
        } else {
            properties
        }

        RunConfiguration.APPLICATION_NAME += " ${LibreBlockProperties.general.name}"
        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "This is LibreBlock version ${LibreBlockProperties.general.name}${LibreBlockProperties.git?.let { ", built on ${it.commitShort}${it.branch?.let { branch -> "/$branch" } ?: ""}" } ?: ""}!" }
    }

    fun init() = Unit
}
