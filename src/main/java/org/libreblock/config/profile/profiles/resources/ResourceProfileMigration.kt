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

package org.libreblock.config.profile.profiles.resources

import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.assets.minecraft.index.IndexAssetsType
import org.libreblock.assets.pack.PackSources
import org.libreblock.client.resourcepack.PackService
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.InvalidPathException
import java.nio.file.Path

object ResourceProfileMigration {

    /**
     * The Pixlyzer urls are now a list
     */
    fun migrate1(data: ObjectNode) {
        val source = data.get("source").nullCast<ObjectNode>() ?: return

        source.remove("pixlyzer")?.asText()?.let {
            if (it == "https://gitlab.bixilon.de/bixilon/pixlyzer-data/-/raw/master/hash/\${hashPrefix}/\${fullHash}.mbf?inline=false") return@let
            val array = Jackson.MAPPER.createArrayNode()
            array.add(it)
            source.replace("pixlyzer", array)
        }
    }

    /**
     * Loading used to put the default urls before the stored ones: the last of equal urls is the stored one.
     * The packs were files anywhere; those in the folder of the packs are selected by their name now.
     */
    fun migrate3(data: ObjectNode) {
        data["assets"].nullCast<ObjectNode>()?.let(::packs)
        val source = data.get("source").nullCast<ObjectNode>() ?: return
        val urls = source.get("pixlyzer").nullCast<ArrayNode>() ?: return
        val distinct = urls.toList().asReversed().distinct().asReversed()
        urls.removeAll()
        urls.addAll(distinct)
    }

    private fun packs(assets: ObjectNode) {
        val packs = assets.remove("resource_packs").nullCast<ArrayNode>()?.takeIf { !it.isEmpty } ?: return
        if (assets["selected_packs"]?.isEmpty == false) return
        val selected = assets.putArray("selected_packs")
        for (pack in packs) {
            val path = pack["path"]?.asText() ?: continue
            val file = try {
                Path.of(path).toAbsolutePath().normalize()
            } catch (_: InvalidPathException) {
                continue
            }
            if (file.parent == PackService.folder.toAbsolutePath().normalize()) {
                selected.add(PackSources.FOLDER_PREFIX + file.fileName)
            } else {
                Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "The resource pack $path is not in ${PackService.folder}, move it there and select it again" }
            }
        }
    }

    fun migrate2(data: ObjectNode) {
        val assets = data.get("assets").nullCast<ObjectNode>() ?: return
        val types = assets.get("index_assets_types").nullCast<ArrayNode>() ?: return
        val oldDefault = IndexAssetsType.VALUES.map { it.name }.toSet()
        if (types.map { it.asText() }.toSet() != oldDefault) return

        for (index in types.size() - 1 downTo 0) {
            if (types[index].asText() == IndexAssetsType.SOUNDS.name) types.remove(index)
        }
    }
}
