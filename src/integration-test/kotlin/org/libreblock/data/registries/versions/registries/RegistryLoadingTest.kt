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

package org.libreblock.data.registries.versions.registries

import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.MinecraftItems
import org.libreblock.data.registries.registries.Registries
import org.libreblock.protocol.protocol.ProtocolVersions.V_1_17
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.SkipException
import org.testng.annotations.Test

@Test(groups = ["pixlyzer"], dependsOnGroups = ["version"], priority = Int.MAX_VALUE, timeOut = 15000L)
abstract class RegistryLoadingTest(val versionName: String) {
    protected var _registries: Registries? = null
    val registries: Registries get() = _registries ?: throw SkipException("")
    protected var _version: Version? = null
    val version: Version get() = _version ?: throw SkipException("")


    @Test(priority = 10000)
    open fun loadVersion() {
        this._version = Versions[versionName]
    }


    fun testItemSimple() {
        assertNotNull(registries.item[MinecraftItems.COAL])
    }

    fun testBlockSimple() {
        assertNotNull(registries.block[MinecraftBlocks.DIRT])
    }

    fun entities() {
        assertEquals(registries.entityType[RemotePlayerEntity]?.height, 1.8f)
        assertEquals(registries.entityType[Zombie]?.height, 1.95f)
        assertEquals(registries.entityType[ItemEntity]?.height, 0.25f)
    }

    fun biome() {
        if (version >= V_1_17) throw SkipException("Biomes are datapack only")

        val plains = registries.biome[minecraft("plains")]!!
        assertEquals(plains.temperature, 0.8f)
        assertEquals(plains.downfall, 0.4f)
    }
}
