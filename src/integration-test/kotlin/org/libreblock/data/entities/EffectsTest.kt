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

package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.registries.effects.damage.DamageEffect
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.effects.vision.VisionEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.entity.effect.EntityEffectS2CP
import org.libreblock.protocol.packets.s2c.play.entity.effect.EntityRemoveEffectS2CP
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

/** Spec entity/effects: packets, receipt, blend queries and effect particles. */
@Test(groups = ["entities"])
class EffectsTest {

    private class RecordingParticles : AbstractParticleRenderer {
        data class Spawn(val type: ResourceLocation, val position: Vec3d, val velocity: Vec3d, val data: ParticleData)

        override val random = Random(1234L)
        val spawns = mutableListOf<Spawn>()
        override fun add(particle: Particle) = Unit
        override fun spawn(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d, data: ParticleData, configure: ((Particle) -> Unit)?): Particle? {
            spawns += Spawn(type.identifier, position, Vec3d(velocity.x, velocity.y, velocity.z), data)
            return null
        }

        override fun removeAll() = spawns.clear()
    }

    /** A session with the 26.4 effect ids. */
    private fun session() = PlayPacketTestUtil.session().also {
        EntityDataLayout.load(it.registries)
        for (id in 0..40) it.registries.statusEffect[id] = CreativeTestUtil.vanilla.statusEffect[id]
    }

    private fun PlaySession.pig(id: Int = 5, position: Vec3d = Vec3d.EMPTY): Pig {
        val pig = Pig(this, registries.entityType[Pig]!!, EntityData(this), position, EntityRotation.EMPTY)
        pig.init()
        world.entities.add(id, null, pig)
        return pig
    }

    private fun PlaySession.update(hex: String) = read(this, hex, ::EntityEffectS2CP).also { it.handle(this) }
    private fun PlaySession.remove(hex: String) = read(this, hex, ::EntityRemoveEffectS2CP).also { it.handle(this) }

    fun `registry ids`() {
        val registry = CreativeTestUtil.vanilla.statusEffect
        val names = listOf(
            "speed", "slowness", "haste", "mining_fatigue", "strength", "instant_health", "instant_damage", "jump_boost", "nausea", "regeneration", "resistance",
            "fire_resistance", "water_breathing", "invisibility", "blindness", "night_vision", "hunger", "weakness", "poison", "wither", "health_boost", "absorption",
            "saturation", "glowing", "levitation", "luck", "unluck", "slow_falling", "conduit_power", "dolphins_grace", "bad_omen", "hero_of_the_village", "darkness",
            "trial_omen", "raid_omen", "wind_charged", "weaving", "oozing", "infested", "breath_of_the_nautilus", "freezing",
        )
        for ((id, name) in names.withIndex()) assertEquals(registry[id].identifier, minecraft(name))
        assertNull(registry.getOrNull(41))
        assertTrue(registry[8] === VisionEffect.Nausea)
        assertTrue(registry[36] === MovementEffect.Weaving)
        assertTrue(registry[20] === DamageEffect.HealthBoost)
    }

    fun `update packet`() {
        val session = session()
        val packet = read(session, "05 08 01 90 03 0E", ::EntityEffectS2CP)
        assertEquals(packet.entityId, 5)
        assertEquals(packet.type, VisionEffect.Nausea)
        assertEquals(packet.amplifier, 1)
        assertEquals(packet.duration, 400)
        assertFalse(packet.isAmbient)
        assertTrue(packet.showParticles)
        assertTrue(packet.showIcon)
        assertTrue(packet.blend)
        val other = read(session, "05 00 00 FF FF FF FF 0F F1", ::EntityEffectS2CP)
        assertEquals(other.duration, -1)
        assertTrue(other.isAmbient)
        assertFalse(other.showParticles || other.showIcon || other.blend)
        assertTrue(other.effect.infinite)
        assertThrows(Throwable::class.java) { read(session, "05 29 00 0A 00", ::EntityEffectS2CP) }
        assertThrows(Throwable::class.java) { read(session, "05 29", ::EntityRemoveEffectS2CP) }
    }

    fun `receipt clamps the amplifier`() {
        val session = session()
        val pig = session.pig()
        session.update("05 08 01 90 03 0E")
        val nausea = pig.effects[VisionEffect.Nausea]!!
        assertEquals(nausea.amplifier, 1)
        assertEquals(nausea.remaining, 400)
        assertTrue(nausea.showIcon && nausea.particles && !nausea.ambient)
        session.update("05 00 AC 02 0A 00")
        assertEquals(pig.effects[MovementEffect.Speed]!!.amplifier, 255)
        session.update("05 01 FF FF FF FF 0F 0A 00")
        assertEquals(pig.effects[MovementEffect.Slowness]!!.amplifier, 0)
        session.update("05 0E 00 00 00")
        assertEquals(pig.effects[VisionEffect.Blindness]!!.remaining, 0)
        pig.effects.tick()
        assertTrue(VisionEffect.Blindness in pig.effects)
        assertTrue(pig.effects[VisionEffect.Blindness]!!.endsWithin(0))
    }

    fun `unknown and non living entities are ignored`() {
        val session = session()
        session.update("07 08 01 90 03 0E")
        session.remove("07 08")
        val item = ItemEntity.build(session, session.registries.entityType[ItemEntity]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY)
        session.world.entities.add(7, null, item)
        session.update("07 08 01 90 03 0E")
        session.remove("07 08")
        val pig = session.pig(8)
        assertTrue(pig.effects.values().isEmpty())
    }

    fun `immune entity types drop the entry`() {
        val session = session()
        val pig = session.pig()
        val tags = listOf("infested", "freezing", "oozing", "regeneration", "poison", "wither", "weakness").associate { minecraft("immune_to_$it") to Tag<RegistryItem>(setOf(pig.type)) }
        session.update("05 00 00 64 00")
        session.update("05 12 00 64 00")
        assertTrue(DamageEffect.Poison in pig.effects)
        pig.effects -= DamageEffect.Poison
        session.tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(tags)))
        for (id in listOf(38, 40, 37, 9, 18, 19, 17)) session.update("05 %02X 00 64 00".format(id))
        assertEquals(pig.effects.values().map { it.type }, listOf(MovementEffect.Speed))
        session.update("05 0E 00 64 00")
        assertTrue(VisionEffect.Blindness in pig.effects)
    }

    fun `remove packet`() {
        val session = session()
        val pig = session.pig()
        session.update("05 0E 00 64 00")
        session.update("05 08 00 90 03 06")
        repeat(120) { pig.effects.tick() }
        assertEquals(pig.effectBlend(VisionEffect.Nausea, 1.0f), 1.0f)
        val packet = session.remove("05 0E")
        assertEquals(packet.entityId, 5)
        assertEquals(packet.effect, VisionEffect.Blindness)
        assertFalse(VisionEffect.Blindness in pig.effects)
        session.remove("05 08")
        assertEquals(pig.effectBlend(VisionEffect.Nausea, 1.0f), 0.0f)
        session.remove("05 08")
    }

    fun `blend flag only matters for a new effect`() {
        val session = session()
        val pig = session.pig()
        session.update("05 20 00 64 0E")
        assertEquals(pig.effectBlend(VisionEffect.Darkness, 1.0f), 0.0f)
        pig.effects.tick()
        assertEquals(pig.effectBlend(VisionEffect.Darkness, 1.0f), 12201612.0f * Math.scalb(1.0f, -28))
        assertEquals(pig.effectBlend(VisionEffect.Darkness, 0.5f), 0.022727273f, 1.0E-9f)
        session.update("05 20 01 AC 02 06")
        val darkness = pig.effects[VisionEffect.Darkness]!!
        assertEquals(darkness.amplifier, 1)
        assertEquals(darkness.remaining, 300)
        assertEquals(darkness.blend, 12201612.0f * Math.scalb(1.0f, -28))
        pig.removed = true
        assertEquals(pig.effectBlend(VisionEffect.Darkness, 0.0f), darkness.blend)

        val other = session.pig(6)
        session.update("06 20 00 64 06")
        assertEquals(other.effectBlend(VisionEffect.Darkness, 0.0f), 1.0f)
        session.update("06 08 00 14 06")
        assertEquals(other.effectBlend(VisionEffect.Nausea, 1.0f), 0.0f)
        assertEquals(other.effectBlend(VisionEffect.Blindness, 1.0f), 0.0f)
    }

    fun `spawn preparation empties the local list`() {
        val session = session()
        session.player.effects += StatusEffectInstance(MovementEffect.Speed, 0, 100.ticks)
        session::util.forceSet(SessionUtil(session))
        session.util.prepareSpawn()
        assertTrue(session.player.effects.values().isEmpty())
    }

    private fun particles(invisible: Boolean, ambient: Boolean, bound: Int) {
        val session = session()
        val recorder = RecordingParticles()
        session.world.particle = recorder
        val types = listOf("entity_effect", "infested").map { name -> session.registries.particleType[minecraft(name)] ?: ParticleType(minecraft(name)).also { session.registries.particleType.add(session.registries.particleType.size, it) } }
        val list = listOf(CodecParticleData(types[0], mapOf("color" to 0x2633EBFF)), ParticleData(types[1]))
        val pig = session.pig(position = Vec3d(1.0, 2.0, 3.0))
        assertFalse(MovementEffect.Speed in pig.effects)
        pig.tickEffectParticles()
        assertTrue(recorder.spawns.isEmpty())
        pig.data[10] = list
        pig.data[11] = ambient
        if (invisible) pig.data[0] = 0x20.toByte()
        assertFalse(MovementEffect.Speed in pig.effects)

        pig.random = Random(42L)
        val expected = Random(42L)
        val size = pig.dimensions
        var count = 0
        repeat(400) {
            pig.tickEffectParticles()
            if (expected.nextInt(bound) != 0) return@repeat
            val pick = list[expected.nextInt(2)]
            val x = 1.0 + size.x * (2.0 * expected.nextDouble() - 1.0) * 0.5
            val y = 2.0 + size.y * expected.nextDouble()
            val z = 3.0 + size.x * (2.0 * expected.nextDouble() - 1.0) * 0.5
            val spawn = recorder.spawns[count++]
            assertTrue(spawn.data === pick)
            assertEquals(spawn.type, pick.type.identifier)
            assertEquals(spawn.position, Vec3d(x, y, z))
            assertEquals(spawn.velocity, Vec3d(1.0, 1.0, 1.0))
        }
        assertEquals(recorder.spawns.size, count)
        assertTrue(count > 0)
    }

    fun `effect particles`() = particles(false, false, 4)

    fun `ambient effect particles`() = particles(false, true, 20)

    fun `invisible effect particles`() = particles(true, false, 15)

    fun `invisible ambient effect particles`() = particles(true, true, 75)
}
