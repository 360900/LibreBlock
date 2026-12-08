/*
 * OpenBlock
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

package org.openblock.properties

import org.openblock.assets.IntegratedAssets
import org.openblock.assets.util.InputStreamUtil.readJson
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.properties.general.GeneralP
import org.openblock.terminal.RunConfiguration
import org.openblock.util.json.Jackson
import org.openblock.util.logging.Log
import org.openblock.util.logging.LogLevels
import org.openblock.util.logging.LogMessageType


object OpenBlockPropertiesLoader {
    val type = Jackson.MAPPER.constructType(OpenBlockP::class.java)
    val reader = Jackson.MAPPER.readerFor(type)

    fun load() {
        val properties = IntegratedAssets.DEFAULT.getOrNull(openblock("version.json"))?.readJson<OpenBlockP>(reader = reader)
        OpenBlockProperties = if (properties == null) {
            // it should be fatal, but then users report it as error if they use an ide or ...
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Can not load build info! Do you have git installed and compiled with gradle? Updater will not work." }
            OpenBlockP(GeneralP("unknown", 0L, false, false), null)
        } else {
            properties
        }

        RunConfiguration.APPLICATION_NAME += " ${OpenBlockProperties.general.name}"
        Log.log(LogMessageType.OTHER, LogLevels.INFO) { "This is OpenBlock version ${OpenBlockProperties.general.name}${OpenBlockProperties.git?.let { ", built on ${it.commitShort}/${it.branch}" } ?: ""}!" }
    }

    fun init() = Unit
}
