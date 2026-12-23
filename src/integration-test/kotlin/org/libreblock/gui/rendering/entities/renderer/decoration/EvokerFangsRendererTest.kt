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

package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.monster.EvokerFangs
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.feature.text.name.EntityNameFeature
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.protocol.packets.s2c.play.entity.EntityEventS2CP
import org.libreblock.protocol.packets.s2c.play.entity.spawn.EntityDestroyS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.TimeSource

/** other/gaps-13: evoker fangs start event, bite progress per frame, visibility of the model, name tag and flames, removal. */
@Test(groups = ["entity_renderer", "rendering"])
class EvokerFangsRendererTest {
    private val updateName = EntityNameFeature::class.java.getDeclaredMethod("updateName").apply { setUnsafeAccessible() }

    private class Sounds : AbstractAudioPlayer {
        var count = 0
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) { count++ }
        override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) { count++ }
        override fun play(sound: SoundInstance) { count++ }
        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private class Crits : AbstractParticleRenderer {
        override val random = Random(1L)
        var count = 0
        override fun add(particle: Particle) = Unit
        override fun spawn(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d, data: ParticleData, configure: ((Particle) -> Unit)?): Particle? {
            count++
            return null
        }

        override fun removeAll() = Unit
    }

    private class Setup(val renderer: EvokerFangsRenderer, val sounds: Sounds, val crits: Crits) {
        val fangs get() = renderer.entity
        val session get() = fangs.session
    }

    private fun setup(): Setup {
        val renderer = EntityRendererTestUtil.create().create(EvokerFangs) as EvokerFangsRenderer
        val session = renderer.entity.session
        val sounds = Sounds().also { session.world.audio = it }
        val crits = Crits().also { session.world.particle = it }
        val crit = minecraft("crit")
        if (session.registries.particleType[crit] == null) session.registries.particleType.add(session.registries.particleType.size, ParticleType(crit))
        session.world.entities.add(ID, null, renderer.entity)
        renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
        renderer.name.enabled = false
        return Setup(renderer, sounds, crits)
    }

    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    private fun Setup.event(id: Int = ID) = EntityEventS2CP(session.buffer { writeInt(id); writeByte(4) }).handle(session)
    private fun Setup.remove() = EntityDestroyS2CP(session.buffer { writeVarInt(1); writeVarInt(ID) }).handle(session)
    private fun Setup.tick(count: Int = 1) = repeat(count) { fangs.forceTick() }

    /** Renders a frame at entity partial tick [a]; true when the model was submitted. */
    private fun Setup.frame(a: Double = 0.0, frozen: Boolean = false): Boolean {
        TickTimer.GAME.withResidual(a.toFloat()) {
            TickTimer.GAME.frozen = frozen
            renderer.update(TimeSource.Monotonic.markNow(), Duration.ZERO)
        }
        return renderer.opaque.draws.isNotEmpty()
    }

    private fun Setup.nameVisible(name: String = "Evoker Fangs") {
        session.language = LanguageFile("test", Namespaces.LIBREBLOCK, mutableMapOf("key" to name))
        fangs.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = true
    }

    /** The name tag of the last frame; the feature stays disabled during frames, which would build its text mesh without fonts. */
    private fun Setup.nameTag(): String? {
        renderer.name.enabled = true
        val visible = renderer.name.isVisible()
        renderer.name.enabled = false
        if (!visible) return null
        updateName.invoke(renderer.name)
        return renderer.name.text?.message
    }

    private fun Setup.onFire() {
        fangs.data[Entity.FLAGS_DATA] = fangs.data.get(Entity.FLAGS_DATA, 0x00) or 0x01
    }

    fun `created not started and never drawn before event 4`() {
        val setup = setup()
        assertFalse(setup.fangs.attackStarted)
        assertEquals(setup.fangs.life, 22)
        repeat(30) {
            setup.tick()
            assertFalse(setup.frame(0.5))
            assertEquals(setup.renderer.bite, 0.0f)
        }
        assertEquals(setup.fangs.life, 22)
    }

    fun `started at life 22 is hidden at partial 0 and drawn at partial 0_5`() {
        val setup = setup()
        setup.event()
        assertTrue(setup.fangs.attackStarted)
        assertFalse(setup.frame(0.0))
        assertTrue(setup.frame(0.5))
        assertEquals(setup.renderer.bite, 0.024999976f, 1.0E-6f)
    }

    fun `first render after a frame running one tick`() {
        val setup = setup()
        setup.event()
        setup.tick()
        assertEquals(setup.fangs.life, 21)
        assertTrue(setup.frame(0.3))
        assertEquals(setup.renderer.bite, 0.065f, 1.0E-6f)
    }

    fun `crit burst on the eighth tick and the bite done after 20`() {
        val setup = setup()
        setup.event()
        setup.tick(7)
        assertEquals(setup.crits.count, 0)
        setup.tick()
        assertEquals(setup.fangs.life, 14)
        assertEquals(setup.crits.count, 12)
        setup.tick(12)
        for (a in listOf(0.0, 0.5, 0.99)) {
            assertTrue(setup.frame(a))
            assertEquals(setup.renderer.bite, 1.0f)
        }
        setup.tick(7)
        assertEquals(setup.fangs.life, -5)
        setup.frame(0.5)
        assertEquals(setup.renderer.bite, 1.0f)
        assertFalse(setup.fangs.removed)
    }

    fun `repeated event keeps the life and plays the sound again`() {
        val setup = setup()
        setup.event()
        setup.tick()
        assertEquals(setup.sounds.count, 1)
        setup.event()
        assertEquals(setup.fangs.life, 21)
        assertTrue(setup.fangs.attackStarted)
        assertEquals(setup.sounds.count, 2)
    }

    fun `event for an unknown entity never starts a later added fangs`() {
        val renderer = EntityRendererTestUtil.create()
        val session = renderer.session
        EntityEventS2CP(session.buffer { writeInt(ID); writeByte(4) }).handle(session)
        val fangs = renderer.createEntity(EvokerFangs)
        session.world.entities.add(ID, null, fangs)
        assertFalse(fangs.attackStarted)
    }

    fun `frozen fangs use partial 1 and keep their life`() {
        val setup = setup()
        setup.event()
        setup.session.world.ticks.state(20.0f, true)
        setup.session.world.ticks.tick()
        assertTrue(setup.fangs.isFrozen)
        assertTrue(setup.frame(0.0, frozen = true))
        assertEquals(setup.renderer.bite, 0.05f, 1.0E-6f)
        assertTrue(setup.frame(0.7, frozen = true))
        assertEquals(setup.renderer.bite, 0.05f, 1.0E-6f)
        setup.session.world.ticks.reset()
    }

    fun `invisible fangs still draw their model`() {
        val setup = setup()
        setup.fangs.setInvisible(true)
        setup.event()
        setup.tick(12)
        assertEquals(setup.fangs.life, 10)
        assertFalse(setup.renderer.isHidden())
        assertTrue(setup.frame(0.0))
        assertEquals(setup.renderer.bite, 0.6f, 1.0E-6f)
    }

    fun `name tag only while the bite is nonzero`() {
        val setup = setup()
        setup.nameVisible()
        setup.frame(0.5)
        assertNull(setup.nameTag())
        setup.event()
        setup.frame(0.0)
        assertNull(setup.nameTag())
        setup.tick(22)
        assertEquals(setup.fangs.life, 0)
        assertTrue(setup.frame(0.0))
        assertEquals(setup.renderer.bite, 1.0f)
        assertEquals(setup.nameTag(), "Evoker Fangs")
    }

    fun `custom name shown when the name visible flag is set`() {
        val setup = setup()
        setup.nameVisible()
        setup.fangs.data[Entity.CUSTOM_NAME_DATA] = ChatComponent.of("Snap")
        setup.event()
        setup.tick()
        setup.frame(0.0)
        assertEquals(setup.nameTag(), "Snap")
        setup.fangs.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = false
        assertNull(setup.nameTag())
    }

    fun `display name is the type name from the language key, with team formatting`() {
        val setup = setup()
        val session = setup.session
        session.language = LanguageFile("test", Namespaces.MINECRAFT, mutableMapOf("entity.minecraft.evoker_fangs" to "Fangs"))
        val fangs = EvokerFangs(session, EntityRendererTestUtil.PIG.copy(identifier = EvokerFangs.identifier, translationKey = null), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        session.world.entities.add(ID + 1, UUID(2L, 2L), fangs)
        assertEquals(fangs.displayName.message, "Fangs")
        val red = Team("red", TeamFormatting(TextComponent("red"), prefix = TextComponent("[R] ")))
        session.scoreboard.teams[red.name] = red
        session.scoreboard.join(red, UUID(2L, 2L).toString())
        assertEquals(fangs.displayName.message, "[R] Fangs")
    }

    fun `flames are drawn whatever the bite`() {
        val setup = setup()
        setup.onFire()
        assertTrue(EntityLight.flame(setup.fangs))
        assertFalse(setup.frame(0.5))
        assertTrue(setup.renderer.flame.isVisible())
        setup.event()
        setup.tick(21)
        assertEquals(setup.fangs.life, 1)
        assertTrue(setup.frame(0.5))
        assertEquals(setup.renderer.bite, 1.0f)
        assertTrue(EntityLight.flame(setup.fangs))
        assertTrue(setup.renderer.flame.isVisible())
    }

    fun `no shadow and no leash`() {
        val setup = setup()
        assertEquals(setup.renderer.shadowRadius, 0.0f)
        assertNull(setup.fangs.attachment.leashHolder)
    }

    fun `below world discard`() {
        val setup = setup()
        val minY = setup.session.world.dimension.minY
        setup.fangs.forceTeleport(Vec3d(0.0, minY - 64.0, 0.0))
        setup.tick()
        assertFalse(setup.fangs.removed)
        setup.fangs.forceTeleport(Vec3d(0.0, minY - 65.0, 0.0))
        setup.tick()
        assertTrue(setup.fangs.removed)
    }

    /** Statement 7: the 26.4 server timeline of fangs with warmup [warmup] spawned in server tick [spawn]. */
    private fun server(spawn: Int, warmup: Int) = mapOf("add" to spawn, "event" to spawn + warmup + 1, "damage" to spawn + warmup + 8, "remove" to spawn + warmup + 23)

    fun `server timelines`() {
        assertEquals(server(100, 0), mapOf("add" to 100, "event" to 101, "damage" to 108, "remove" to 123))
        assertEquals(server(100, 15)["event"], 116)
        assertEquals(server(100, 15)["remove"], 138)
    }

    /**
     * Statement 5.2: the removal is handled 22 ticks of time after event 4; with [k] ticks in the event frame and [removalTicks] in the removal frame
     * the fangs ran 22 + k − k' ticks. Returns the life at the removal and whether the states n = 20 to 22 rendered at zero size.
     */
    private fun follow(k: Int, removalTicks: Int, timeline: Map<String, Int> = server(100, 0)): Pair<Int, Boolean> {
        val setup = setup()
        setup.event()
        var zero = true
        repeat(timeline["remove"]!! - timeline["event"]!! + k - removalTicks) {
            setup.tick()
            val n = it + 1
            setup.frame(0.0)
            if (n >= 20) zero = zero && setup.renderer.bite == 1.0f else assertTrue(setup.renderer.bite < 1.0f)
        }
        val life = setup.fangs.life
        setup.remove()
        assertNull(setup.session.world.entities[ID])
        return life to zero
    }

    fun `steady client without ticks in the event frame`() {
        assertEquals(follow(0, 0), 0 to true)
    }

    fun `steady client with one tick in the event frame`() {
        assertEquals(follow(1, 1), 0 to true)
        assertEquals(follow(1, 1, server(100, 15)), 0 to true)
    }

    fun `removal frame running one tick more`() {
        assertEquals(follow(0, 1), 1 to true)
    }

    fun `player tracking after the event sees a never started fangs`() {
        val setup = setup()
        repeat(30) {
            setup.tick()
            assertFalse(setup.frame(0.5))
        }
        assertEquals(setup.sounds.count, 0)
        assertEquals(setup.crits.count, 0)
        setup.remove()
        assertNull(setup.session.world.entities[ID])
    }

    private companion object {
        const val ID = 9001
    }
}
