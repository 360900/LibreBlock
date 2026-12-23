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

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.json.JsonObject
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["profiles"])
class ResourceProfileMigrationTest {


    fun `m1 default urls`() {
        val data = mapOf(
            "source" to mapOf(
                "pixlyzer" to "https://gitlab.bixilon.de/bixilon/pixlyzer-data/-/raw/master/hash/\${hashPrefix}/\${fullHash}.mbf?inline=false",
                "libreblock_meta" to "https://gitlab.bixilon.de/bixilon/minosoft-meta-bin/-/raw/master/\${hashPrefix}/\${fullHash}?ref_type=heads",
            )
        )
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(data)
        ResourceProfileMigration.migrate1(tree)
        val map = Jackson.MAPPER.convertValue<JsonObject>(tree, Jackson.JSON_MAP_TYPE)

        assertEquals(map, mapOf(
            "source" to emptyMap<String, Any>() // removing them will put the default value up
        ))
    }

    fun `m1 custom urls`() {
        val data = mapOf(
            "source" to mapOf(
                "pixlyzer" to "https://custom.bixilon.de/bixilon/pixlyzer-data/-/raw/master/hash/\${hashPrefix}/\${fullHash}.mbf?inline=false",
                "libreblock_meta" to "https://custom.bixilon.de/bixilon/minosoft-meta-bin/-/raw/master/\${hashPrefix}/\${fullHash}?ref_type=heads",
            )
        )
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(data)
        ResourceProfileMigration.migrate1(tree)
        val map = Jackson.MAPPER.convertValue<JsonObject>(tree, Jackson.JSON_MAP_TYPE)

        assertEquals(map, mapOf(
            "source" to mapOf(
                "pixlyzer" to listOf(
                    "https://custom.bixilon.de/bixilon/pixlyzer-data/-/raw/master/hash/\${hashPrefix}/\${fullHash}.mbf?inline=false",
                ),
                "libreblock_meta" to listOf(
                    "https://custom.bixilon.de/bixilon/minosoft-meta-bin/-/raw/master/\${hashPrefix}/\${fullHash}?ref_type=heads",
                ),
            )
        ))
    }

    fun `m2 default asset types drop sounds`() {
        val data = mapOf(
            "assets" to mapOf(
                "index_assets_types" to listOf("LANGUAGE", "SOUNDS", "TEXTURES", "OTHER"),
            )
        )
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(data)
        ResourceProfileMigration.migrate2(tree)
        val map = Jackson.MAPPER.convertValue<JsonObject>(tree, Jackson.JSON_MAP_TYPE)

        assertEquals(map, mapOf(
            "assets" to mapOf(
                "index_assets_types" to listOf("LANGUAGE", "TEXTURES", "OTHER"),
            )
        ))
    }

    fun `m2 custom asset types keep sounds`() {
        val data = mapOf(
            "assets" to mapOf(
                "index_assets_types" to listOf("LANGUAGE", "SOUNDS"),
            )
        )
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(data)
        ResourceProfileMigration.migrate2(tree)
        val map = Jackson.MAPPER.convertValue<JsonObject>(tree, Jackson.JSON_MAP_TYPE)

        assertEquals(map, mapOf(
            "assets" to mapOf(
                "index_assets_types" to listOf("LANGUAGE", "SOUNDS"),
            )
        ))
    }

    fun `m3 drops duplicate urls and keeps the stored order`() {
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("source" to mapOf("pixlyzer" to listOf("a", "b", "c", "a", "b", "c", "mine", "b"), "libreblock_meta" to listOf("own"))))
        ResourceProfileMigration.migrate3(tree)
        val map = Jackson.MAPPER.convertValue<JsonObject>(tree, Jackson.JSON_MAP_TYPE)

        assertEquals(map, mapOf("source" to mapOf("pixlyzer" to listOf("a", "c", "mine", "b"), "libreblock_meta" to listOf("own"))))
    }

    fun `loading a saved profile does not grow its lists`() {
        val defaults = ResourcesProfile()
        defaults.assets.selectedPacks += "file/a.zip"
        val saved = Jackson.MAPPER.valueToTree<ObjectNode>(defaults)
        val loaded = ResourcesProfile()
        repeat(2) { ResourcesProfileManager.unsafeUpdate(loaded, saved.deepCopy()) }

        assertEquals(loaded.source.pixlyzer.toList(), defaults.source.pixlyzer.toList())
        assertEquals(loaded.source.libreblockMeta.toList(), defaults.source.libreblockMeta.toList())
        assertEquals(loaded.assets.selectedPacks.toList(), listOf("file/a.zip"))
    }

    fun `own urls replace the default ones`() {
        val loaded = ResourcesProfile()
        ResourcesProfileManager.unsafeUpdate(loaded, Jackson.MAPPER.valueToTree(mapOf("source" to mapOf("pixlyzer" to listOf("mine")))))

        assertEquals(loaded.source.pixlyzer.toList(), listOf("mine"))
        assertEquals(loaded.source.libreblockMeta.size, 3)
    }
}
