/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.config.profile

import com.fasterxml.jackson.databind.node.ObjectNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.entity.EntityProfileManager
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.config.profile.profiles.gui.GUIProfileManager
import org.libreblock.config.profile.profiles.particle.ParticleProfileManager
import org.libreblock.config.profile.profiles.rendering.RenderingProfileManager
import org.libreblock.config.profile.profiles.resources.ResourcesProfileManager
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.util.json.Jackson
import java.nio.file.Path

/** A profile file that still holds options LibreBlock no longer has loads without a warning, and keeps everything else. */
class RemovedOptionsTest {
    @TempDir
    lateinit var dir: Path

    private fun <P : Profile> check(manager: StorageProfileManager<P>, removed: String, kept: String, expected: P.() -> List<Pair<Any?, Any?>>) {
        val old = Jackson.MAPPER.readTree(removed) as ObjectNode
        val file = Jackson.MAPPER.readerForUpdating(old.deepCopy()).readValue<ObjectNode>(kept).put("version", manager.latestVersion)
        val storage = FileStorage("Old", manager, dir.resolve("Old.json").toFile())
        val profile = manager.load(storage, file)

        for ((value, wanted) in profile.expected()) assertEquals(wanted, value)
        assertFalse(storage.dropped, "a value was reported as unreadable")
        assertFalse(storage.locked)
        assertFalse(storage.invalid, "nothing changed")
        val saved = Jackson.MAPPER.valueToTree<ObjectNode>(profile)
        assertEquals(emptyList<String>(), leaves(old).filterNot { saved.at(it).isMissingNode })
    }

    private fun leaves(node: ObjectNode, path: String = ""): List<String> = node.properties().flatMap { (name, value) -> if (value is ObjectNode) leaves(value, "$path/$name") else listOf("$path/$name") }

    @Test
    fun `options of the old launcher`() = check(
        ErosProfileManager,
        """{"general": {"account_profile": "Other", "render_skin_overlay": false, "hide_eros_once_connected": true},
            "theme": {"theme": "dark"}, "text": {"colored": false, "obfuscated": false},
            "server": {"modify": {"show_releases": false, "show_snapshots": true}, "entries": [{"address": "localhost", "name": "Old", "query_version": false}]}}""",
        """{"general": {"language": "de_de", "profile_overrides": {"libreblock:gui": "Big"}}, "server": {"list": {"last_server": "example.org"}}}""",
    ) { listOf(general.language to "de_de", general.profileOverrides.values.toList() to listOf("Big"), server.list.lastServer to "example.org") }

    @Test
    fun `full hit boxes`() = check(EntityProfileManager, """{"features": {"hitbox": {"lazy": true}}}""", """{"features": {"hitbox": {"show_invisible": true}}}""") { listOf(features.hitbox.showInvisible to true) }

    @Test
    fun `the frame limit and focus pause of the hud`() = check(GUIProfileManager, """{"hud": {"framerate_limit": 60, "pause_on_lost_focus": false}}""", """{"hud": {"subtitles": true, "debug_scale": 2}}""") { listOf(hud.subtitles to true, hud.debugScale to 2) }

    @Test
    fun `explosion particles`() = check(ParticleProfileManager, """{"types": {"explosions": false}}""", """{"types": {"packet": false}, "view_distance": 5}""") { listOf(types.packet to false, viewDistance to 5) }

    @Test
    fun `chunk borders, arm and sky biomes`() = check(
        RenderingProfileManager,
        """{"chunk_border": {"enabled": true}, "overlay": {"arm": {"render": false}}, "sky": {"biome_radius": 1}}""",
        """{"overlay": {"pumpkin": false}, "sky": {"hide_lightning_flash": true}}""",
    ) { listOf(overlay.pumpkin to false, sky.hideLightningFlash to true) }

    @Test
    fun `urls of the meta data`() = check(ResourcesProfileManager, """{"source": {"libreblock_meta": ["mine"]}}""", """{"source": {"pixlyzer": ["own"]}}""") { listOf(source.pixlyzer.toList() to listOf("own")) }
}
