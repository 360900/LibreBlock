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

package org.libreblock.client

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.sounds.DefaultSounds
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.SoundCategories
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.audio.MusicToasts
import org.libreblock.data.world.audio.PendingAudio
import org.libreblock.gui.rendering.ClientAssets
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.sound.SoundBackend
import org.libreblock.gui.rendering.sound.SoundEngine
import org.libreblock.gui.rendering.sound.SoundVoice
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.WorldStore
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The sound engine and music player run from client start, outside any session (sound/engine 5.1, 12.3 and 12.6, sound/music-jukebox rule 1, ui/widgets statement 23). */
@Test(groups = ["rendering"])
class ClientAudioTest {

    class Backend : SoundBackend {
        override val running get() = !restarting
        val live: MutableList<ResourceLocation> = CopyOnWriteArrayList()

        /** Whether a restart lasts until [restarting] is reset. */
        var slow = false

        @Volatile
        override var restarting = false
        val played: MutableList<ResourceLocation> = CopyOnWriteArrayList()
        var releases = 0
        val pauses = AtomicInteger()
        val resumes = AtomicInteger()

        override fun acquire(stream: Boolean): SoundVoice = Voice()
        override fun service() = Unit
        override fun releaseAll() {
            releases++
            live.clear()
        }

        /** Runs when the device opens again, may throw. */
        @Volatile
        var opening: () -> Unit = {}
        val restarts = AtomicInteger()

        override fun restart(reopened: () -> Unit) {
            restarts.incrementAndGet()
            opening()
            restarting = slow
            reopened()
        }

        override fun listener(position: Vec3d, forward: Vec3f, up: Vec3f) = Unit

        inner class Voice : SoundVoice {
            override val released = false
            override val playing = true
            override fun pitch(pitch: Float) = Unit
            override fun gain(gain: Float) = Unit
            override fun attenuation(linear: Boolean, distance: Float) = Unit
            override fun looping(looping: Boolean) = Unit
            override fun position(position: Vec3d) = Unit
            override fun relative(relative: Boolean) = Unit
            override fun play(sound: ResolvedSound, looping: Boolean) {
                played += sound.event
                live += sound.event
            }

            override fun stop() = Unit
            override fun pause() {
                pauses.incrementAndGet()
            }

            override fun resume() {
                resumes.incrementAndGet()
            }
        }
    }

    fun `menu music, clicks and slider previews without a session`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            client.profiles.audio.musicToast = MusicToasts.PAUSE_AND_TOAST
            val backend = Backend()
            audio = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
                definitions.add("minecraft", mapOf(MENU to sound("music/menu/menu1"), CLICK to sound("random/click"), ZOMBIE to sound("mob/zombie/say1"))) { true }
                music.delay = 2
            }
            client.rendering.audioPlayer = audio
            await { minecraft(MENU) in backend.played && audio.music.track != null }
            assertEquals(audio.music.track?.sound, minecraft(MENU))
            val gui = client.context.renderer[GUIRenderer]!!
            await { gui.toasts?.nowPlaying?.active == true }
            assertNotNull(gui.toasts?.track())

            WidgetSound.playClick(client.context.renderer[GUIRenderer]!!)
            assertTrue(minecraft(CLICK) in backend.played)

            client.profiles.audio.volume.hostile = 0.5f
            assertTrue(minecraft(ZOMBIE) in backend.played)
            val count = backend.played.size
            client.profiles.audio.volume.master = 0.5f
            client.profiles.audio.volume.music = 0.5f
            assertEquals(backend.played.size, count)

            val session = createPlaySession()
            client.enterPlay(session)
            assertSame(session.world.audio, audio)
            assertSame(session.world.music, audio.music)
            val releases = backend.releases
            client.leavePlay()
            assertNull(session.world.audio)
            assertTrue(backend.releases > releases)
        } finally {
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
        }
    }

    /** Reading the definitions of large packs takes a while, in which the render thread ticks the sounds. */
    fun `ticks and sounds go on while a reload reads the definitions`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        val reading = CountDownLatch(1)
        val go = CountDownLatch(1)
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            val player = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
                definitions.add("minecraft", mapOf(CLICK to sound("random/click"))) { true }
            }
            audio = player
            client.environment.assets += object : AssetsManager {
                override val loaded = true
                override fun get(path: ResourceLocation) = throw FileNotFoundException("$path")
                override fun getOrNull(path: ResourceLocation) = null
                override fun getAll(path: ResourceLocation, list: MutableList<InputStream>) {
                    if (path.path != "sounds.json") return
                    reading.countDown()
                    go.await(30, TimeUnit.SECONDS)
                }
                override fun load(latch: AbstractLatch?) = Unit
                override fun unload() = Unit
                override fun getAssetsManager(path: ResourceLocation) = null
            }
            val reload = FutureTask { player.reload() }
            Thread(reload, "Reload").apply { isDaemon = true }.start()
            assertTrue(reading.await(30, TimeUnit.SECONDS))
            val tick = FutureTask { player.tick(); player.play2D(minecraft(CLICK), 1.0f, 1.0f) }
            Thread(tick, "Tick").apply { isDaemon = true }.start()
            tick.get(5, TimeUnit.SECONDS)
            assertTrue(minecraft(CLICK) in backend.played)
            assertEquals(backend.restarts.get(), 0)
            go.countDown()
            reload.get(30, TimeUnit.SECONDS)
            assertEquals(backend.restarts.get(), 1)
        } finally {
            go.countDown()
            client.stop()
            audio?.exit()
        }
    }

    /** What the integrated assets before the first resource reload lack is not missing yet. */
    fun `missing sounds are only reported from the first resource reload on`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            audio = AudioPlayer(client.rendering).apply {
                engine.backend = Backend()
                load()
            }
            val warned = SoundEngine::class.java.getDeclaredField("warned").apply { isAccessible = true }.get(audio.engine) as Set<*>
            assertEquals(warned.size, 0)
            audio.engine.restart()
            assertEquals(warned.size, 0)

            client.environment.assets.preReload = false
            audio.reload()
            val missing = BuiltinRegistries["sound_event"].entries.filter { audio.definitions[it] == null }
            assertFalse(missing.isEmpty())
            assertEquals(warned, missing.toSet())
        } finally {
            client.stop()
            audio?.exit()
        }
    }

    /** Joining rebuilds the definitions and reopens the device; the sounds of the new level wait for both. */
    fun `sounds of the new level survive the join's reload`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            val backend = Backend().apply { slow = true }
            audio = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
            }
            client.rendering.audioPlayer = audio
            val session = createPlaySession()
            val pending = PendingAudio()
            session.world.audio = pending
            pending.play(minecraft(ZOMBIE), null as Vec3d?, 1.0f, 1.0f, SoundCategories.HOSTILE, null)
            client.enterPlay(session)
            await { backend.restarting }
            session.world.audio!!.play(minecraft(COW), null as Vec3d?, 1.0f, 1.0f, SoundCategories.NEUTRAL, null)
            // the test's assets have no sounds
            audio.definitions.add("minecraft", mapOf(ZOMBIE to sound("mob/zombie/say1"), COW to sound("mob/cow/say1"))) { true }
            backend.restarting = false
            await { audio.tick(); backend.live.containsAll(listOf(minecraft(ZOMBIE), minecraft(COW))) }
            assertEquals(backend.live.filter { it == minecraft(ZOMBIE) || it == minecraft(COW) }, listOf(minecraft(ZOMBIE), minecraft(COW)))
        } finally {
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
        }
    }

    /** Leaving a world unloads its assets while the definitions may still be read from them. */
    fun `a reload whose assets are gone does not fail`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            val player = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
            }
            audio = player
            val context = client.rendering.context
            var leave = {}
            context.environment.assets += object : AssetsManager {
                override val loaded = true
                override val namespaces: Set<String> get() {
                    leave()
                    throw IllegalStateException("unloaded")
                }
                override fun get(path: ResourceLocation) = throw FileNotFoundException("$path")
                override fun getOrNull(path: ResourceLocation) = null
                override fun load(latch: AbstractLatch?) = Unit
                override fun unload() = Unit
                override fun getAssetsManager(path: ResourceLocation) = null
            }
            val menus = context.environment.copy(assets = ClientAssets.createIntegrated(client.profiles).assets)
            assertThrows(IllegalStateException::class.java) { player.reload() }
            leave = { context.environment = menus }
            player.reload()
            assertEquals(backend.restarts.get(), 0)
            player.reload()
            assertEquals(backend.restarts.get(), 1)
        } finally {
            client.stop()
            audio?.exit()
        }
    }

    /** A device that fails to open keeps no sound waiting and is not tried again on every tick. */
    fun `a failing reload releases the held sounds and is retried later`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            val player = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
            }
            audio = player
            backend.opening = {
                // the test's assets have no sounds
                player.definitions.add("minecraft", mapOf(ZOMBIE to sound("mob/zombie/say1"), COW to sound("mob/cow/say1"))) { true }
                error("device does not open")
            }
            client.rendering.audioPlayer = player
            val session = createPlaySession()
            val pending = PendingAudio()
            session.world.audio = pending
            pending.play(minecraft(ZOMBIE), null as Vec3d?, 1.0f, 1.0f, SoundCategories.HOSTILE, null)
            val join = join(client, session)
            await { player.tick(); minecraft(ZOMBIE) in backend.live }
            val failed = TimeSource.Monotonic.markNow()

            player.play(minecraft(COW), null as Vec3d?, 1.0f, 1.0f, SoundCategories.NEUTRAL, null)
            assertTrue(minecraft(COW) in backend.live)
            while (failed.elapsedNow() < 2.seconds) {
                player.tick()
                Thread.sleep(10)
            }
            assertEquals(backend.restarts.get(), 1)

            backend.opening = {}
            await { player.tick(); backend.restarts.get() == 2 }
            repeat(50) {
                player.tick()
                Thread.sleep(10)
            }
            assertEquals(backend.restarts.get(), 2)
            join.get()
        } finally {
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
        }
    }

    /** Threads that found a reload due while it was failing do not start another one before the delay is over. */
    fun `a failing reload is not repeated by the threads that waited for it`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            val player = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
            }
            audio = player
            val waiting = CopyOnWriteArrayList<Thread>()
            backend.opening = {
                if (backend.restarts.get() == 1) {
                    val threads = List(8) { Thread { player.tick() }.apply { isDaemon = true; start() } }
                    try {
                        await { threads.all { it.state == Thread.State.BLOCKED } }
                    } finally {
                        waiting += threads
                    }
                }
                error("device does not open")
            }
            client.rendering.audioPlayer = player
            val join = join(client, createPlaySession())
            await { waiting.size == 8 && waiting.none { it.isAlive } }
            val failed = TimeSource.Monotonic.markNow()
            while (failed.elapsedNow() < 1.seconds) {
                player.tick()
                Thread.sleep(10)
            }
            assertEquals(backend.restarts.get(), 1)
            join.get()
        } finally {
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
        }
    }

    /** Every change of the Music Toast option makes a new panel; none exists with Never. */
    fun `switching the music toast option starts the panel over`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            val option = client.profiles.audio::musicToast
            option.set(MusicToasts.PAUSE_AND_TOAST)
            val player = AudioPlayer(client.rendering).apply {
                engine.backend = Backend()
            }
            audio = player
            client.rendering.audioPlayer = player
            client.enterPlay(createPlaySession())
            val gui = client.context.renderer[GUIRenderer]!!
            await { gui.hud?.get(ToastsElement)?.layout != null }
            val panel = gui.hud!![ToastsElement]!!.layout.nowPlaying
            fun frames(count: Int = 3) {
                val start = client.context.renderStats.totalFrames
                await { client.context.renderStats.totalFrames >= start + count }
            }
            // loaded after the attach: its asynchronous reload would drop the test's sound
            client.context.rendering.runOnRenderThread {
                player.load()
                player.definitions.add("minecraft", mapOf(MENU to sound("music/menu/menu1"))) { true }
                player.music.delay = 2
            }
            await { player.music.instance != null && panel.active && panel.step > 0 }

            option.set(MusicToasts.PAUSE)
            frames()
            assertFalse(panel.active)
            val paused = panel.step
            await { panel.step > paused }

            option.set(MusicToasts.NEVER)
            await { panel.step == 0 }
            assertFalse(panel.active)
            // a new panel steps in its first frame with a track, so any later frame would show it
            frames()
            assertEquals(panel.step, 0)

            option.set(MusicToasts.PAUSE_AND_TOAST)
            await { panel.active && panel.step > 0 }

            client.profiles.audio.volume.music = 0.0f
            option.set(MusicToasts.PAUSE)
            option.set(MusicToasts.PAUSE_AND_TOAST)
            frames()
            assertFalse(panel.active)
        } finally {
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
        }
    }

    /** Toasts raised on other threads share one layer, made on the render thread. */
    fun `toast layers over the menus are made on the render thread`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            val gui = client.context.renderer[GUIRenderer]!!
            var early = true
            client.context.rendering.runOnRenderThread {
                List(4) { index -> Thread { gui.systemToast(TextComponent("$index"), null) }.apply { start() } }.forEach { it.join() }
                early = gui.toasts != null
            }
            assertFalse(early)
            await { gui.toasts?.let { it.shown + it.waiting } == 4 }
        } finally {
            client.stop()
        }
    }

    /** The music manager sees the world loading screen through the client audio player (ui/title-loading). */
    fun `terrain loading screen stops new music tracks`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            audio = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
                definitions.add("minecraft", mapOf(MENU to sound("music/menu/menu1"))) { true }
            }
            client.rendering.audioPlayer = audio
            val session = createPlaySession()
            client.enterPlay(session)
            val renderer = client.context.renderer[GUIRenderer]!!
            val gui = renderer.gui
            assertFalse(audio.music.levelLoading())
            client.context.rendering.runOnRenderThread {
                session.state = PlaySessionStates.SPAWNING
            }
            assertTrue((gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is TerrainScreen)
            assertTrue(audio.music.levelLoading())
            client.context.rendering.runOnRenderThread {
                ((gui.elementOrder.first() as LayoutedGUIElement<*>).layout as TerrainScreen).close()
            }
            assertFalse(audio.music.levelLoading())
        } finally {
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
        }
    }

    /** The player exists from the login on, before the session's rendering is ready: no menu music, no menu waits and no countdown. */
    fun `a joined level ends the menu music while its rendering is prepared`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        val session = createPlaySession()
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            val player = AudioPlayer(client.rendering).apply {
                engine.backend = backend
                load()
                definitions.add("minecraft", mapOf(MENU to sound("music/menu/menu1"))) { true }
            }
            audio = player
            val context = client.context
            session.world.loaded = false
            context.rendering.runOnRenderThread { context.preparing = session }
            player.music.delay = 3
            player.music.tick()
            assertEquals(player.music.delay, 2)

            session.world.loaded = true
            player.music.stopTrack()
            assertEquals(player.music.delay, 24100)
            player.music.delay = 1
            repeat(3) { player.music.tick() }
            assertFalse(minecraft(MENU) in backend.played)
            assertTrue(player.music.levelLoading())

            context.rendering.runOnRenderThread { context.preparing = null }
            assertFalse(player.music.levelLoading())
        } finally {
            client.context.preparing = null
            client.stop()
            audio?.exit()
        }
    }

    /** The device may open after the session's rendering began to prepare; the world still gets the player. */
    fun `audio loaded while a session is prepared plays its sounds`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        val session = createPlaySession()
        try {
            client.start(audio = false, assets = false)
            val player = AudioPlayer(client.rendering).apply { engine.backend = Backend() }
            audio = player
            session.world.audio = PendingAudio()
            client.context.rendering.runOnRenderThread {
                client.context.preparing = session
                player.attach(session)
            }
            assertNull(session.world.audio)
            player.load()
            assertSame(session.world.audio, player)
        } finally {
            client.context.preparing = null
            client.stop()
            audio?.exit()
        }
    }

    /** Pausing pauses world sounds; they resume only when the open screen closes to none. */
    fun `world sounds stay paused until the screen closes`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        val saves = Files.createTempDirectory("libreblock-worlds")
        val session = createPlaySession()
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            val player = AudioPlayer(client.rendering).apply {
                engine.backend = backend
            }
            audio = player
            client.rendering.audioPlayer = player
            client.enterPlay(session)
            val manager = SingleplayerManager(WorldStore(saves))
            SingleplayerSessions.attach(session, manager)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            context.rendering.runOnRenderThread {
                gui.clear()
                // loaded after the attach: its asynchronous reload would drop the test's sound
                player.load()
                player.definitions.add("minecraft", mapOf(ZOMBIE to sound("mob/zombie/say1"))) { true }
            }
            player.play(minecraft(ZOMBIE), null as Vec3d?, 1.0f, 1.0f, SoundCategories.HOSTILE, null)
            await { minecraft(ZOMBIE) in backend.played }

            context.rendering.runOnRenderThread { gui.pause() }
            await { context.paused && backend.pauses.get() == 1 }
            val resumes = backend.resumes.get()
            manager::published.forceSet(true)
            await { !context.paused }
            val frame = context.renderStats.totalFrames
            await { context.renderStats.totalFrames > frame + 2 }
            assertEquals(backend.resumes.get(), resumes)

            context.rendering.runOnRenderThread { gui.clear() }
            await { backend.resumes.get() > resumes }
        } finally {
            SingleplayerSessions.detach(session)
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
            saves.toFile().deleteRecursively()
        }
    }

    fun `two switches of the pause screen in one frame cancel out`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        val saves = Files.createTempDirectory("libreblock-worlds")
        val session = createPlaySession()
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            val player = AudioPlayer(client.rendering).apply { engine.backend = backend }
            audio = player
            client.rendering.audioPlayer = player
            client.enterPlay(session)
            val manager = SingleplayerManager(WorldStore(saves))
            SingleplayerSessions.attach(session, manager)
            val context = client.context
            val gui = context.renderer[GUIRenderer]!!.gui
            fun frames(block: () -> Unit) {
                context.rendering.runOnRenderThread(block)
                val frame = context.renderStats.totalFrames
                await { context.renderStats.totalFrames > frame + 2 }
            }
            frames {
                gui.clear()
                player.load()
                player.definitions.add("minecraft", mapOf(ZOMBIE to sound("mob/zombie/say1"))) { true }
            }
            assertFalse(context.paused)
            player.play(minecraft(ZOMBIE), null as Vec3d?, 1.0f, 1.0f, SoundCategories.HOSTILE, null)
            await { minecraft(ZOMBIE) in backend.played }
            val pauses = backend.pauses.get()
            frames { gui.pause(); gui.clear() }
            assertFalse(context.paused)
            assertEquals(backend.pauses.get(), pauses)

            frames { gui.pause() }
            assertTrue(context.paused)
            await { backend.pauses.get() == pauses + 1 }
            frames { gui.clear(); gui.pause() }
            assertTrue(context.paused)
            assertEquals(backend.pauses.get(), pauses + 1)

            frames { gui.clear() }
            manager::published.forceSet(true)
            frames { gui.pause() }
            assertFalse(context.paused)
        } finally {
            SingleplayerSessions.detach(session)
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
            saves.toFile().deleteRecursively()
        }
    }

    /** World sounds paused by the loading overlay stay paused when a screen closes under it and resume when the overlay ends with no screen open. */
    fun `world sounds paused by the overlay resume when it ends`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        var audio: AudioPlayer? = null
        val saves = Files.createTempDirectory("libreblock-worlds")
        val session = createPlaySession()
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            val player = AudioPlayer(client.rendering).apply {
                engine.backend = backend
            }
            audio = player
            client.rendering.audioPlayer = player
            client.enterPlay(session)
            SingleplayerSessions.attach(session, SingleplayerManager(WorldStore(saves)))
            val context = client.context
            val renderer = context.renderer[GUIRenderer]!!
            context.rendering.runOnRenderThread {
                renderer.gui.clear()
                // loaded after the attach: its asynchronous reload would drop the test's sound
                player.load()
                player.definitions.add("minecraft", mapOf(ZOMBIE to sound("mob/zombie/say1"))) { true }
            }
            await { !context.paused }
            player.play(minecraft(ZOMBIE), null as Vec3d?, 1.0f, 1.0f, SoundCategories.HOSTILE, null)
            await { minecraft(ZOMBIE) in backend.played }

            val resumes = backend.resumes.get()
            context.rendering.runOnRenderThread { renderer.showReload(false, { false }) }
            await { context.paused && backend.pauses.get() == 1 }
            val frame = context.renderStats.totalFrames
            await { context.renderStats.totalFrames > frame + 2 }
            assertEquals(backend.resumes.get(), resumes)
            assertNull(renderer.gui.elementOrder.firstOrNull())

            context.rendering.runOnRenderThread { renderer.gui.pause() }
            await { renderer.gui.elementOrder.isNotEmpty() }
            val opened = context.renderStats.totalFrames
            await { context.renderStats.totalFrames > opened + 2 }
            val closed = context.renderStats.totalFrames
            context.rendering.runOnRenderThread { renderer.gui.clear() }
            await { context.renderStats.totalFrames > closed + 2 }
            assertNull(renderer.gui.elementOrder.firstOrNull())
            assertTrue(context.paused)
            assertEquals(backend.resumes.get(), resumes)

            context.rendering.runOnRenderThread { renderer.hideReload() }
            await { !context.paused && backend.resumes.get() > resumes }
        } finally {
            SingleplayerSessions.detach(session)
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
            saves.toFile().deleteRecursively()
        }
    }

    private fun sound(name: String) = mapOf("sounds" to listOf(name))

    private fun await(condition: () -> Boolean) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (!condition()) {
            check(!timeout.hasPassedNow()) { "Timed out" }
            Thread.sleep(20)
        }
    }

    /** Joins on another thread: that can take longer than the retry delay of a failed reload, so what is timed from the failure can not wait for it. */
    private fun join(client: Client, session: PlaySession) = FutureTask { client.enterPlay(session) }.also { Thread(it, "Join").apply { isDaemon = true }.start() }

    private fun createPlaySession(): PlaySession {
        val session = createSession()
        session::sessionId.forceSet(UUID.randomUUID())
        session::util.forceSet(SessionUtil(session))
        session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version))
        session.assets.load()
        session::error.forceSet(DataObserver(null))
        return session
    }

    /** The switch needs a restart: until then the loaded sounds are still the default ones. */
    fun `switching to the game's sounds reports nothing the default sounds lack`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        val events = DefaultSounds::class.java.getDeclaredField("events").apply { isAccessible = true }
        val previous = events.get(DefaultSounds)
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            events.set(DefaultSounds, emptySet<String>())
            audio = AudioPlayer(client.rendering).apply {
                engine.backend = Backend()
                load()
            }
            val known = SoundEngine::class.java.getDeclaredField("known").apply { isAccessible = true }.get(audio.engine) as (ResourceLocation) -> Boolean
            assertTrue(known(minecraft(CLICK)))
            client.profiles.resources.assets.vanillaSounds = true
            audio.reload()
            assertTrue(known(minecraft(CLICK)))
        } finally {
            events.set(DefaultSounds, previous)
            client.stop()
            audio?.exit()
        }
    }

    private companion object {
        const val MENU = "music.menu"
        const val CLICK = "ui.button.click"
        const val COW = "entity.cow.ambient"
        const val ZOMBIE = "entity.zombie.ambient"
    }
}
