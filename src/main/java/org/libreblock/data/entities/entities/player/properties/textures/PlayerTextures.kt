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

package org.libreblock.data.entities.entities.player.properties.textures

import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonInclude
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import de.bixilon.kutil.primitive.LongUtil.toLong
import de.bixilon.kutil.url.URLUtil.toURL
import de.bixilon.kutil.uuid.UUIDUtil.toUUID
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinMetadata
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.libreblock.util.yggdrasil.YggdrasilUtil
import java.util.*

data class PlayerTextures(
    @JsonInclude(JsonInclude.Include.NON_EMPTY) val name: String? = null,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) val uuid: UUID? = null,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) val date: Date? = null,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) val skin: SkinPlayerTexture? = null,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) val cape: PlayerTexture? = null,
    @JsonInclude(JsonInclude.Include.NON_EMPTY) val elytra: PlayerTexture? = null,
    @JsonIgnore val secure: Boolean = true,
    @JsonIgnore val packed: String? = null,
    @JsonIgnore val signature: String? = null,
) {

    companion object {

        private fun verify(encoded: String, signature: String?): Boolean {
            if (signature == null) return false
            val valid = runCatching { YggdrasilUtil.verify(encoded, signature) }.getOrDefault(false)
            if (!valid) Log.log(LogMessageType.NETWORK_IN, LogLevels.WARN) { "Profile textures have an invalid signature, loading them unsigned" }
            return valid
        }

        fun of(encoded: String, signature: String?): PlayerTextures {
            val secure = verify(encoded, signature)
            val json: Map<String, Any> = Jackson.MAPPER.readValue(Base64.getDecoder().decode(encoded), Jackson.JSON_MAP_TYPE)

            val textures = json["textures"]?.toJsonObject()
            return PlayerTextures(
                name = json["profileName"]?.toString(),
                uuid = json["profileId"]?.toString()?.toUUID(),
                date = json["timestamp"]?.toLong()?.let { Date(it) },
                skin = textures?.get("SKIN")?.toJsonObject()?.let { SkinPlayerTexture(it["url"].toString().toURL(), SkinMetadata(SkinModel.legacy(it["metadata"]?.toJsonObject()?.get("model") as? String))) },
                cape = textures?.get("CAPE")?.toJsonObject()?.let { PlayerTexture(it["url"].toString().toURL()) },
                elytra = textures?.get("ELYTRA")?.toJsonObject()?.let { PlayerTexture(it["url"].toString().toURL()) },
                secure = secure,
                packed = encoded,
                signature = signature,
            )
        }
    }
}
