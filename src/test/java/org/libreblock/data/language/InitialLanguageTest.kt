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

package org.libreblock.data.language

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.language.lang.GameLanguageTest.MemoryPack
import org.libreblock.data.registries.identified.Namespaces.minecraft

class InitialLanguageTest {
    private fun integrated(): SessionAssetsManager {
        if (!IntegratedAssets.DEFAULTS.loaded) IntegratedAssets.DEFAULTS.load(null)
        return SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply {
            preReload = true
            this += IntegratedAssets.DEFAULTS
        }
    }

    private val deprecated = MemoryPack(mapOf(
        "minecraft:lang/deprecated.json" to """{"removed":["block.minecraft.grass"],"renamed":{"item.minecraft.dune_armor_trim_smithing_template.new":"item.minecraft.dune_armor_trim_smithing_template"}}""",
    ))

    @Test
    fun `before the first reload only built-in english is loaded with deprecations and pre reload ordering`() {
        val assets = integrated()
        val language = LanguageUtil.loadGame("de_de", assets, jar = deprecated)
        assertTrue(language.preReload)
        assertFalse(language.rightToLeft)
        assertEquals("Done", language.forceTranslate(minecraft("addServer.add")).message)
        assertEquals("Dune Armor Trim", language.forceTranslate(minecraft("item.minecraft.dune_armor_trim_smithing_template")).message)
        assertNull(language.template(minecraft("item.minecraft.dune_armor_trim_smithing_template.new")))
        assertNull(language.template(minecraft("block.minecraft.grass")))
        assertEquals("block.minecraft.grass", language.forceTranslate(minecraft("block.minecraft.grass")).message)
    }

    @Test
    fun `bundled english loads from the default asset layer`() {
        val language = LanguageUtil.loadGame("en_us", integrated(), jar = deprecated)
        assertTrue(language.preReload)
        assertEquals("Dune Armor Trim", language.forceTranslate(minecraft("item.minecraft.dune_armor_trim_smithing_template")).message)
        assertNull(language.template(minecraft("item.minecraft.dune_armor_trim_smithing_template.new")))
    }
}
