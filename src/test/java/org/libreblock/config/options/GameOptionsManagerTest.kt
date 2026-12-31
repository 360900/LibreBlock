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

package org.libreblock.config.options

import com.fasterxml.jackson.databind.node.ObjectNode
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.assets.pack.PackOptions
import org.libreblock.assets.pack.PackRepository
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfileManager
import org.libreblock.config.profile.profiles.entity.EntityProfile
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.tutorial.Tutorial
import org.libreblock.data.world.audio.MusicFrequencies
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.json.Jackson
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.util.*

/** The video options of ui/options-video drive the profile values the renderer reads. */
class GameOptionsManagerTest {
    private val previous = GameOptionsManager.options
    private val profiles = SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
        rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    )

    private fun attach(vararg lines: String) = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).also {
        it.load(listOf("version:5136", *lines))
        GameOptionsManager.attach(profiles, it)
    }

    @Test
    fun `chat dimensions floor before converting to float pixels`() {
        val options = attach("chatWidth:0.499999999", "chatHeightFocused:0.499999999", "chatHeightUnfocused:0.437499999")
        val chat = profiles.gui.chat
        assertEquals(179.0f, chat.width)
        assertEquals(99.0f, chat.height)
        assertEquals(89.0f, chat.unfocusedHeight)

        options.chatWidth.set(0.5)
        options.chatHeightFocused.set(0.5)
        options.chatHeightUnfocused.set(0.4375)
        assertEquals(180.0f, chat.width)
        assertEquals(100.0f, chat.height)
        assertEquals(90.0f, chat.unfocusedHeight)
    }

    @Test
    fun `chat width from an existing profile keeps its pixels when reapplied`() {
        val options = attach()
        val chat = profiles.gui.chat
        for (pixels in listOf(193.0f, 211.0f, 228.0f, 246.0f)) {
            chat.width = pixels
            GameOptionsManager.attach(profiles, options)
            assertEquals(pixels, chat.width)
        }
    }

    @Test
    fun `aborting the options read leaves the active key lookup alone`() {
        val enabled = GameOptionsManager.enabled
        try {
            GameOptionsManager.enabled = true
            val options = attach("key_key.forward:key.keyboard.d", "key_key.jump:key.keyboard")
            val forward = OptionKeys.BINDINGS.getValue("key.forward")
            val binding = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_W))
            assertFalse(GameOptionsManager.syncKey(forward, binding))
            assertEquals("key.keyboard.w", OptionKeys.name(binding))
            assertEquals("key.keyboard.d", options.keys.getValue("key.forward").value)

            assertTrue(options.load(listOf("version:5136", "key_key.forward:key.keyboardX7")))
            assertTrue(GameOptionsManager.syncKey(forward, binding))
            assertEquals("key.keyboard.d", OptionKeys.name(binding))
        } finally {
            GameOptionsManager.enabled = enabled
        }
    }

    @Test
    fun `a key loaded before an aborted options read is shown as the active lookup had it before registration`() {
        val enabled = GameOptionsManager.enabled
        try {
            GameOptionsManager.enabled = true
            attach("key_key.forward:key.keyboard.d", "key_key.jump:key.keyboard")
            assertEquals("key.keyboard.w", GameOptionsManager.key("key.forward", profiles.controls, registered = false))
        } finally {
            GameOptionsManager.enabled = enabled
        }
    }

    private fun withHome(dir: Path, test: (Path) -> Unit) {
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            test(dir.resolve(GameOptionsManager.FILE))
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    private fun rebound(key: KeyCodes) = newProfiles().apply { controls.bindings[FORWARD] = KeyBinding(KeyActions.CHANGE to setOf(key)) }

    @Test
    fun `another controls profile selected at start keeps its keys`(@TempDir dir: Path) = withHome(dir) { file ->
        Files.writeString(file, "version:5136\nkey_key.forward:key.keyboard.w\n")
        for (key in listOf(KeyCodes.KEY_W, KeyCodes.KEY_R)) {
            val profiles = rebound(key)
            GameOptionsManager.boot(profiles)
            val binding = profiles.controls.bindings[FORWARD]!!
            assertFalse(GameOptionsManager.syncKey(FORWARD, binding))
            assertEquals(setOf(key), binding.action[KeyActions.CHANGE])
            GameOptionsManager.finishStartup()
        }
        assertTrue("key_key.forward:key.keyboard.r" in Files.readAllLines(file))
    }

    private fun stored(name: String, dir: Path, key: KeyCodes) = rebound(key).apply {
        controls.storage = FlushStorage(name, dir)
        ControlsProfileManager.profiles[name] = controls
    }

    private fun start(profiles: SelectedProfiles): String {
        GameOptionsManager.boot(profiles)
        val binding = profiles.controls.bindings[FORWARD]!!
        GameOptionsManager.syncKey(FORWARD, binding)
        GameOptionsManager.finishStartup()
        return OptionKeys.name(binding)
    }

    private fun withControls(dir: Path, test: (Path) -> Unit) = withHome(dir) {
        try {
            test(it)
        } finally {
            for (name in listOf("A", "B")) ControlsProfileManager.profiles.remove(name)
        }
    }

    @Test
    fun `each controls profile keeps the keys rebound with it`(@TempDir dir: Path) = withControls(dir) { file ->
        val a = stored("A", dir, KeyCodes.KEY_R)
        val b = stored("B", dir, KeyCodes.KEY_T)
        assertEquals("key.keyboard.r", start(a))
        // a binding no session registered yet has only its line
        GameOptionsManager.options.setBinding("key.jump", "key.keyboard.j")

        assertEquals("key.keyboard.t", start(b))
        assertTrue("key_key.forward:key.keyboard.t" in Files.readAllLines(file))
        GameOptionsManager.options.setBinding("key.jump", "key.keyboard.k")

        assertEquals("key.keyboard.r", start(a))
        assertTrue(Files.readAllLines(file).containsAll(listOf("key_key.forward:key.keyboard.r", "key_key.jump:key.keyboard.j")))
        assertEquals("key.keyboard.t", start(b))
        assertTrue(Files.readAllLines(file).containsAll(listOf("key_key.forward:key.keyboard.t", "key_key.jump:key.keyboard.k")))
    }

    @Test
    fun `keys of a file without an owner win over those of the only profile`(@TempDir dir: Path) = withControls(dir) { file ->
        val a = stored("A", dir, KeyCodes.KEY_R)
        Files.writeString(file, "version:5136\nkey_key.forward:key.keyboard.y\n")
        assertEquals("key.keyboard.y", start(a))
        assertTrue(Files.readAllLines(file).containsAll(listOf("key_key.forward:key.keyboard.y", "controlsProfile:A")))
    }

    @Test
    fun `kept keys stay in the profile while the file can not be written`(@TempDir dir: Path) = withControls(dir) { file ->
        val a = stored("A", dir, KeyCodes.KEY_R)
        val b = stored("B", dir, KeyCodes.KEY_T)
        start(a)
        start(b)
        assertEquals("key.keyboard.r", a.controls.keys["key.forward"])
        Files.delete(file)
        Files.createDirectory(file)
        GameOptionsManager.useKeys(a.controls)
        assertEquals("key.keyboard.r", a.controls.keys["key.forward"])
    }

    @Test
    fun `another controls profile selected in the game takes the key lines over at once`(@TempDir dir: Path) = withControls(dir) { file ->
        val a = stored("A", dir, KeyCodes.KEY_R)
        val b = stored("B", dir, KeyCodes.KEY_T)
        start(a)
        GameOptionsManager.useKeys(b.controls)
        assertTrue("key_key.forward:key.keyboard.t" in Files.readAllLines(file))
        // the bindings of the old profile stay live until the restart
        assertFalse(GameOptionsManager.syncKey(FORWARD, a.controls.bindings[FORWARD]!!, a.controls))
        assertEquals("key.keyboard.r", OptionKeys.name(a.controls.bindings[FORWARD]!!))

        val json = Jackson.MAPPER.valueToTree<ObjectNode>(a.controls).put("version", ControlsProfileManager.latestVersion)
        val reloaded = ControlsProfileManager.load(FileStorage("A", ControlsProfileManager, dir.resolve("A.json").toFile()), json)
        assertEquals("key.keyboard.r", reloaded.keys["key.forward"])

        GameOptionsManager.useKeys(a.controls)
        assertTrue("key_key.forward:key.keyboard.r" in Files.readAllLines(file))
    }

    @Test
    fun `a key edited in the options file reaches the profile that wrote it`(@TempDir dir: Path) = withControls(dir) { file ->
        val a = stored("A", dir, KeyCodes.KEY_R)
        start(a)
        Files.writeString(file, Files.readString(file).replace("key.forward:key.keyboard.r", "key.forward:key.keyboard.y"))
        assertEquals("key.keyboard.y", start(a))
    }

    @Test
    fun `options behind a bad line keep the values of the profile and their lines`(@TempDir dir: Path) = withHome(dir) { file ->
        val original = listOf("version:5136", "graphicsPreset:\"custom\"", "gamma:[1", "autoJump:true", "sprintWindow:3", "lang:de_de", "key_key.forward:key.keyboard.y", "startedCleanly:true")
        Files.write(file, original)
        val profiles = rebound(KeyCodes.KEY_R).apply { eros.general.language = "de_de"; controls.sprintWindow = 3 }
        GameOptionsManager.boot(profiles)
        GameOptionsManager.syncKey(FORWARD, profiles.controls.bindings[FORWARD]!!)
        GameOptionsManager.afterWindow()
        GameOptionsManager.finishStartup()
        GameOptionsManager.save()
        assertEquals("de_de", profiles.eros.general.language)
        assertEquals(3, profiles.controls.sprintWindow)
        assertEquals(original, Files.readAllLines(file))

        profiles.controls.sprintWindow = 4
        GameOptionsManager.save()
        val saved = Files.readAllLines(file)
        assertTrue(saved.containsAll(listOf("gamma:0.5", "autoJump:true", "lang:de_de", "key_key.forward:key.keyboard.y", "sprintWindow:4")), saved.toString())
    }

    @Test
    fun `a load that aborts after a rebound key keeps the key of the profile`(@TempDir dir: Path) = withHome(dir) { file ->
        for (version in listOf(5136, 6000)) {
            Files.writeString(file, "version:$version\nkey_key.forward:key.keyboard.r\nkey_key.jump:key.keyboard\n")
            repeat(2) {
                val profiles = rebound(KeyCodes.KEY_R)
                GameOptionsManager.boot(profiles)
                val binding = profiles.controls.bindings[FORWARD]!!
                assertFalse(GameOptionsManager.syncKey(FORWARD, binding))
                assertEquals(setOf(KeyCodes.KEY_R), binding.action[KeyActions.CHANGE])
                GameOptionsManager.finishStartup()
                assertTrue("key_key.forward:key.keyboard.r" in Files.readAllLines(file))
            }
        }
    }

    @Test
    fun `a key changed by a profile reload reaches its line`(@TempDir dir: Path) = withHome(dir) { file ->
        Files.writeString(file, "version:5136\nkey_key.forward:key.keyboard.w\n")
        val controls = rebound(KeyCodes.KEY_W).also { GameOptionsManager.boot(it) }.controls
        GameOptionsManager.reloaded(controls) { controls.bindings[FORWARD] = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_R)) }
        assertFalse(GameOptionsManager.syncKey(FORWARD, controls.bindings[FORWARD]!!))
        assertTrue("key_key.forward:key.keyboard.r" in Files.readAllLines(file))
    }

    @Test
    fun `a key changed by a profile reload wins over a rebound line`(@TempDir dir: Path) = withHome(dir) { file ->
        Files.writeString(file, "version:5136\nkey_key.forward:key.keyboard.g\nkey_key.back:key.keyboard.h\n")
        val controls = rebound(KeyCodes.KEY_G).also { GameOptionsManager.boot(it) }.controls
        GameOptionsManager.reloaded(controls) { controls.bindings[FORWARD] = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_R)) }
        assertFalse(GameOptionsManager.syncKey(FORWARD, controls.bindings[FORWARD]!!))
        assertEquals(setOf(KeyCodes.KEY_R), controls.bindings[FORWARD]!!.action[KeyActions.CHANGE])
        val lines = Files.readAllLines(file)
        assertTrue("key_key.forward:key.keyboard.r" in lines)
        assertTrue("key_key.back:key.keyboard.h" in lines)
    }

    @Test
    fun `a key changed in the file of an unused profile is its key once it is used`(@TempDir dir: Path) = withControls(dir) { file ->
        Files.writeString(file, "version:5136\nkey_key.forward:key.keyboard.w\n")
        val first = stored("A", dir, KeyCodes.KEY_W)
        val second = stored("B", dir, KeyCodes.KEY_G)
        start(first)
        second.controls.keys["key.forward"] = "key.keyboard.g"
        GameOptionsManager.reloaded(second.controls) { second.controls.bindings[FORWARD] = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_R)) }
        assertEquals("key.keyboard.w", GameOptionsManager.options.keys.getValue("key.forward").value)
        GameOptionsManager.useKeys(second.controls)
        assertEquals("key.keyboard.r", GameOptionsManager.options.keys.getValue("key.forward").value)
    }

    @Test
    fun `values changed by a profile reload reach their lines`(@TempDir dir: Path) = withHome(dir) { file ->
        Files.writeString(file, "version:5136\nmouseSensitivity:0.25\nautoJump:false\nfov:0.0\nchatOpacity:0.5\nsoundCategory_music:0.5\nsprintWindow:3\ngraphicsPreset:\"fancy\"\n")
        val profiles = newProfiles()
        var informed = 0
        GameOptionsManager.boot(profiles) { informed++ }
        try {
            GameOptionsManager.reloaded(profiles.controls) { profiles.controls.mouse.sensitivity = 0.75; profiles.controls.sprintWindow = 5 }
            GameOptionsManager.reloaded(profiles.gui) { profiles.gui.chat.opacity = 0.7f }
            GameOptionsManager.reloaded(profiles.audio) { profiles.audio.volume.music = 0.1f }
            GameOptionsManager.reloaded(profiles.rendering) { profiles.rendering.camera.fov = 90.0f; profiles.rendering.sky.clouds.range = 64 }
            GameOptionsManager.reloaded(profiles.eros) { profiles.eros.server.list.lastServer = "example.org" }
            GameOptionsManager.reloaded(profiles.resources) { profiles.resources.assets.selectedPacks += "file/a.zip" }
            assertEquals(0, informed, "nothing the server hears of")
            val lines = Files.readAllLines(file)
            assertTrue(lines.containsAll(listOf("mouseSensitivity:0.75", "sprintWindow:5", "chatOpacity:0.7", "soundCategory_music:0.1", "fov:0.5", "cloudRange:64", "graphicsPreset:\"custom\"", "lastServer:example.org")), lines.toString())
            assertTrue("file/a.zip" in lines.single { it.startsWith("resourcePacks:") })

            val next = newProfiles()
            GameOptionsManager.boot(next)
            assertEquals(0.75, next.controls.mouse.sensitivity)
            assertEquals(0.1f, next.audio.volume.music)
            assertEquals(90.0f, next.rendering.camera.fov)
            assertEquals(listOf("file/a.zip"), next.resources.assets.selectedPacks.toList())
        } finally {
            GameOptionsManager.boot(newProfiles())
        }
    }

    @Test
    fun `a profile reload that changes several cycle options saves once`(@TempDir dir: Path) = withHome(dir) { file ->
        val profiles = newProfiles()
        var informed = 0
        GameOptionsManager.boot(profiles) { informed++ }
        try {
            GameOptionsManager.reloaded(profiles.controls) { profiles.controls.autoJump = true; profiles.controls.mouse.invertX = true; profiles.controls.mouse.sensitivity = 0.1 }
            assertEquals(1, informed)
            assertTrue(Files.readAllLines(file).containsAll(listOf("autoJump:true", "invertXMouse:true", "mouseSensitivity:0.1")))
        } finally {
            GameOptionsManager.boot(newProfiles())
        }
    }

    @Test
    fun `a profile reload without an option leaves the file alone`(@TempDir dir: Path) = withHome(dir) { file ->
        val profiles = newProfiles()
        GameOptionsManager.boot(profiles)
        GameOptionsManager.finishStartup()
        Files.writeString(file, "untouched:1\n")
        GameOptionsManager.reloaded(profiles.rendering) { profiles.rendering.overlay.pumpkin = false }
        GameOptionsManager.reloaded(profiles.controls) { profiles.controls.mouse.sensitivity = 0.5 }
        assertEquals("untouched:1\n", Files.readString(file))
    }

    @Test
    fun `a float profile value reaches the option as its decimal`() {
        val options = attach("soundCategory_music:0.7")
        assertEquals(0.7f, profiles.audio.volume.music)
        assertEquals(0.7, options.sounds.getValue("music").value)
        profiles.audio.volume.master = 0.7f
        assertEquals(0.7, options.sounds.getValue("master").value)
        assertTrue("soundCategory_master:0.7" in options.lines())
    }

    @Test
    fun `the zoom key is saved to the options file and read back`(@TempDir dir: Path) {
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        val file = dir.resolve(GameOptionsManager.FILE)
        val zoom = libreblock("zoom")
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            GameOptionsManager.boot(newProfiles())
            assertTrue("key_key.zoom:key.keyboard.c" in Files.readAllLines(file))
            GameOptionsManager.options.setBinding("key.zoom", "key.keyboard.z")
            GameOptionsManager.save()
            assertTrue("key_key.zoom:key.keyboard.z" in Files.readAllLines(file))

            GameOptionsManager.boot(newProfiles())
            assertEquals("key.keyboard.z", GameOptionsManager.options.keys.getValue("key.zoom").value)
            val binding = KeyBinding(KeyActions.CHANGE to setOf(KeyCodes.KEY_C))
            assertTrue(GameOptionsManager.syncKey(zoom, binding))
            assertEquals(setOf(KeyCodes.KEY_Z), binding.action[KeyActions.CHANGE])
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    @AfterEach
    fun restore() = GameOptionsManager.attach(SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
        rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    ), previous)

    private class FlushStorage(override val name: String, private val directory: Path) : ProfileStorage {
        override val url: URI? = null
        val path: Path = directory.resolve("$name.json")
        private var dirty = false
        private var snapshot: () -> String = { "" }
        var invalidations = 0
            private set

        fun bind(snapshot: () -> String) {
            this.snapshot = snapshot
        }

        override fun invalidate() {
            invalidations++
            dirty = true
        }

        fun write() {
            dirty = false
            Files.createDirectories(directory)
            Files.writeString(path, snapshot())
        }

        fun flush() {
            if (!dirty) return
            write()
        }

        fun reset() {
            dirty = false
            invalidations = 0
        }

        fun read() = Files.readString(path)
    }

    private fun snapshot(profiles: SelectedProfiles): String {
        val assets = profiles.resources.assets
        val chat = profiles.gui.chat
        val server = profiles.eros.server.list
        val audio = profiles.audio
        return listOf(
            "fov=${profiles.rendering.camera.fov}",
            "viewDistance=${profiles.block.viewDistance}",
            "simulationDistance=${profiles.block.simulationDistance}",
            "cutoutLeaves=${profiles.block.rendering.cutoutLeaves}",
            "chunkUpdatePriority=${profiles.rendering.performance.chunkUpdatePriority}",
            "menuBackgroundBlur=${profiles.gui.menuBackgroundBlur}",
            "autoJump=${profiles.controls.autoJump}",
            "lang=${profiles.eros.general.language}",
            "lastServer=${server.lastServer}",
            "hideServerAddress=${server.hideServerAddress}",
            "skipMultiplayerWarning=${server.skipMultiplayerWarning}",
            "allowServerListing=${profiles.session.playerListing}",
            "onlyShowSecureChat=${chat.onlyShowSecureChat}",
            "saveChatDrafts=${chat.saveDrafts}",
            "chatWidth=${chat.width}",
            "selectedPacks=${assets.selectedPacks}",
            "incompatiblePacks=${assets.incompatiblePacks}",
            "highContrast=${assets.highContrast}",
            "device=${audio.device}",
            "directional=${audio.directional}",
            "musicFrequency=${audio.musicFrequency}",
            "master=${audio.volume.master}",
        ).joinToString("\n", postfix = "\n")
    }

    private fun storageBackedProfiles(dir: Path, configure: (SelectedProfiles) -> Unit = {}): Pair<SelectedProfiles, List<FlushStorage>> {
        val profiles = SelectedProfiles(
            eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
            rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
        )
        val root = dir.resolve("profiles")
        val storages = listOf<Pair<String, Profile>>(
            "eros" to profiles.eros,
            "account" to profiles.account,
            "particle" to profiles.particle,
            "audio" to profiles.audio,
            "entity" to profiles.entity,
            "resources" to profiles.resources,
            "rendering" to profiles.rendering,
            "block" to profiles.block,
            "session" to profiles.session,
            "gui" to profiles.gui,
            "controls" to profiles.controls,
            "other" to profiles.other,
        ).map { (name, profile) ->
            val storage = FlushStorage(name, root)
            profile.storage = storage
            storage.bind { snapshot(profiles) }
            storage
        }
        configure(profiles)
        storages.forEach { it.write() }
        storages.forEach { it.reset() }
        return profiles to storages
    }

    private fun nondefaultProfiles(profiles: SelectedProfiles) {
        profiles.rendering.camera.fov = 95.5f
        profiles.block.viewDistance = 7
        profiles.block.simulationDistance = 9
        profiles.block.rendering.cutoutLeaves = false
        profiles.rendering.performance.chunkUpdatePriority = 2
        profiles.gui.menuBackgroundBlur = 3
        profiles.controls.autoJump = true
        profiles.eros.general.language = "de_de"
        profiles.eros.server.list.lastServer = "play.example.org:25570"
        profiles.eros.server.list.hideServerAddress = true
        profiles.eros.server.list.skipMultiplayerWarning = true
        profiles.session.playerListing = false
        profiles.gui.chat.onlyShowSecureChat = true
        profiles.gui.chat.saveDrafts = true
        profiles.gui.chat.width = 320.5f
        profiles.resources.assets.selectedPacks += listOf("file/a.zip", "high_contrast")
        profiles.resources.assets.incompatiblePacks += "file/a.zip"
        profiles.resources.assets.highContrast = true
        profiles.audio.device = "OpenAL Soft on Speakers"
        profiles.audio.directional = true
        profiles.audio.musicFrequency = MusicFrequencies.CONSTANT
        profiles.audio.volume.master = 0.4f
    }

    private fun assertStorageUntouched(storages: List<FlushStorage>, baseline: Map<String, String>) {
        for (storage in storages) {
            assertEquals(0, storage.invalidations, "unexpected profile invalidation: ${storage.name}")
            storage.flush()
            assertEquals(baseline[storage.name], storage.read(), "unexpected profile write: ${storage.name}")
        }
    }

    private fun assertNondefaults(profiles: SelectedProfiles, options: GameOptions) {
        assertEquals(95.5f, profiles.rendering.camera.fov)
        assertEquals(95, options.fov.value)
        assertEquals(7, profiles.block.viewDistance)
        assertEquals(7, options.renderDistance.value)
        assertEquals(9, profiles.block.simulationDistance)
        assertEquals(9, options.simulationDistance.value)
        assertFalse(profiles.block.rendering.cutoutLeaves)
        assertEquals(2, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(3, profiles.gui.menuBackgroundBlur)
        assertTrue(profiles.controls.autoJump)
        assertTrue(options.autoJump.value)
        assertEquals("de_de", profiles.eros.general.language)
        assertEquals("de_de", options.lang.value)
        assertEquals("play.example.org:25570", profiles.eros.server.list.lastServer)
        assertEquals("play.example.org:25570", options.lastServer.value)
        assertTrue(profiles.eros.server.list.hideServerAddress)
        assertTrue(options.hideServerAddress.value)
        assertTrue(profiles.eros.server.list.skipMultiplayerWarning)
        assertTrue(options.skipMultiplayerWarning.value)
        assertFalse(profiles.session.playerListing)
        assertFalse(options.allowServerListing.value)
        assertTrue(profiles.gui.chat.onlyShowSecureChat)
        assertTrue(options.onlyShowSecureChat.value)
        assertTrue(profiles.gui.chat.saveDrafts)
        assertTrue(options.saveChatDrafts.value)
        assertEquals(320.5f, profiles.gui.chat.width)
        assertEquals(listOf("file/a.zip", "high_contrast"), profiles.resources.assets.selectedPacks)
        assertEquals(listOf("file/a.zip", "high_contrast"), options.resourcePacks.value)
        assertEquals(listOf("file/a.zip"), profiles.resources.assets.incompatiblePacks)
        assertEquals(listOf("file/a.zip"), options.incompatibleResourcePacks.value)
        assertTrue(profiles.resources.assets.highContrast)
        assertTrue(options.highContrast.value)
        assertEquals("OpenAL Soft on Speakers", profiles.audio.device)
        assertEquals("OpenAL Soft on Speakers", options.soundDevice.value)
        assertTrue(profiles.audio.directional)
        assertTrue(options.directionalAudio.value)
        assertEquals(MusicFrequencies.CONSTANT, profiles.audio.musicFrequency)
        assertEquals("CONSTANT", options.musicFrequency.value)
        assertEquals(0.4f, profiles.audio.volume.master)
        assertEquals(0.4, options.sounds["master"]!!.value, 1e-6)
    }

    @Test
    fun `a failed startup read preserves storage backed profiles through startup window completion and flush`(@TempDir dir: Path) {
        val (profiles, storages) = storageBackedProfiles(dir) { nondefaultProfiles(it) }
        val baseline = storages.associate { it.name to it.read() }
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        val file = Files.createDirectory(dir.resolve(GameOptionsManager.FILE))
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            GameOptionsManager.boot(profiles)
            val options = GameOptionsManager.options
            assertTrue(options.fileReadFailed)
            assertFalse(options.startedCleanly.value)
            assertNondefaults(profiles, options)
            assertStorageUntouched(storages, baseline)

            GameOptionsManager.afterWindow()
            assertNondefaults(profiles, options)
            assertFalse(profiles.block.rendering.cutoutLeaves)
            assertStorageUntouched(storages, baseline)
            assertTrue(Files.isDirectory(file))

            GameOptionsManager.finishStartup()
            assertTrue(options.startedCleanly.value)
            assertNondefaults(profiles, options)
            assertStorageUntouched(storages, baseline)
            assertTrue(Files.isDirectory(file))

            GameOptionsManager.save()
            assertStorageUntouched(storages, baseline)
            assertTrue(Files.isDirectory(file))

            // A later explicit change still reaches the profile and its storage, but never the unreadable options file.
            profiles.controls.autoJump = false
            assertFalse(options.autoJump.value)
            storages.forEach { it.flush() }
            val controls = storages.first { it.name == "controls" }
            assertTrue("autoJump=false" in controls.read())
            assertTrue(Files.isDirectory(file))
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    @Test
    fun `a newer options file keeps its version and unknown lines through startup and saves`(@TempDir dir: Path) {
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        val original = "version:6000\r\ngraphicsMode:0\r\nfov:0.5\r\nno colon\r\n\r\nfutureOption:keep:this"
        val file = dir.resolve(GameOptionsManager.FILE)
        Files.writeString(file, original)
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            val profiles = newProfiles()
            GameOptionsManager.boot(profiles)
            val options = GameOptionsManager.options
            assertEquals(90f, profiles.rendering.camera.fov)
            assertEquals(GameOptions.FANCY, options.graphicsPreset.value)
            assertFalse(options.startedCleanly.value)
            assertEquals("$original\r\nstartedCleanly:false\r\n", Files.readString(file))

            GameOptionsManager.afterWindow()
            assertTrue(options.load(listOf("version:${GameOptions.DATA_VERSION}")))
            GameOptionsManager.finishStartup()
            assertTrue(options.startedCleanly.value)
            assertEquals("$original\r\nstartedCleanly:true\r\n", Files.readString(file))

            profiles.rendering.camera.fov = 80f
            assertEquals(80, options.fov.value)
            assertEquals("$original\r\nstartedCleanly:true\r\n", Files.readString(file))

            GameOptionsManager.save()
            val saved = Files.readAllLines(file)
            assertEquals(listOf("version:6000", "graphicsMode:0", "fov:0.25", "no colon", "", "futureOption:keep:this", "startedCleanly:true"), saved.take(7))
            assertEquals(options.lines().drop(1).toSet(), saved.drop(6).toSet() + "fov:0.25")
            assertEquals(saved.filter { ':' in it }.size, saved.filter { ':' in it }.map { it.substringBefore(':') }.toSet().size)

            GameOptionsManager.save()
            assertEquals(saved, Files.readAllLines(file))
            val restarted = newProfiles()
            GameOptionsManager.boot(restarted)
            assertEquals(80f, restarted.rendering.camera.fov)
            assertEquals(saved.map { if (it == "startedCleanly:true") "startedCleanly:false" else it }, Files.readAllLines(file))
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    @Test
    fun `a tutorial step keeps the unknown lines of a newer options file`(@TempDir dir: Path) = withHome(dir) { file ->
        Files.writeString(file, "version:6000\nfutureOption:keep:this\ntutorialStep:movement\nautoJump:true\nlaterOption:[1,2]\n")
        GameOptionsManager.boot(newProfiles())
        GameOptionsManager.finishStartup()
        try {
            Tutorial.instance.set(Tutorial.Steps.FIND_TREE)
        } finally {
            Tutorial.instance.set(Tutorial.Steps.NONE, persist = false)
        }
        val head = listOf("version:6000", "futureOption:keep:this", "tutorialStep:find_tree", "autoJump:true", "laterOption:[1,2]")
        assertEquals(head, Files.readAllLines(file).take(5))

        val profiles = newProfiles()
        GameOptionsManager.boot(profiles)
        assertEquals("find_tree", GameOptionsManager.options.tutorialStep.value)
        assertTrue(profiles.controls.autoJump)
        GameOptionsManager.finishStartup()
        assertEquals(head, Files.readAllLines(file).take(5))
    }

    @Test
    fun `a fresh startup recovers from a repaired options file`(@TempDir dir: Path) {
        val (first, firstStorages) = storageBackedProfiles(dir) { nondefaultProfiles(it) }
        val baseline = firstStorages.associate { it.name to it.read() }
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        val file = dir.resolve(GameOptionsManager.FILE)
        val broken = Files.createDirectory(file)
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            GameOptionsManager.boot(first)
            assertTrue(GameOptionsManager.options.fileReadFailed)
            assertStorageUntouched(firstStorages, baseline)
            Files.delete(broken)
            Files.writeString(file, listOf(
                "version:5136",
                "fov:0.5",
                "renderDistance:9",
                "autoJump:false",
                "lang:fr_fr",
                "lastServer:localhost:25565",
                "hideServerAddress:false",
                "skipMultiplayerWarning:false",
                "allowServerListing:true",
                "onlyShowSecureChat:false",
                "saveChatDrafts:false",
                "resourcePacks:[\"file/b.zip\"]",
                "incompatibleResourcePacks:[\"file/b.zip\"]",
                "highContrast:false",
                "graphicsPreset:\"custom\"",
                "startedCleanly:true",
            ).joinToString("\n", postfix = "\n"))

            val (second, secondStorages) = storageBackedProfiles(dir) { nondefaultProfiles(it) }
            GameOptionsManager.boot(second)
            val options = GameOptionsManager.options
            assertFalse(options.fileReadFailed)
            assertFalse(options.startedCleanly.value)
            assertEquals(90, options.fov.value)
            assertEquals(9, options.renderDistance.value)
            assertFalse(options.autoJump.value)
            assertEquals("fr_fr", options.lang.value)
            assertEquals("localhost:25565", options.lastServer.value)
            assertFalse(options.hideServerAddress.value)
            assertFalse(options.skipMultiplayerWarning.value)
            assertTrue(options.allowServerListing.value)
            assertFalse(options.onlyShowSecureChat.value)
            assertFalse(options.saveChatDrafts.value)
            assertEquals(listOf("file/b.zip"), options.resourcePacks.value)
            assertEquals(listOf("file/b.zip"), options.incompatibleResourcePacks.value)
            assertFalse(options.highContrast.value)
            assertEquals(90f, second.rendering.camera.fov)
            assertEquals(9, second.block.viewDistance)
            assertFalse(second.controls.autoJump)
            assertEquals("fr_fr", second.eros.general.language)
            assertEquals("localhost:25565", second.eros.server.list.lastServer)
            assertFalse(second.eros.server.list.hideServerAddress)
            assertFalse(second.eros.server.list.skipMultiplayerWarning)
            assertTrue(second.session.playerListing)
            assertFalse(second.gui.chat.onlyShowSecureChat)
            assertFalse(second.gui.chat.saveDrafts)
            assertEquals(listOf("file/b.zip"), second.resources.assets.selectedPacks)
            assertEquals(listOf("file/b.zip"), second.resources.assets.incompatiblePacks)
            assertFalse(second.resources.assets.highContrast)
            secondStorages.forEach { it.flush() }
            val stored = secondStorages.associate { it.name to it.read() }
            assertTrue("lang=fr_fr" in stored.getValue("eros"))
            assertTrue("selectedPacks=[file/b.zip]" in stored.getValue("resources"))
            assertTrue("startedCleanly:false" in Files.readString(file))
            assertTrue("lang:fr_fr" in Files.readString(file))
            GameOptionsManager.afterWindow()
            GameOptionsManager.finishStartup()
            assertTrue(options.startedCleanly.value)
            assertTrue("startedCleanly:true" in Files.readString(file))
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    @Test
    fun `a same instance reload updates options but leaves attached profiles on their previous values`(@TempDir dir: Path) {
        val (profiles, storages) = storageBackedProfiles(dir) { nondefaultProfiles(it) }
        val baseline = storages.associate { it.name to it.read() }
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        val file = Files.createDirectory(dir.resolve(GameOptionsManager.FILE))
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            GameOptionsManager.boot(profiles)
            val options = GameOptionsManager.options
            assertTrue(options.fileReadFailed)
            assertEquals("de_de", options.lang.value)
            assertEquals(listOf("file/a.zip", "high_contrast"), options.resourcePacks.value)
            Files.delete(file)
            Files.writeString(file, listOf(
                "version:5136",
                "fov:0.5",
                "renderDistance:4",
                "autoJump:false",
                "lang:fr_fr",
                "lastServer:localhost:25565",
                "resourcePacks:[\"file/b.zip\"]",
                "incompatibleResourcePacks:[\"file/b.zip\"]",
                "highContrast:false",
                "graphicsPreset:\"custom\"",
            ).joinToString("\n", postfix = "\n"))
            assertTrue(options.load())
            assertFalse(options.fileReadFailed)
            assertEquals(90, options.fov.value)
            assertEquals(4, options.renderDistance.value)
            assertFalse(options.autoJump.value)
            assertEquals("fr_fr", options.lang.value)
            assertEquals("localhost:25565", options.lastServer.value)
            assertEquals(listOf("file/b.zip"), options.resourcePacks.value)
            assertFalse(options.highContrast.value)

            // No recovery API: reloading the options file in this instance does not push values into attached profiles or storage.
            assertEquals(95.5f, profiles.rendering.camera.fov)
            assertEquals(7, profiles.block.viewDistance)
            assertTrue(profiles.controls.autoJump)
            assertEquals("de_de", profiles.eros.general.language)
            assertEquals("play.example.org:25570", profiles.eros.server.list.lastServer)
            assertEquals(listOf("file/a.zip", "high_contrast"), profiles.resources.assets.selectedPacks)
            assertTrue(profiles.resources.assets.highContrast)
            assertStorageUntouched(storages, baseline)
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    private fun newProfiles() = SelectedProfiles(
        eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
        rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
    )

    @Test
    fun `boot clears the previous options callback`(@TempDir dir: Path) {
        val oldProfiles = newProfiles()
        val oldOptions = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply {
            load(listOf("version:5136", "autoJump:false"))
        }
        GameOptionsManager.attach(oldProfiles, oldOptions)
        val oldOnChange = oldOptions.onChange
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        var saves = 0
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            val freshProfiles = newProfiles()
            GameOptionsManager.boot(freshProfiles) { saves++ }
            val current = GameOptionsManager.options
            assertTrue(current !== oldOptions)
            assertNotSame(oldOnChange, oldOptions.onChange)
            assertFalse(freshProfiles.controls.autoJump)

            val file = dir.resolve(GameOptionsManager.FILE)
            val before = Files.readString(file)
            oldOptions.autoJump.set(true)
            assertEquals(0, saves)
            assertEquals(before, Files.readString(file))
            assertFalse(freshProfiles.controls.autoJump)
            assertFalse(oldProfiles.controls.autoJump)
            assertEquals(false, current.autoJump.value)

            freshProfiles.controls.autoJump = true
            assertTrue(current.autoJump.value)
            assertEquals(1, saves)
            assertTrue("autoJump:true" in Files.readString(file))
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    @Test
    fun `the graphics preset applies without saving while cycle options still save`(@TempDir dir: Path) {
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        var saves = 0
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            GameOptionsManager.boot(newProfiles()) { saves++ }
            val options = GameOptionsManager.options
            val before = saves
            options.applyPreset(GameOptions.FAST, anisotropyQuirk = false)
            assertEquals(GameOptions.FAST, options.graphicsPreset.value)
            assertFalse(options.cutoutLeaves.value)
            options.applyPreset(GameOptions.CUSTOM, anisotropyQuirk = false)
            assertEquals(GameOptions.CUSTOM, options.graphicsPreset.value)
            assertEquals(before, saves)
            options.cutoutLeaves.set(true)
            assertEquals(before + 1, saves)
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    @Test
    fun `reattaching keeps held observers bounded`() {
        val baselineProfiles = newProfiles()
        val baselineOptions = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply {
            load(listOf("version:5136", "resourcePacks:[\"file/a.zip\"]"))
        }
        GameOptionsManager.attach(baselineProfiles, baselineOptions)
        val baseline = GameOptionsManager.heldObservers.size
        assertTrue(baseline > 0)

        val oldOptions = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply {
            load(listOf("version:5136", "resourcePacks:[\"file/b.zip\"]"))
        }
        GameOptionsManager.attach(newProfiles(), oldOptions)
        assertEquals(baseline, GameOptionsManager.heldObservers.size)

        repeat(2) {
            val options = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply {
                load(listOf("version:5136", "resourcePacks:[\"file/c.zip\"]"))
            }
            GameOptionsManager.attach(newProfiles(), options)
            assertEquals(baseline, GameOptionsManager.heldObservers.size)
        }
    }

    @Test
    fun `list observer mutation after reattach does not update old options`() {
        val oldProfiles = newProfiles()
        val oldOptions = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply {
            load(listOf("version:5136", "resourcePacks:[\"file/a.zip\"]"))
        }
        GameOptionsManager.attach(oldProfiles, oldOptions)
        val newProfiles = newProfiles()
        val newOptions = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply {
            load(listOf("version:5136", "resourcePacks:[\"file/b.zip\"]"))
        }
        GameOptionsManager.attach(newProfiles, newOptions)
        assertEquals(listOf("file/b.zip"), newProfiles.resources.assets.selectedPacks)

        newProfiles.resources.assets.selectedPacks += "file/c.zip"
        assertEquals(listOf("file/b.zip", "file/c.zip"), newOptions.resourcePacks.value)
        assertEquals(listOf("file/a.zip"), oldOptions.resourcePacks.value)

        oldProfiles.resources.assets.selectedPacks += "file/z.zip"
        assertEquals(listOf("file/a.zip"), oldOptions.resourcePacks.value)
    }

    @Test
    fun `reattaching a profile removes old callbacks and detaches old profiles`(@TempDir dir: Path) {
        val shared = SelectedProfiles(
            eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
            rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
        )
        val first = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply { load(listOf("version:5136", "lang:de_de")) }
        GameOptionsManager.attach(shared, first)
        assertEquals("de_de", shared.eros.general.language)
        val second = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply { load(listOf("version:5136", "lang:fr_fr")) }
        GameOptionsManager.attach(shared, second)
        assertEquals("fr_fr", shared.eros.general.language)
        shared.eros.general.language = "es_es"
        assertEquals("es_es", second.lang.value)
        assertEquals("de_de", first.lang.value)

        val oldProfiles = SelectedProfiles(
            eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
            rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
        )
        val newProfiles = SelectedProfiles(
            eros = ErosProfile(), account = AccountProfile(), particle = ParticleProfile(), audio = AudioProfile(), entity = EntityProfile(), resources = ResourcesProfile(),
            rendering = RenderingProfile(), block = BlockProfile(), session = SessionProfile(), gui = GUIProfile(), controls = ControlsProfile(), other = OtherProfile(),
        )
        val oldOptions = GameOptions(maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply { load(listOf("version:5136", "autoJump:false")) }
        GameOptionsManager.attach(oldProfiles, oldOptions)
        val file = dir.resolve("options.txt")
        Files.writeString(file, "seed")
        val current = GameOptions(file, maxHeap = 2_000_000_000L, locale = Locale.ENGLISH, windows = false).apply { load(listOf("version:5136", "autoJump:true")) }
        GameOptionsManager.attach(newProfiles, current)
        assertTrue(newProfiles.controls.autoJump)
        oldProfiles.controls.autoJump = true
        oldProfiles.eros.general.language = "pt_pt"
        assertFalse(oldOptions.autoJump.value)
        assertEquals("seed", Files.readString(file))
        assertTrue(current.autoJump.value)
    }

    @Test
    fun `a failed startup read preserves profile packs and blocks saves until a disk reload`(@TempDir dir: Path) {
        val file = Files.createDirectory(dir.resolve(GameOptionsManager.FILE))
        val assets = profiles.resources.assets
        assets.selectedPacks += listOf("file/a.zip", "high_contrast")
        assets.incompatiblePacks += "file/a.zip"
        assets.highContrast = true
        val home = RunConfiguration.home
        val enabled = GameOptionsManager.enabled
        try {
            RunConfiguration.home = dir
            GameOptionsManager.enabled = true
            GameOptionsManager.boot(profiles)
            val options = GameOptionsManager.options
            assertFalse(options.startedCleanly.value)
            assertEquals(listOf("file/a.zip", "high_contrast"), assets.selectedPacks)
            assertEquals(listOf("file/a.zip"), assets.incompatiblePacks)
            assertTrue(assets.highContrast)
            assertEquals(assets.selectedPacks, options.resourcePacks.value)
            assertEquals(assets.incompatiblePacks, options.incompatibleResourcePacks.value)

            // The original file becomes accessible again before the next automatic save.
            Files.delete(file)
            val original = "version:5136\nresourcePacks:[\"file/b.zip\"]\nincompatibleResourcePacks:[\"file/b.zip\"]\nlang:de_de\n"
            Files.writeString(file, original)
            GameOptionsManager.afterWindow()
            GameOptionsManager.finishStartup()
            assertTrue(options.startedCleanly.value)
            assertEquals(original, Files.readString(file))
            profiles.controls.autoJump = true
            assertTrue(options.autoJump.value)
            assertEquals(original, Files.readString(file))
            assertTrue(options.load(listOf("version:5136", "lang:fr_fr")))
            GameOptionsManager.save()
            assertEquals(original, Files.readString(file))

            assertTrue(options.load())
            assertEquals("de_de", options.lang.value)
            options.bobView.set(false)
            val saved = Files.readAllLines(file)
            assertTrue("bobView:false" in saved)
            assertTrue("resourcePacks:[\"file/b.zip\"]" in saved)
            assertTrue("incompatibleResourcePacks:[\"file/b.zip\"]" in saved)
        } finally {
            GameOptionsManager.enabled = enabled
            RunConfiguration.home = home
        }
    }

    @Test
    fun `chunk builder and menu blur reach the renderer`() {
        val options = attach("prioritizeChunkUpdates:2", "menuBackgroundBlurriness:7")
        assertEquals(2, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(7, profiles.gui.menuBackgroundBlur)
        options.prioritizeChunkUpdates.set(1)
        options.menuBackgroundBlurriness.set(0)
        assertEquals(1, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(0, profiles.gui.menuBackgroundBlur)
        assertEquals(GameOptions.CUSTOM, options.graphicsPreset.value)
    }

    @Test
    fun `profile changes write back to the options`() {
        val options = attach()
        profiles.gui.menuBackgroundBlur = 3
        profiles.rendering.performance.chunkUpdatePriority = 2
        assertEquals(3, options.menuBackgroundBlurriness.value)
        assertEquals(2, options.prioritizeChunkUpdates.value)
    }

    @Test
    fun `fov effect scale reaches the camera as a scale`() {
        val options = attach("fovEffectScale:0.25")
        assertEquals(0.25f, profiles.rendering.camera.fovEffects)
        profiles.rendering.camera.fovEffects = 0.5f
        assertEquals(0.5, options.fovEffectScale.value)
    }

    @Test
    fun `darkness effect scale reaches the renderer as the stored square`() {
        val options = attach("darknessEffectScale:0.5")
        assertEquals(0.25f, profiles.rendering.light.darknessScale)
        profiles.rendering.light.darknessScale = 0.64f
        assertEquals(0.64, options.darknessEffectScale.value, 1e-6)
        assertEquals(0.8, saved(options), 1e-6)
    }

    @Test
    fun `chat link options reach the chat and dialog link handling`() {
        val options = attach("chatLinks:false", "chatLinksPrompt:false")
        assertFalse(profiles.gui.chat.webLinks)
        assertFalse(profiles.gui.chat.promptLinks)
        profiles.gui.chat.webLinks = true
        assertEquals(true, options.chatLinks.value)
    }

    @Test
    fun `accessibility effect options reach the camera and the loading overlay`() {
        val options = attach("damageTiltStrength:0.25", "screenEffectScale:0.5", "darkMojangStudiosBackground:true", "rotateWithMinecart:true")
        assertEquals(0.25f, profiles.rendering.camera.shaking.damageTilt)
        assertEquals(0.5f, profiles.rendering.camera.screenEffects)
        assertTrue(profiles.gui.accessibility.monochromeLogo)
        assertTrue(profiles.controls.rotateWithMinecart)
        options.damageTiltStrength.set(0.0)
        options.screenEffectScale.set(1.0)
        options.darkMojangStudiosBackground.set(false)
        assertEquals(0.0f, profiles.rendering.camera.shaking.damageTilt)
        assertEquals(1.0f, profiles.rendering.camera.screenEffects)
        assertFalse(profiles.gui.accessibility.monochromeLogo)
        assertEquals(listOf("darkMojangStudiosBackground:false", "damageTiltStrength:0.0"), options.lines().filter { it.startsWith("darkMojangStudiosBackground:") || it.startsWith("damageTiltStrength:") })
    }

    @Test
    fun `chat options reach the chat`() {
        val options = attach("chatDelay:1.55", "narrator:6", "hideMatchedNames:false", "onlyShowSecureChat:true", "saveChatDrafts:true", "reducedDebugInfo:true")
        assertEquals(1.5, profiles.gui.chat.delay)
        assertEquals(NarratorModes.CHAT, profiles.gui.chat.narrator)
        assertFalse(profiles.gui.chat.hideMatchedNames)
        assertTrue(profiles.gui.chat.onlyShowSecureChat)
        assertTrue(profiles.gui.chat.saveDrafts)
        assertTrue(profiles.gui.hud.reducedDebugInfo)
        profiles.gui.chat.narrator = NarratorModes.SYSTEM
        profiles.gui.chat.delay = 0.0
        assertEquals(3, options.narrator.value)
        assertEquals(0.0, options.chatDelay.value)
    }

    @Test
    fun `sound options reach the sound engine's profile`() {
        val options = attach("soundDevice:\"OpenAL Soft on Speakers\"", "directionalAudio:true", "musicFrequency:\"CONSTANT\"")
        assertEquals("OpenAL Soft on Speakers", profiles.audio.device)
        assertTrue(profiles.audio.directional)
        assertEquals(MusicFrequencies.CONSTANT, profiles.audio.musicFrequency)
        options.musicFrequency.set("FREQUENT")
        options.soundDevice.set("")
        assertEquals(MusicFrequencies.FREQUENT, profiles.audio.musicFrequency)
        assertEquals("", profiles.audio.device)
        profiles.audio.directional = false
        assertFalse(options.directionalAudio.value)
    }

    @Test
    fun `pack lists and high contrast are the lists the pack repository works on`() {
        val options = attach("resourcePacks:[\"file/a.zip\",\"high_contrast\"]", "incompatibleResourcePacks:[\"file/a.zip\"]", "highContrast:true")
        val assets = profiles.resources.assets
        assertEquals(listOf("file/a.zip", "high_contrast"), assets.selectedPacks)
        assertEquals(listOf("file/a.zip"), assets.incompatiblePacks)
        assertTrue(assets.highContrast)
        PackOptions(assets.selectedPacks, assets.incompatiblePacks).commit(PackRepository(emptyList()))
        assets.highContrast = false
        assertEquals(emptyList<String>(), options.resourcePacks.value)
        assertEquals(listOf("resourcePacks:[]", "incompatibleResourcePacks:[]"), options.lines().filter { it.startsWith("resourcePacks:") || it.startsWith("incompatibleResourcePacks:") })
        assertFalse(options.highContrast.value)
        assets.selectedPacks += "file/b"
        assertEquals(listOf("file/b"), options.resourcePacks.value)
    }

    @Test
    fun `server list lines reach the multiplayer screens`() {
        val options = attach("lastServer:play.example.org:25570", "hideServerAddress:true", "skipMultiplayerWarning:true")
        val list = profiles.eros.server.list
        assertEquals("play.example.org:25570", list.lastServer)
        assertTrue(list.hideServerAddress)
        assertTrue(list.skipMultiplayerWarning)
        list.lastServer = "localhost"
        assertEquals("localhost", options.lastServer.value)
    }

    private fun saved(options: GameOptions) = options.lines().first { it.startsWith("darknessEffectScale:") }.substringAfter(':').toDouble()

    @Test
    fun `fast preset overwrites the quality options the renderer reads`() {
        val options = attach("graphicsPreset:\"fast\"", "renderDistance:4", "menuBackgroundBlurriness:9")
        options.applyPreset(anisotropyQuirk = false)
        assertEquals(8, profiles.block.viewDistance)
        assertEquals(2, profiles.gui.menuBackgroundBlur)
        assertEquals(0, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(2, profiles.rendering.textures.mipmaps)
        assertEquals(TextureFiltering.NONE, profiles.rendering.textures.filtering)
        assertFalse(profiles.block.rendering.cutoutLeaves)
        assertFalse(profiles.rendering.light.ambientOcclusion)
        assertFalse(options.entityShadows.value)
        assertEquals(GameOptions.FAST, options.graphicsPreset.value)
    }

    @Test
    fun `auto jump and sprint window lines reach the controls`() {
        val options = attach("autoJump:true", "sprintWindow:3")
        assertEquals(true, profiles.controls.autoJump)
        assertEquals(3, profiles.controls.sprintWindow)
        profiles.controls.sprintWindow = 0
        profiles.controls.autoJump = false
        assertEquals(0, options.sprintWindow.value)
        assertFalse(options.autoJump.value)
        assertEquals(listOf("autoJump:false", "sprintWindow:0"), options.lines().filter { it.startsWith("autoJump:") || it.startsWith("sprintWindow:") })
    }

    @Test
    fun `fabulous preset selects anisotropic filtering at 4x`() {
        attach("graphicsPreset:\"fabulous\"").applyPreset(anisotropyQuirk = false)
        assertEquals(1, profiles.rendering.performance.chunkUpdatePriority)
        assertEquals(5, profiles.gui.menuBackgroundBlur)
        assertEquals(TextureFiltering.ANISOTROPIC, profiles.rendering.textures.filtering)
        assertEquals(2, profiles.rendering.textures.anisotropy)
    }

    @Test
    fun `fabulous preset falls back to rgss when the gpu has anisotropy quirks`() {
        val options = attach("graphicsPreset:\"fabulous\"")
        options.applyPreset(anisotropyQuirk = true)
        assertEquals(TextureFiltering.RGSS, profiles.rendering.textures.filtering)
        assertEquals(2, profiles.rendering.textures.anisotropy)
    }

    @Test
    fun `restart is required after changing the startup graphics backend but not the dxgi preference`() {
        val options = attach("preferredGraphicsBackend:\"opengl\"", "preferDXGIPresent:true")
        assertFalse(GameOptionsManager.restartRequired())
        options.preferredGraphicsBackend.set("default")
        assertTrue(GameOptionsManager.restartRequired())
        options.preferredGraphicsBackend.set("opengl")
        assertFalse(GameOptionsManager.restartRequired())
        options.load(listOf("version:5136", "preferredGraphicsBackend:\"opengl\"", "preferDXGIPresent:false"))
        assertTrue("preferDXGIPresent:false" in options.lines())
        assertFalse(GameOptionsManager.restartRequired())
    }

    private companion object {
        val FORWARD = libreblock("move_forward")
    }
}
