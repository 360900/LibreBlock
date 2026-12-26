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

package org.libreblock.config.profile.profiles.entity

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.profile.storage.StorageProfileManager

object EntityProfileManager : StorageProfileManager<EntityProfile>() {
    override val type get() = EntityProfile
    override val latestVersion get() = 1

    /** The first release looked for slim skins by default, and no screen of it had that option. The option for full hit boxes is only in older files. */
    override fun upgrade(data: ObjectNode): Boolean {
        val features = data["features"]?.nullCast<ObjectNode>() ?: return false
        if (features["hitbox"]?.nullCast<ObjectNode>()?.remove("lazy") == null) return false
        features["player"]?.nullCast<ObjectNode>()?.let { if (it["detect_slim"]?.asBoolean() == true) it.remove("detect_slim") }
        return true
    }
}
