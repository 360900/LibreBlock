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

package org.libreblock.config.profile.profiles.controls

import com.fasterxml.jackson.databind.node.ObjectNode
import de.bixilon.kutil.json.JsonObject
import org.libreblock.util.json.Jackson
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["profiles"])
class ControlsProfileMigrationTest {

    private fun migrate(data: Map<String, Any>): JsonObject {
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(data)
        ControlsProfileMigration.migrate1(tree)
        return Jackson.MAPPER.convertValue(tree, Jackson.JSON_MAP_TYPE)
    }

    fun `m1 drops sticky debug toggle`() {
        val map = migrate(mapOf("bindings" to mapOf(
            "libreblock:toggle_debug_hud" to mapOf("action" to mapOf("STICKY" to listOf("KEY_F3"))),
            "libreblock:chunk_border" to mapOf("action" to mapOf("MODIFIER" to listOf("KEY_F3"), "PRESS" to listOf("KEY_G"))),
        )))

        assertEquals(map, mapOf("bindings" to mapOf(
            "libreblock:chunk_border" to mapOf("action" to mapOf("MODIFIER" to listOf("KEY_F3"), "PRESS" to listOf("KEY_G"))),
        )))
    }

    fun `m1 keeps custom debug toggle`() {
        val data = mapOf("bindings" to mapOf(
            "libreblock:toggle_debug_hud" to mapOf("action" to mapOf("RELEASE" to listOf("KEY_F4"))),
        ))

        assertEquals(migrate(data), data)
    }

    fun `m2 drops old mouse sensitivity`() {
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("mouse" to mapOf("sensitivity" to 1.0, "scrollSensitivity" to 2.0)))
        ControlsProfileMigration.migrate2(tree)
        assertEquals(Jackson.MAPPER.convertValue(tree, Jackson.JSON_MAP_TYPE), mapOf("mouse" to mapOf("scrollSensitivity" to 2.0)))
    }

    fun `m3 drops the released spectator effect toggle and keeps a custom one`() {
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("bindings" to mapOf("libreblock:toggle_spectator_shader_effects" to mapOf("action" to mapOf("RELEASE" to listOf("KEY_F4"))))))
        ControlsProfileMigration.migrate3(tree)
        assertEquals(Jackson.MAPPER.convertValue(tree, Jackson.JSON_MAP_TYPE), mapOf("bindings" to emptyMap<String, Any>()))
        val custom = mapOf("bindings" to mapOf("libreblock:toggle_spectator_shader_effects" to mapOf("action" to mapOf("PRESS" to listOf("KEY_F7")))))
        val kept = Jackson.MAPPER.valueToTree<ObjectNode>(custom)
        ControlsProfileMigration.migrate3(kept)
        assertEquals(Jackson.MAPPER.convertValue(kept, Jackson.JSON_MAP_TYPE), custom)
    }

    private fun migrate4(culling: Map<String, Any>, visibility: Map<String, Any>): Any? {
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("version" to 4, "bindings" to mapOf("libreblock:debug_smart_culling" to culling, "libreblock:debug_chunk_section_visibility" to visibility)))
        ControlsProfileManager.migrate(tree)
        val migrated: JsonObject = Jackson.MAPPER.convertValue(tree, Jackson.JSON_MAP_TYPE)
        return migrated["bindings"]
    }

    private fun chord(key: String, vararg modifiers: String) = mapOf("action" to mapOf("MODIFIER" to modifiers.toList(), "PRESS" to listOf(key)))

    fun `m4 drops the old Shift defaults of the culling and visibility chords`() {
        assertEquals(migrate4(chord("KEY_L", "KEY_F3", "KEY_LEFT_SHIFT"), chord("KEY_V", "KEY_F3", "KEY_LEFT_SHIFT")), emptyMap<String, Any>())
    }

    fun `m4 keeps chosen keys of the culling and visibility chords`() {
        val culling = chord("KEY_P", "KEY_F3", "KEY_LEFT_SHIFT")
        val visibility = chord("KEY_V", "KEY_F3")
        assertEquals(migrate4(culling, visibility), mapOf("libreblock:debug_smart_culling" to culling, "libreblock:debug_chunk_section_visibility" to visibility))
    }

    private fun migrate5(vararg keys: String): Any? {
        val tree = Jackson.MAPPER.valueToTree<ObjectNode>(mapOf("version" to 5, "bindings" to mapOf("libreblock:stop_spectating" to mapOf("action" to mapOf("PRESS" to keys.toList())))))
        ControlsProfileManager.migrate(tree)
        val migrated: JsonObject = Jackson.MAPPER.convertValue(tree, Jackson.JSON_MAP_TYPE)
        return migrated["bindings"]
    }

    fun `m5 drops the old Left Shift default of stop spectating`() {
        assertEquals(migrate5("KEY_LEFT_SHIFT"), emptyMap<String, Any>())
    }

    fun `m5 keeps a chosen key of stop spectating`() {
        assertEquals(migrate5("KEY_K"), mapOf("libreblock:stop_spectating" to mapOf("action" to mapOf("PRESS" to listOf("KEY_K")))))
    }
}
