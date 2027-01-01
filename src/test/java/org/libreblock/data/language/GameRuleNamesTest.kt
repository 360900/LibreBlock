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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.pack.AssetsManagerPackResources
import org.libreblock.assets.pack.FormatRange
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackFormat
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.data.language.lang.GameLanguageTest.MemoryPack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.gamerule.GameRules
import org.libreblock.test.BundledLanguages
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameRuleNamesTest {
    private val rules = GameRules.enabled(emptyList())

    @BeforeEach
    fun load() {
        for (assets in listOf(IntegratedAssets.DEFAULT, IntegratedAssets.DEFAULTS)) if (!assets.loaded) assets.load()
    }

    @AfterEach
    fun reset() = IntegratedLanguage.load("en_us")

    private fun file(language: String, json: String) = MemoryPack(mapOf("minecraft:lang/$language.json" to json), builtin = false)
    private fun pack(vararg texts: Pair<String, String>, language: String = "en_us"): MemoryPack {
        return file(language, texts.joinToString(",", "{", "}") { (key, text) -> "\"$key\":\"$text\"" })
    }

    /** [packs] from the highest to the lowest, over the bundled files. */
    private fun language(code: String, vararg packs: AssetsManager, jar: AssetsManager? = null): Map<String, String> {
        val assets = PriorityAssetsManager(*packs, IntegratedAssets.DEFAULTS)
        return LanguageUtil.loadGame(code, assets, jar).data
    }

    /** As [language], through the pack stack of a session. */
    private fun session(code: String, vararg packs: AssetsManager, jar: AssetsManager? = null): Map<String, String> {
        val selected = packs.reversed().mapIndexed { index, pack ->
            val metadata = PackMetadata("d", FormatRange(PackFormat.GAME, PackFormat.GAME))
            Pack("file/$index", "$index", PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { AssetsManagerPackResources(pack, "$index", setOf("minecraft")) }
        }
        val vanilla = PackSources.vanilla { error("the vanilla pack uses the base") }
        val stack = PackStackAssetsManager(PriorityAssetsManager(IntegratedAssets.DEFAULTS), listOf(vanilla) + selected)
        stack.load()
        try {
            val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0)))
            assets += stack
            assets.packs = stack
            return LanguageUtil.loadGame(code, assets, jar).data
        } finally {
            stack.unload()
        }
    }

    /** As the game's own list renames them. */
    private val renames = MemoryPack(
        mapOf(
            "minecraft:lang/deprecated.json" to """{"removed":[],"renamed":{
                "gamerule.keepInventory":"gamerule.minecraft.keep_inventory",
                "gamerule.pvp.description":"gamerule.minecraft.pvp.description"
            }}"""
        )
    )

    @Test
    fun `every rule and category has a name in every bundled language`() {
        val described = listOf("respawn_radius", "mob_explosion_drop_decay", "tnt_explosion_drop_decay", "players_nether_portal_default_delay", "players_nether_portal_creative_delay")
        for (code in BundledLanguages.texts("gamerule.keepInventory").keys) {
            val texts = language(code)
            assertEquals(emptyList(), rules.filter { it.key !in texts }.map { it.id }, code)
            assertEquals(emptyList(), GameRules.Category.entries.filter { it.key !in texts }, code)
            assertEquals(emptyList(), described.filter { texts["gamerule.minecraft.$it.description"].isNullOrBlank() }, code)
        }
    }

    @Test
    fun `the phantom rule uses the same name as the mob in each bundled locale`() {
        val mobKey = "entity.minecraft.phantom"
        val ruleKey = "gamerule.doInsomnia"
        for ((code, texts) in BundledLanguages.texts(mobKey, ruleKey)) {
            val mob = texts[mobKey].orEmpty()
            val rule = texts[ruleKey].orEmpty()
            assertTrue(mob.isNotBlank() && rule.contains(mob, ignoreCase = true), "$code: '$rule' should use '$mob'")
        }
    }

    @Test
    fun `the revised rules name respawning phantoms and the drops of destroyed blocks`() {
        val texts = language("en_us")
        val expected = mapOf(
            "respawn_radius" to "Respawn Radius",
            "respawn_radius.description" to "How far from the world spawn players without a bed can appear.",
            "spawn_phantoms" to "Phantom Spawning",
            "mob_explosion_drop_decay" to "Mob Explosion Drop Decay",
            "mob_explosion_drop_decay.description" to "Whether blocks destroyed by mob explosions lose some of their drops.",
            "tnt_explosion_drop_decay" to "TNT Explosion Drop Decay",
            "tnt_explosion_drop_decay.description" to "Whether blocks destroyed by TNT lose some of their drops.",
        )
        for ((key, text) in expected) assertEquals(text, texts["gamerule.minecraft.$key"], key)
    }

    @Test
    fun `the portal rules describe time inside the portal in each mode`() {
        val texts = language("en_us")
        for ((id, label, mode) in listOf(
            Triple("default", "Nether Portal Delay", "outside Creative mode"),
            Triple("creative", "Nether Portal Delay in Creative Mode", "in Creative mode"),
        )) {
            val key = "gamerule.minecraft.players_nether_portal_${id}_delay"
            assertEquals(label, texts[key])
            assertEquals("Ticks a player $mode must stand in a Nether portal before it takes them along.", texts["$key.description"])
        }
    }

    @Test
    fun `names and descriptions come from the older keys`() {
        for ((code, name, description, category) in listOf(
            listOf("en_us", "Keep Inventory", "Whether blocks drop items when broken.", "Drops"),
            listOf("de_de", "Inventar behalten", "Ob Blöcke beim Abbauen Gegenstände fallen lassen.", "Beute"),
        )) {
            val texts = language(code)
            assertEquals(name, texts["gamerule.minecraft.keep_inventory"])
            assertEquals(description, texts["gamerule.minecraft.block_drops.description"])
            assertEquals(category, texts["gamerule.category.minecraft.drops"])
            assertEquals(name, texts["gamerule.keepInventory"]) // older servers
        }
    }

    @Test
    fun `without a session the names are there too`() {
        IntegratedLanguage.load("de_de")
        assertEquals("Inventar behalten", IntegratedLanguage.LANGUAGE.template(minecraft("gamerule.minecraft.keep_inventory")))
        assertEquals("Beute", IntegratedLanguage.LANGUAGE.template(minecraft("gamerule.category.minecraft.drops")))
    }

    @Test
    fun `rules with the opposite meaning keep their own name`() {
        val texts = language("en_us")
        assertEquals("Raids", texts["gamerule.minecraft.raids"])
        assertEquals("Verify Elytra Movement", texts["gamerule.minecraft.elytra_movement_check"])
        assertEquals("Verify Player Movement", texts["gamerule.minecraft.player_movement_check"])
        assertEquals("How Far Fire Spreads", texts["gamerule.minecraft.fire_spread_radius_around_player"])
        assertEquals("Whether mobs that were attacked stay angry at any player.", texts["gamerule.minecraft.universal_anger.description"])
    }

    @Test
    fun `names of a pack win`() {
        val pack = pack("gamerule.minecraft.keep_inventory" to "Pack", "gamerule.category.minecraft.drops" to "Pack drops")
        for (jar in listOf(null, renames)) {
            val texts = language("en_us", pack, jar = jar)
            assertEquals("Pack", texts["gamerule.minecraft.keep_inventory"], "$jar")
            assertEquals("Pack drops", texts["gamerule.category.minecraft.drops"], "$jar")
            assertEquals("Keep Inventory", texts["gamerule.keepInventory"], "$jar")
            assertEquals("Whether players can damage each other.", texts["gamerule.minecraft.pvp.description"], "$jar")
        }
        assertEquals("Older", language("en_us", pack("gamerule.keepInventory" to "Older"), jar = renames)["gamerule.minecraft.keep_inventory"])
    }

    @Test
    fun `a pack with the text of the bundled file is still a pack`() {
        for ((code, name) in listOf("en_us" to "Keep Inventory", "de_de" to "Inventar behalten")) {
            val json = IntegratedAssets.DEFAULTS[minecraft("lang/$code.json")].use { it.readBytes().decodeToString() }
            val lower = pack("gamerule.minecraft.keep_inventory" to "Pack", language = code)
            for (load in listOf(::language, ::session)) {
                // its older keys are no names, so those of the pack below stay
                assertEquals("Pack", load(code, arrayOf(file(code, json), lower), null)["gamerule.minecraft.keep_inventory"], code)
                assertEquals(name, load(code, arrayOf(file(code, json)), null)["gamerule.minecraft.keep_inventory"], code)
                // the game's list renames them, as it does with any other text of a pack
                for (text in listOf(name, "Older")) {
                    val upper = pack("gamerule.keepInventory" to text, language = code)
                    assertEquals(text, load(code, arrayOf(upper, lower), renames)["gamerule.minecraft.keep_inventory"], code)
                }
                assertEquals("Pack", load(code, arrayOf(lower), renames)["gamerule.minecraft.keep_inventory"], code)
            }
        }
    }

    @Test
    fun `bundled names win over those of the game`() {
        val game = MemoryPack(mapOf("minecraft:lang/en_us.json" to """{"gamerule.minecraft.keep_inventory":"Game","gamerule.minecraft.other":"Game"}"""))
        for (jar in listOf(null, renames)) {
            val texts = LanguageUtil.loadGame("en_us", PriorityAssetsManager(IntegratedAssets.DEFAULTS, game), jar).data
            assertEquals("Keep Inventory", texts["gamerule.minecraft.keep_inventory"], "$jar")
            assertEquals("Game", texts["gamerule.minecraft.other"], "$jar")
        }
    }

    @Test
    fun `older keys of a pack alone are no names`() {
        val texts = LanguageUtil.loadGame("en_us", PriorityAssetsManager().apply { this += pack("gamerule.keepInventory" to "Pack") }, null).data
        assertNull(texts["gamerule.minecraft.keep_inventory"])
    }
}
