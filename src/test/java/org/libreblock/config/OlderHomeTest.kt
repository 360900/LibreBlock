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

package org.libreblock.config

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.github.luben.zstd.ZstdOutputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.assets.util.FileAssetsTypes
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.config.SharedHomeChild.awaitEnd
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.profiles.entity.EntityProfileManager
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.util.json.Jackson
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.div
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

/**
 * The first start with the profiles of an older version, which had no `options.txt`: the settings the player changed stay, all others get the default of today.
 * The files are as the first public release and the version of 2026-12-11 wrote them, after their settings screens were used.
 */
class OlderHomeTest {
    @TempDir
    lateinit var home: Path

    private fun file(kind: String, name: String = "Default") = home / "profiles" / "libreblock" / kind / "$name.json"
    private fun older(version: String, kind: String) = Jackson.MAPPER.readTree(javaClass.getResourceAsStream("/older/$version/$kind.json")) as ObjectNode

    private fun write(kind: String, data: JsonNode, name: String = "Default") = file(kind, name).apply { parent.createDirectories() }.writeBytes(Jackson.MAPPER.writeValueAsBytes(data))

    /** The home of [version], with [changes] to the files of some kinds. */
    private fun home(version: String, vararg changes: Pair<String, ObjectNode.() -> Unit>) {
        for (kind in KINDS) {
            val data = older(version, kind)
            for ((changed, change) in changes) if (changed == kind) data.change()
            write(kind, data)
            (file(kind).parent / "selected").writeText("Default")
        }
    }

    private operator fun ObjectNode.invoke(path: String) = path.split('/').fold(this) { node, name -> node[name] as ObjectNode }

    private fun start(vararg mode: String, name: String = "client") = assertEquals(0, OlderHomeChild.run(home, name, *mode), (home / "$name.log").readText())

    private val options get() = Files.readAllLines(home / GameOptionsManager.FILE).associate { it.substringBefore(':') to it.substringAfter(':') }
    private fun profile(kind: String, name: String = "Default") = Jackson.MAPPER.readTree(file(kind, name).toFile()) as ObjectNode
    private fun value(path: String, name: String = "Default") = profile(path.substringBefore('/'), name).at("/" + path.substringAfter('/'))

    private fun check(expected: Map<String, String>) {
        val options = options
        assertEquals(expected, expected.mapValues { (key, _) -> options[key] })
    }

    private fun lowercase(data: ObjectNode) = Jackson.MAPPER.readTree("${data.without<ObjectNode>("bindings")}".lowercase())

    private fun profiles(vararg expected: Pair<String, String>) = assertEquals(expected.toMap(), expected.associate { (path, _) -> path to value(path).toString() })

    private fun log(name: String = "client") = (home / "$name.log").readText()

    /** Every change was written, and nothing waits any more. */
    private fun checkFinished(vararg logs: String = arrayOf("client")) {
        for (kind in KINDS) assertFalse(profile(kind).has("carry"), kind)
        assertEquals(emptyList<String>(), logs.flatMap { log(it).lines() }.filter { "[WARN]" in it || "[FATAL]" in it || "xception" in it })
        assertEquals(emptyList<String>(), Files.walk(home).use { files -> files.map { it.name }.filter { "corrupt" in it || "newer" in it }.toList() })
    }

    @Test
    fun `every setting of the first release is kept`() {
        home("release")
        icon()
        start()

        check(RELEASE + mapOf(
            // the player changed one of the options of the graphics preset: the others have its values, and it does not win at the next start
            "graphicsPreset" to "\"custom\"", "simulationDistance" to "12", "biomeBlendRadius" to "2", "mipmapLevels" to "4", "cloudRange" to "64", "prioritizeChunkUpdates" to "1",
            "maxFps" to "120", "pauseOnLostFocus" to "true", "controlsProfile" to "Default",
        ))
        assertEquals(0.266, options.getValue("mouseSensitivity").toDouble(), 0.001)
        profiles(
            "rendering/camera/fov" to "92.0", "rendering/camera/fov_effects" to "0.0", "rendering/camera/shaking/walking" to "false", "rendering/camera/shaking/damage_tilt" to "1.0",
            "rendering/light/gamma" to "0.70830727", "rendering/light/fullbright" to "true", "rendering/fog/enabled" to "false", "rendering/biome/blending/radius" to "2",
            "rendering/sky/clouds/flat" to "true", "rendering/sky/clouds/movement" to "false", "rendering/sky/clouds/max_distance" to "120.82812", "rendering/sky/clouds/layers" to "2",
            "block/view_distance" to "6", "block/simulation_distance" to "12", "audio/volume/master" to "0.42954218", "audio/enabled" to "true", "particle/max_amount" to "$PARTICLES",
            "gui/scale" to "3.0", "gui/chat/hidden" to "true", "gui/chat/chat_mode" to "\"COMMANDS_ONLY\"", "gui/chat/chat_colors" to "false", "gui/chat/prompt_links" to "true",
            "gui/hud/wawla/enabled" to "false", "gui/hud/wawla/identifier" to "true", "gui/hud/wawla/limit_reach" to "false", "gui/hud/wawla/block/enabled" to "false",
            "gui/hud/wawla/entity/health" to "false", "gui/hud/wawla/entity/hand" to "true", "eros/general/language" to "\"en_gb\"",
        )
        assertEquals("TesterTwo", value("account/selected").asText())
        assertEquals(listOf("TesterOne", "TesterTwo"), profile("account")["entries"].fieldNames().asSequence().toList())

        val servers = ServerList(home).apply { load() }
        assertEquals(listOf("Zeta Home" to "127.0.0.1:27801", "Alpha" to "127.0.0.1:27899", "Middle" to "localhost:27801"), servers.visible.map { it.name to it.ip })
        assertEquals(listOf(true, false, true), servers.visible.map { it.icon.contentEquals(ICON) })
        checkFinished()

        val options = Files.readAllLines(home / GameOptionsManager.FILE)
        val profiles = KINDS.map(::profile)
        start()
        assertEquals(options, Files.readAllLines(home / GameOptionsManager.FILE))
        assertEquals(profiles, KINDS.map(::profile))
        assertEquals(3, ServerList(home).apply { load() }.size)
    }

    /** The keys the release never offered to change, or whose default is another one today, and those its menu stored in a way nothing understood. */
    @Test
    fun `keys of the first release`() {
        home("release")
        start()
        val bindings = profile("controls")["bindings"]
        fun action(name: String) = bindings["libreblock:$name"]?.get("action")?.toString()
        assertEquals("""{"PRESS":["KEY_Y"]}""", action("open_command_chat"))
        assertEquals("""{"PRESS":["KEY_F7"]}""", action("camera_third_person"))
        assertEquals("""{"MODIFIER":["KEY_LEFT_CONTROL"],"PRESS":["KEY_G"]}""", action("drop_item"))
        assertEquals("""{"MODIFIER":["KEY_F4"],"STICKY":["KEY_U"]}""", action("fullbright"))
        for (name in listOf("open_command", "back", "toggle_hitboxes", "toggle_chunk_borders", "enable_debug_hud", "recalculate_light", "drop_item_stack", "stop_spectating")) assertEquals(null, action(name), name)
    }

    @Test
    fun `an untouched home of the first release gets the defaults of today`() {
        start()
        val fresh = Files.readAllLines(home / GameOptionsManager.FILE).filterNot { it.startsWith("startedCleanly") }
        val profiles = KINDS.associateWith(::profile)
        for (kind in KINDS) (home / "profiles" / "libreblock" / kind).listDirectoryEntries().forEach { it.deleteExisting() }
        (home / GameOptionsManager.FILE).deleteExisting()

        for (kind in KINDS) write(kind, older("untouched", kind))
        start()
        assertEquals(fresh, Files.readAllLines(home / GameOptionsManager.FILE).filterNot { it.startsWith("startedCleanly") })
        for (kind in KINDS - "resources" - "entity") assertEquals(lowercase(profiles.getValue(kind)), lowercase(profile(kind)), kind) // colors were in upper case, and the keys are in the options
        assertFalse(EntityProfileManager.load(FileStorage("Old", EntityProfileManager, file("entity").toFile()), older("untouched", "entity")).features.player.detectSlim)
        checkFinished()
    }

    @Test
    fun `every setting of the version of 11 December is kept`() {
        home("december")
        start()
        check(DECEMBER)
        for (name in listOf("debug_options", "toggle_debug_hud", "toggle_spectator_shader_effects")) assertFalse(profile("controls")["bindings"].has("libreblock:$name"), name)
        checkFinished()
    }

    @Test
    fun `settings that only the files had are converted`() {
        home(
            "release",
            "rendering" to {
                this("camera").put("fov", 150.0).put("dynamic_fov", true)
                this("camera/shaking").put("amplifier", 0.5).put("walking", true)
                this("light").put("gamma", 0.0)
                this("biome/blending").put("radius", 12)
                this("sky/clouds").put("max_distance", 60.0).put("layers", 3).put("enabled", false)
            },
            "block" to { put("view_distance", 12).put("simulation_distance", 3) },
            "gui" to { put("scale", 2.0); this("hud/wawla").put("enabled", true); this("confirmation").put("open_url", false) },
            "controls" to { this("mouse").put("sensitivity", 1.0).put("scroll_sensitivity", 2.0) },
            "resources" to {
                val packs = this("assets").putArray("resource_packs")
                for (path in listOf(home / "resourcepacks" / "Low.zip", home / "elsewhere" / "Other.zip", home / "resourcepacks" / "High.zip")) packs.addObject().put("type", "ZIP").put("path", "$path")
            },
            "eros" to { this("general").put("language", "en_") },
            "session" to { put("main_arm", "LEFT"); this("skin").put("cape", false).put("left_pants", false) },
        )
        start()
        check(mapOf(
            "fov" to "1.0", "fovEffectScale" to "1.0", "damageTiltStrength" to "0.5", "bobView" to "true", "gamma" to "0.5", "biomeBlendRadius" to "7", "renderClouds" to "\"false\"",
            "renderDistance" to "12", "simulationDistance" to "5", "graphicsPreset" to "\"custom\"", "guiScale" to "0", "chatLinksPrompt" to "false", "mouseSensitivity" to "0.5",
            "resourcePacks" to "[\"file/Low.zip\",\"file/High.zip\"]", "lang" to "en_us",
            "mainHand" to "\"left\"", "modelPart_cape" to "false", "modelPart_left_pants_leg" to "false", "modelPart_hat" to "true",
        ))
        assertEquals(0.5, options.getValue("mouseWheelSensitivity").toDouble(), 0.02)
        profiles("rendering/sky/clouds/max_distance" to "200.0", "rendering/sky/clouds/layers" to "1", "gui/hud/wawla/enabled" to "false")
        assertTrue("Other.zip" in log())
    }

    @Test
    fun `a view distance that is the default of today stays the choice of the player`() {
        home("untouched", "block" to { put("view_distance", 12) })
        start()
        check(mapOf("renderDistance" to "12", "graphicsPreset" to "\"custom\""))
        start()
        check(mapOf("renderDistance" to "12", "graphicsPreset" to "\"custom\""))
    }

    @Test
    fun `an end between the profiles and the options loses nothing`() {
        for (mode in listOf(OlderHomeChild.PROFILES_ONLY, OlderHomeChild.OPTIONS_ONLY)) {
            home("release")
            start(mode)
            assertEquals(mode == OlderHomeChild.OPTIONS_ONLY, (home / GameOptionsManager.FILE).exists(), log())
            start()
            check(RELEASE)
            profiles("block/view_distance" to "6", "rendering/fog/enabled" to "false", "gui/scale" to "3.0")
            assertEquals(3, ServerList(home).apply { load() }.size)
            checkFinished()
            (home / GameOptionsManager.FILE).deleteExisting()
            (home / ServerList.FILE).deleteExisting()
        }
    }

    /** That is how a player starts over, and the profiles hold the values of the file. */
    @Test
    fun `without its options file a home of today starts with the defaults`() {
        home("release")
        start()
        (home / GameOptionsManager.FILE).deleteExisting()
        start()
        check(mapOf("fov" to "0.0", "renderDistance" to "16", "graphicsPreset" to "\"fancy\"", "guiScale" to "0", "soundCategory_master" to "1.0"))
        profiles("rendering/camera/fov" to "70.0", "gui/scale" to "0.0")
        assertEquals(3, ServerList(home).apply { load() }.size)
    }

    @Test
    fun `profiles that are not selected keep their settings for later`() {
        home("release")
        write("rendering", older("release", "rendering").apply { this("camera").put("fov", 100.0) }, "Second")
        write("block", older("release", "block").put("view_distance", 9), "Second")
        write("block", older("release", "block").put("view_distance", 10), "Untouched")
        write("controls", older("release", "controls").apply { this("bindings/libreblock:move_forward").putObject("action").putArray("CHANGE").add("KEY_O") }, "Second")
        write("gui", older("release", "gui").put("scale", 1.0), "Second")
        start()
        check(RELEASE)
        for ((kind, expected) in listOf(
            "rendering" to mapOf("fov" to "0.75", "bobView" to "false"), "block" to mapOf("renderDistance" to "9", "simulationDistance" to "12"),
            "controls" to mapOf("key_key.forward" to "key.keyboard.o", "key_key.command" to "key.keyboard.y"), "gui" to mapOf("guiScale" to "1", "chatVisibility" to "1"),
        )) {
            start(OlderHomeChild.SELECT, kind, "Second")
            check(expected)
        }
        assertEquals("6", value("block/view_distance").toString())
        start(OlderHomeChild.SELECT, "block", "Untouched")
        check(mapOf("renderDistance" to "12"))
        start(OlderHomeChild.SELECT, "block", "Second")
        check(mapOf("fov" to "0.75", "renderDistance" to "9", "guiScale" to "1", "key_key.forward" to "key.keyboard.o"))
    }

    @Test
    fun `two clients that start at the same time on an older home lose nothing`() {
        home("release")
        icon()
        val clients = listOf(OlderHomeChild.start(home, "a", OlderHomeChild.WAIT), OlderHomeChild.start(home, "b", OlderHomeChild.WAIT))
        try {
            while (listOf("a", "b").any { !SharedHomeChild.said(home, it, "ready") } && clients.all { it.isAlive }) Thread.sleep(5)
            Files.createFile(home / SharedHomeChild.START)
            for (client in clients) assertEquals(0, client.awaitEnd(), log("a") + log("b"))
        } finally {
            for (client in clients) client.destroyForcibly()
        }
        check(RELEASE)
        profiles("block/view_distance" to "6", "rendering/fog/enabled" to "false", "rendering/camera/fov" to "92.0", "gui/chat/hidden" to "true")
        assertEquals(listOf("Zeta Home", "Alpha", "Middle"), ServerList(home).apply { load() }.visible.map { it.name })
        checkFinished("a", "b")
    }

    @Test
    fun `a change made by the first client stays when a second one started on the older home too`() {
        home("release")
        val late = OlderHomeChild.start(home, "late", OlderHomeChild.WAIT)
        try {
            while (!SharedHomeChild.said(home, "late", "ready") && late.isAlive) Thread.sleep(5)
            start(OlderHomeChild.FOV, "80")
            Files.createFile(home / SharedHomeChild.START)
            assertEquals(0, late.awaitEnd(), log("late"))
        } finally {
            late.destroyForcibly()
        }
        check(RELEASE + ("fov" to "0.25"))
        profiles("rendering/camera/fov" to "80.0", "rendering/fog/enabled" to "false")
    }

    @Test
    fun `servers join the present list and removed ones do not come back`() {
        home("release")
        ServerList(home).apply { add(ServerData("Mine", "example.org"), false); add(ServerData("Known", "127.0.0.1:27899"), false); save() }
        start()
        val servers = ServerList(home).apply { load() }
        assertEquals(listOf("Mine", "Known", "Zeta Home", "Middle"), servers.visible.map { it.name })
        servers.remove(servers[2])
        servers.save()
        start()
        assertEquals(listOf("Mine", "Known", "Middle"), ServerList(home).apply { load() }.visible.map { it.name })
    }

    @Test
    fun `the account profile of the old launcher is selected`() {
        home("release", "eros" to { this("general").put("account_profile", "Second") })
        write("account", older("release", "account").put("selected", "TesterOne"), "Second")
        start()
        assertEquals("Second", (home / "profiles" / "libreblock" / "account" / "selected").readText())
        assertEquals("TesterOne", value("account/selected", "Second").asText())
        assertEquals("TesterTwo", value("account/selected").asText())
        checkFinished()
    }

    /** Puts the icon of the servers into the assets as the release stored it. */
    private fun icon() {
        val hash = MessageDigest.getInstance("SHA-256").digest(ICON).joinToString("") { "%02x".format(it) }
        val file = home / "assets" / FileAssetsTypes.FAVICON / hash.substring(0, 2) / hash
        file.parent.createDirectories()
        ZstdOutputStream(Files.newOutputStream(file)).use { it.write(ICON) }
        val eros = profile("eros")
        for (entry in eros["server"]["entries"]) if (entry.has("favicon_hash")) (entry as ObjectNode).put("favicon_hash", hash)
        write("eros", eros)
    }

    private companion object {
        val KINDS = listOf("account", "audio", "block", "controls", "entity", "eros", "gui", "other", "particle", "rendering", "resources", "session")

        val ICON = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB).apply { setRGB(3, 5, 0x336699) }, "png", it) }.toByteArray()
        val PARTICLES = ParticleProfile().maxAmount

        /** What the screens of the release were set to. */
        val RELEASE = mapOf(
            "fov" to "0.55", "soundCategory_master" to "0.42954218", "renderDistance" to "6", "gamma" to "0.70830727", "bobView" to "false", "fovEffectScale" to "0.0",
            "guiScale" to "3", "renderClouds" to "\"fast\"", "chatVisibility" to "1", "chatColors" to "false", "lang" to "en_gb",
            "key_key.forward" to "key.keyboard.i", "key_key.command" to "key.keyboard.y", "key_key.togglePerspective" to "key.keyboard.f7", "key_key.drop" to "key.keyboard.g", "key_key.inventory" to "key.keyboard.b",
        )

        /** What the screens of the version of 2026-12-11 were set to. */
        val DECEMBER = mapOf(
            "fov" to "0.325", "soundCategory_master" to "0.56732893", "soundCategory_music" to "0.7370892", "soundCategory_ui" to "0.69014084", "musicFrequency" to "\"FREQUENT\"",
            "gamma" to "0.7370892", "biomeBlendRadius" to "4", "renderDistance" to "7", "simulationDistance" to "12", "renderClouds" to "\"false\"", "graphicsPreset" to "\"custom\"",
            "resourcePacks" to "[\"vanilla\",\"file/Middle\",\"file/Bottom\"]", "guiScale" to "0", "forceUnicodeFont" to "false", "lang" to "en_nz",
            "chatVisibility" to "1", "chatColors" to "false", "hideMatchedNames" to "false", "reducedDebugInfo" to "true",
            "showSubtitles" to "true", "highContrastBlockOutline" to "true", "darkMojangStudiosBackground" to "true", "narratorHotkey" to "true", "notificationDisplayTime" to "3.0",
            "damageTiltStrength" to "0.7370892", "screenEffectScale" to "0.5492958", "glintSpeed" to "0.7370892", "glintStrength" to "0.5492958", "hideLightningFlashes" to "true",
            "toggleCrouch" to "true", "toggleSprint" to "true", "toggleAttack" to "false", "toggleUse" to "false", "invertXMouse" to "false", "invertYMouse" to "true", "discrete_mouse_scroll" to "true",
            "key_key.jump" to "key.keyboard.j", "key_key.inventory" to "key.keyboard.r", "key_key.forward" to "key.keyboard.w", "skipMultiplayerWarning" to "true", "joinedFirstServer" to "true",
        )
    }
}
