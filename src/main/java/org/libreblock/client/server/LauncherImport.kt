/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.server

import com.fasterxml.jackson.databind.JsonNode
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.assets.util.FileAssetsUtil
import org.libreblock.config.SaveQueue
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.config.profile.storage.CarriedSettings
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.data.text.ChatComponent
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The servers and the account profile of the old launcher, which its profile held: they join the server list and the selected profile. */
object LauncherImport {

    fun run() {
        val storages = (listOf(ErosProfileManager.selected) + ErosProfileManager.profiles.values).mapNotNullTo(LinkedHashSet()) { it.storage as? FileStorage }
        try {
            servers(storages)
        } catch (error: Exception) { // they stay in the profiles
            Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not take over the servers of the old launcher: $error" }
        }
        val name = CarriedSettings.of(storages.firstOrNull(), CarriedSettings.ACCOUNTS)?.asText()
        AccountProfileManager[name ?: ""]?.let { AccountProfileManager.selected = it }
        for (storage in storages) CarriedSettings.done(storage, CarriedSettings.ACCOUNTS)
    }

    private fun servers(storages: Set<FileStorage>) {
        val older = storages.filter { CarriedSettings.of(it, CarriedSettings.SERVERS) != null }
        if (older.isEmpty()) return
        val list = ServerList().apply { load() }
        val added = ArrayList<String>()
        for (storage in older) {
            val known = list.visible.mapTo(HashSet()) { it.ip }
            for (entry in CarriedSettings.of(storage, CarriedSettings.SERVERS)!!) {
                val server = server(entry)?.takeIf { it.ip !in known } ?: continue
                list.add(server, hidden = false)
                added += server.ip
            }
        }
        if (added.isNotEmpty()) {
            list.save()
            SaveQueue.instance.flush()
            val saved = ServerList().apply { load() }.visible.map { it.ip }
            if (!saved.containsAll(added)) return // at the next start again
            Log.log(LogMessageType.PROFILES, LogLevels.INFO) { "Took over ${added.size} servers of the old launcher" }
        }
        for (storage in older) CarriedSettings.done(storage, CarriedSettings.SERVERS)
    }

    private fun server(entry: JsonNode): ServerData? {
        val address = entry["address"]?.textValue()?.takeIf { it.isNotBlank() } ?: return null
        val name = entry["name"]?.let { if (it.isTextual) it.textValue() else ChatComponent.of(Jackson.MAPPER.convertValue(it, Any::class.java)).legacy }
        val server = ServerData(name?.removeSuffix("§r")?.takeIf { it.isNotBlank() } ?: address, address)
        val hash = entry["favicon_hash"]?.textValue()?.takeIf { hash -> hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' } }
        server.icon = hash?.let { runCatching { FileAssetsUtil.readOrNull(it, FileAssetsTypes.FAVICON) }.getOrNull() }?.takeIf { ServerIcons.validHeader(it) && ServerIcons.uploadable(it) }
        server.resourcePackPolicy = ServerData.ResourcePackPolicy.of((entry["acceptTextures"] ?: entry["accept_textures"])?.takeIf { it.isBoolean }?.booleanValue())
        return server
    }
}
