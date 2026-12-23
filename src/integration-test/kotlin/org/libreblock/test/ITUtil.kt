/*
 * LibreBlock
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

package org.libreblock.test

import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.registries.PixLyzerUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.versions.Version
import org.objenesis.ObjenesisStd
import org.testng.SkipException

object ITUtil {
    private val profile = ResourcesProfile().apply { assets.defaultResourcePack = false }
    val registries: MutableMap<Version, Registries> = mutableMapOf()
    private val objenesis = ObjenesisStd()


    private fun loadPixlyzerData(version: Version): Registries {
        val registries = Registries(false, version)

        val data = PixLyzerUtil.load(profile, version)

        registries.load(data, SimpleLatch(0))

        return registries
    }

    fun loadRegistries(version: Version) = registries.getOrPut(version) { loadPixlyzerData(version) }

    @Deprecated("Its not implemented")
    fun todo() {
        throw SkipException("Not yet implemented!")
    }

    fun <T> Class<T>.allocate(): T {
        return objenesis.newInstance(this)
    }
}

fun PlayerEntity.testGamemode(gamemode: Gamemodes) {
    testEntryGamemode(gamemode)
    (this as? LocalPlayerEntity)?.localGamemode = gamemode
}

/** Sets the instant-build ability flag of the abilities packet, leaving every game mode untouched. */
fun LocalPlayerEntity.testInfiniteMaterials(value: Boolean = true) {
    abilities = abilities.copy(infiniteMaterials = value)
}

/** Gives the player a tab list entry with [gamemode], leaving the local game mode untouched. */
fun PlayerEntity.testEntryGamemode(gamemode: Gamemodes) {
    val id = uuid
    val entry = id?.let { session.tabList.uuid[it] }
    if (entry != null) {
        entry.gamemode = gamemode
    } else {
        additional.gamemode = gamemode
        if (id != null) session.tabList.uuid[id] = additional
    }
}
