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

package org.libreblock.protocol.packets.s2c.play

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.world.PopupScreen
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.data.SoundCategories
import org.libreblock.data.chat.ChatNarrator
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.chat.message.ChatMessage
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.ByteBuffer
import java.util.*
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Game events 0, 5, 6, 9, 10, 11 and 12 of other/gaps-7 Part 7; the local player stands at (0, 64, 0). */
@Test(groups = ["protocol"])
class RemainingGameEventsTest {
    private val names = listOf(
        "no_respawn_block", "rain_stop", "rain_start", "gamemode_change", "win_game", "demo_event", "arrow_hit_player",
        "rain_gradient_set", "thunder_gradient_set", "pufferfish_sting", "elder_guardian_effect", "immediate_respawn", "limited_crafting", "level_chunks_load_start",
    )

    private class Counting(seed: Long) : Random(seed) {
        val draws = mutableListOf<Int>()
        override fun nextInt(bound: Int): Int = super.nextInt(bound).also { draws += bound }
        override fun nextLong(): Long = super.nextLong().also { draws += -1 }
    }

    private class Setup(val session: PlaySession, val particles: LevelEventTestUtil.Recorder, val audio: LevelEventTestUtil.Audio, val shared: Counting, val seeds: Counting)

    private fun setup(session: PlaySession = LevelEventTestUtil.session()): Setup {
        val (particles, audio) = LevelEventTestUtil.setup(session)
        names.forEachIndexed { id, name -> session.registries.gameEvent.addItem(minecraft(name), id) }
        session.registries.particleType.add(null, ParticleType(minecraft("elder_guardian")))
        session.world.loaded = true
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        val shared = Counting(1)
        val seeds = Counting(2)
        LevelEventTestUtil.setRandom(session, shared)
        session.world::soundSeeds.forceSet(seeds)
        return Setup(session, particles, audio, shared, seeds)
    }

    private fun Setup.event(id: Int, value: Float) = GameEventS2CP(PlayInByteBuffer(byteArrayOf(id.toByte()) + ByteBuffer.allocate(4).putFloat(value).array(), session)).handle(session)

    fun `event 0 shows the spawn message`() = setup(PlayPacketTestUtil.session()).run {
        val messages = mutableListOf<ChatMessage>()
        session.chat.attach(onMessage = { messages += it })
        event(0, 0.0f)
        assertEquals(messages.single().text.message, session.language.forceTranslate(minecraft("block.minecraft.spawn.not_valid")).message)
    }

    fun `event 6 plays the arrow hit at the eyes`() = setup().run {
        event(6, 0.0f)
        val sound = audio.played.single()
        assertEquals(sound.sound, minecraft("entity.arrow.hit_player"))
        assertEquals(sound.position, Vec3d(0.0, 64.0 + 1.62f.toDouble(), 0.0))
        assertEquals(sound.category, SoundCategories.PLAYER)
        assertEquals(sound.volume, 0.18f)
        assertEquals(sound.pitch, 0.45f)
        assertEquals(seeds.draws, listOf(-1))
        assertTrue(shared.draws.isEmpty())
    }

    fun `event 9 stings at the feet`() = setup().run {
        event(9, 0.0f)
        val sound = audio.played.single()
        assertEquals(sound.sound, minecraft("entity.puffer_fish.sting"))
        assertEquals(sound.position, Vec3d(0.0, 64.0, 0.0))
        assertEquals(sound.category, SoundCategories.NEUTRAL)
        assertEquals(sound.volume, 1.0f)
        assertEquals(sound.pitch, 1.0f)
        assertTrue(shared.draws.isEmpty())
    }

    fun `event 10 curses only for a rounded 1`() {
        for ((value, curse) in listOf(0.0f to false, 0.49f to false, 0.5f to true, 1.49f to true, 1.5f to false)) setup().run {
            event(10, value)
            val particle = particles.spawns.single()
            assertEquals(particle.type, minecraft("elder_guardian"))
            assertEquals(particle.position, Vec3d(0.0, 64.0, 0.0))
            assertEquals(particle.velocity, Vec3d.EMPTY)
            assertEquals(audio.played.map { it.sound }, if (curse) listOf(minecraft("entity.elder_guardian.curse")) else emptyList(), "v = $value")
            if (curse) assertEquals(audio.played.single().category, SoundCategories.HOSTILE)
        }
    }

    fun `event 10 with decreased particles draws once from the shared source`() = setup().run {
        session.profiles.particle.status = ParticleStatuses.DECREASED
        event(10, 1.0f)
        assertEquals(shared.draws, listOf(3))
        assertEquals(particles.spawns.size, 1)
        assertEquals(seeds.draws, listOf(-1))
    }

    fun `event 10 with all or minimal particles makes no draw`() {
        for (status in listOf(ParticleStatuses.ALL, ParticleStatuses.MINIMAL)) setup().run {
            session.profiles.particle.status = status
            event(10, 0.0f)
            assertEquals(particles.spawns.size, 1)
            assertTrue(shared.draws.isEmpty())
        }
    }

    fun `event 11 shows the death screen only for zero`() {
        for ((value, shown) in listOf(0.0f to true, -0.0f to true, 0.5f to false, 1.0f to false, Float.NaN to false)) setup().run {
            session.player.showDeathScreen = !shown
            event(11, value)
            assertEquals(session.player.showDeathScreen, shown, "v = $value")
        }
    }

    fun `event 12 sets limited crafting only for one`() {
        for ((value, limited) in listOf(1.0f to true, 0.99f to false, 2.0f to false)) setup().run {
            session.player.limitedCrafting = !limited
            event(12, value)
            assertEquals(session.player.limitedCrafting, limited, "v = $value")
        }
    }

    fun `event 5 with another value does nothing`() = setup().run {
        event(5, 101.5f)
        assertTrue(audio.played.isEmpty())
        assertTrue(particles.spawns.isEmpty())
        assertFalse(shared.draws.isNotEmpty())
    }

    fun `event 5 zero opens the demo popup with only the later button`() {
        LibreBlockSIT.setup(); LibreBlockPropertiesLoader.load(); IntegratedLanguage.load("en_us")
        val client = Client(createProfiles().apply { controls.pauseOnLostFocus = false })
        val instance = Client::class.java.getDeclaredField("instance").apply { isAccessible = true }
        instance.set(null, client)
        try {
            client.start(audio = false, assets = false)
            val context = client.context; val gui = context.renderer[GUIRenderer]!!.gui
            val session = PlayPacketTestUtil.session()
            session::sessionId.forceSet(UUID.randomUUID()); session::util.forceSet(SessionUtil(session))
            session::assets.forceSet(AssetsLoader.create(session.profiles.resources, session.version)); session.assets.load(); session::error.forceSet(DataObserver(null))
            client.enterPlay(session)
            setup(session).event(5, 0.0f); awaitFrames(context, 2)
            var screen: PopupScreen? = null
            context.rendering.runOnRenderThread { screen = gui.screens.filterIsInstance<PopupScreen>().singleOrNull() }
            val popup = screen!!
            fun t(key: String) = session.language.forceTranslate(minecraft(key))
            assertEquals(popup.title.message, t("demo.help.title").message)
            val message = popup.message.chatComponent.plain
            assertTrue(message.contains(t("demo.help.movementMouse").plain)); assertTrue(message.contains(t("demo.help.fullWrapped").plain))
            assertEquals(popup.buttons.size, 1); assertEquals(popup.buttons.single().textElement.chatComponent.message, t("demo.help.later").message)
            context.rendering.runOnRenderThread { popup.buttons.single().submit() }; awaitFrames(context, 2)
            context.rendering.runOnRenderThread { assertTrue(gui.screens.none { it is PopupScreen }) }
            assertEquals(context.window.cursorMode, CursorModes.DISABLED)
        } finally { client.stop(); instance.set(null, null) }
    }

    private fun awaitFrames(context: RenderContext, frames: Int = 2) {
        val start = context.renderStats.totalFrames
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (context.renderStats.totalFrames < start + frames) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $frames frames" }
            Thread.sleep(20)
        }
    }

    fun `event 5 hints post client messages and queued narration`() = setup(PlayPacketTestUtil.session()).run {
        val messages = mutableListOf<ChatMessage>()
        val spoken = mutableListOf<Pair<String, Boolean>>()
        session.chat.attach(onMessage = { messages += it })
        session.profiles.gui.chat.narrator = NarratorModes.ALL
        session.chat.narrator.speaker = ChatNarrator.Speaker { text, interrupt, _ -> spoken += text to interrupt }
        session.language = object : Translator {
            override fun template(key: ResourceLocation?) = mapOf(
                "demo.help.movement" to "move",
                "demo.help.jump" to "jump",
                "demo.help.inventory" to "inventory",
                "demo.day.6" to "screenshot",
            )[key?.path]

            override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?): ChatComponent? = null
        }
        for (value in listOf(101f, 102f, 103f, 104f)) event(5, value)
        assertEquals(messages.map { it.text.plain }, listOf("move", "jump", "inventory", "screenshot"))
        assertEquals(spoken.map { it.first }, messages.map { it.text.plain })
        assertTrue(spoken.none { it.second })
    }
}
