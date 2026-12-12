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

package org.libreblock.data.registries.registries

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.registries.fallback.FallbackRegistries
import org.libreblock.data.vanilla.VanillaRelease
import org.libreblock.protocol.protocol.ProtocolVersions
import org.libreblock.protocol.versions.Version
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object RegistriesLoader {

    fun load(profile: ResourcesProfile, version: Version, latch: AbstractLatch): Registries {
        val registries = if (version >= ProtocolVersions.V_26_4) VanillaRegistries.load(version, latch) else PixLyzerUtil.loadRegistry(version, profile, latch)
        if (version >= ProtocolVersions.V_26_4) prepareKnownPacks(version)

        registries.setDefaultParents(version)

        return registries
    }

    /** The known packs' data pack, which no spec tabulates yet. Without it no known pack is selected and the server sends every registry entry inline (data/synced-registries 1.2, 1.4). */
    private fun prepareKnownPacks(version: Version) {
        try {
            VanillaRelease(version.name).data
        } catch (error: Throwable) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Could not prepare the known packs of ${version.name}, the server has to send its registries: $error" }
        }
    }

    private fun Registries.setDefaultParents(version: Version) {
        equipmentSlot.parent = FallbackRegistries.EQUIPMENT_SLOTS.forVersion(version)
        entityDataTypes.parent = FallbackRegistries.ENTITY_DATA_TYPES.forVersion(version)
        entityAnimation.parent = FallbackRegistries.ENTITY_ANIMATION.forVersion(version)
        entityActions.parent = FallbackRegistries.ENTITY_ACTIONS.forVersion(version)
        messageType.parent = FallbackRegistries.MESSAGE_TYPES.forVersion(version)

        containerType.parent = FallbackRegistries.CONTAINER_TYPE.forVersion(version)
        gameEvent.parent = FallbackRegistries.GAME_EVENT.forVersion(version)
        worldEvent.parent = FallbackRegistries.WORLD_EVENT.forVersion(version)
        vibrationSource.parent = FallbackRegistries.VIBRATION_SOURCE.forVersion(version)
        catVariants.parent = FallbackRegistries.CAT_VARIANT.forVersion(version)
    }
}
