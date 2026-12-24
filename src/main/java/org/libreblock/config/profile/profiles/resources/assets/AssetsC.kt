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

package org.libreblock.config.profile.profiles.resources.assets

import com.fasterxml.jackson.annotation.JsonIgnore
import org.libreblock.assets.minecraft.MinecraftPackFormat.LATEST
import org.libreblock.assets.minecraft.index.IndexAssetsType
import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.delegate.types.list.ListDelegate
import org.libreblock.config.profile.delegate.types.set.SetDelegate
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import java.util.concurrent.CopyOnWriteArrayList

class AssetsC(profile: ResourcesProfile) {
    var disableJarAssets by BooleanDelegate(profile, false)
    var disableIndexAssets by BooleanDelegate(profile, false)
    var defaultResourcePack by BooleanDelegate(profile, true)
    var defaultSounds by BooleanDelegate(profile, true)
    var indexAssetsTypes: MutableSet<IndexAssetsType> by SetDelegate(profile, mutableSetOf(*IndexAssetsType.VALUES).apply { remove(IndexAssetsType.SOUNDS) })
        private set

    @get:JsonIgnore
    var vanillaSounds: Boolean
        get() = IndexAssetsType.SOUNDS in indexAssetsTypes
        set(value) {
            if (value) indexAssetsTypes += IndexAssetsType.SOUNDS else indexAssetsTypes -= IndexAssetsType.SOUNDS
        }

    /** Selected pack ids, bottom to top */
    var selectedPacks: MutableList<String> by ListDelegate(profile, CopyOnWriteArrayList())
        private set

    var highContrast by BooleanDelegate(profile, false)

    /** Selected incompatible pack ids the player accepted */
    var incompatiblePacks: MutableList<String> by ListDelegate(profile, CopyOnWriteArrayList())
        private set

    val packFormat by IntDelegate(profile, -1, arrayOf(-1..-1, 0..LATEST))
}
