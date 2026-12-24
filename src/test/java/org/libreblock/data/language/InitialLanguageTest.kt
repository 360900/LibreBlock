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
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.multi.PriorityAssetsManager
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
        "minecraft:lang/deprecated.json" to """{"removed":["block.minecraft.grass","commands.item.entity.set.success.single"],"renamed":{"commands.item.absent":"commands.item.block.set.success","item.minecraft.dune_armor_trim_smithing_template.new":"item.minecraft.dune_armor_trim_smithing_template"}}""",
    ))

    @Test
    fun `before the first reload only built-in english is loaded with deprecations and pre reload ordering`() {
        val assets = integrated()
        val language = LanguageUtil.loadGame("de_de", assets, jar = deprecated)
        assertTrue(language.preReload)
        assertFalse(language.rightToLeft)
        assertEquals("Done", language.forceTranslate(minecraft("addServer.add")).message)
        assertEquals("Dune Armor Trim", language.forceTranslate(minecraft("item.minecraft.dune_armor_trim_smithing_template")).message)
    }

    private fun pack(vararg files: Pair<String, String>) = MemoryPack(files.associate { (path, data) -> "minecraft:$path" to data })

    @Test
    fun `dropped keys of our own texts stay for older servers`() {
        val language = LanguageUtil.loadGame("en_us", integrated(), jar = deprecated)
        assertEquals("Put Stone on Tester", language.forceTranslate(minecraft("commands.item.entity.set.success.single"), "Tester", "Stone").message)
        assertNotNull(language.template(minecraft("commands.item.block.set.success")))
        assertNotNull(language.template(minecraft("block.minecraft.grass")))
    }

    @Test
    fun `dropped keys of our own texts keep the text of the selected language`() {
        integrated()
        val german = pack(
            "pack.mcmeta" to """{"language":{"de_de":{"region":"Deutschland","name":"Deutsch"}}}""",
            "lang/de_de.json" to """{"block.minecraft.grass":"Gras"}""",
        )
        val language = LanguageUtil.loadGame("de_de", PriorityAssetsManager().apply { this += german; this += IntegratedAssets.DEFAULTS }, jar = deprecated)
        assertEquals("Gras", language.template(minecraft("block.minecraft.grass")))
    }

    @Test
    fun `dropped keys that are not our own stay dropped`() {
        val other = pack("lang/en_us.json" to """{"libreblock_test.dropped":"Text"}""")
        val rules = pack("lang/deprecated.json" to """{"removed":["libreblock_test.dropped"],"renamed":{}}""")
        integrated()
        val language = LanguageUtil.loadGame("en_us", PriorityAssetsManager().apply { this += other; this += IntegratedAssets.DEFAULTS }, jar = rules)
        assertNull(language.template(minecraft("libreblock_test.dropped")))
    }

    @Test
    fun `bundled english loads from the default asset layer`() {
        val language = LanguageUtil.loadGame("en_us", integrated(), jar = deprecated)
        assertTrue(language.preReload)
        assertEquals("Dune Armor Trim", language.forceTranslate(minecraft("item.minecraft.dune_armor_trim_smithing_template")).message)
    }
}
