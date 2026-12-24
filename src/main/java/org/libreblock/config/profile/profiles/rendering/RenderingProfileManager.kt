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

package org.libreblock.config.profile.profiles.rendering

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.profile.storage.StorageProfileManager

object RenderingProfileManager : StorageProfileManager<RenderingProfile>() {
    override val type get() = RenderingProfile
    override val latestVersion get() = 3

    override fun migrate(version: Int, data: ObjectNode) = when (version) {
        1 -> data["biome"]?.nullCast<ObjectNode>()?.get("blending")?.nullCast<ObjectNode>()?.remove("algorithm").let { }
        2 -> migrate2(data)
        else -> Unit
    }

    /** The old defaults of the cloud distance and layers were stored while they had no effect. */
    private fun migrate2(data: ObjectNode) {
        val clouds = data["sky"]?.get("clouds")?.nullCast<ObjectNode>() ?: return
        if (clouds["maxDistance"]?.asDouble() == 60.0) clouds.remove("maxDistance")
        if (clouds["layers"]?.asInt() == 3) clouds.remove("layers")
    }
}
