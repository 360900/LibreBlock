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

package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.damage.DamageSource
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.IronGolem
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.hoglin.Hoglin
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.monster.Creaking
import org.libreblock.data.entities.entities.monster.EvokerFangs
import org.libreblock.data.entities.entities.monster.Guardian
import org.libreblock.data.entities.entities.monster.raid.Evoker
import org.libreblock.data.entities.entities.monster.raid.Ravager
import org.libreblock.data.entities.entities.monster.raid.SpellcasterIllager
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.entities.entities.projectile.Arrow
import org.libreblock.data.entities.entities.projectile.FireworkRocketEntity
import org.libreblock.data.entities.entities.projectile.IceBall
import org.libreblock.data.entities.entities.projectile.ThrowableItemProjectile
import org.libreblock.data.entities.entities.projectile.ThrownEgg
import org.libreblock.data.entities.entities.projectile.ThrownSnowball
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.entities.entities.vehicle.SpawnerMinecart
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.entities.event.EntityEventHandler
import org.libreblock.data.entities.event.EntityEvents
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.damage.DamageType
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.PendingAudio
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.data.world.particle.PendingParticles
import org.libreblock.gui.rendering.gui.hud.TotemActivation
import org.libreblock.gui.rendering.particle.types.FireworkSparkParticle
import org.libreblock.gui.rendering.particle.types.FireworkStarterParticle
import org.libreblock.gui.rendering.particle.types.FlashParticle
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.particle.types.TrackingEmitter
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.network.session.play.tick.Ticks
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.s2c.play.entity.EntityAnimationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.SwingAnimationS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.util.math.SineTable
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import java.util.UUID

@Test(groups = ["entity"])
class CombatVisualsTest {

    private class RecordingAudio : AbstractAudioPlayer {
        data class Call(
            val sound: ResourceLocation,
            val position: Vec3d?,
            val category: SoundCategories,
            val volume: Float,
            val pitch: Float,
            val attenuation: SoundAttenuation,
            val delay: Int,
            val seed: Long?,
        )
        val calls = mutableListOf<Call>()
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            calls += Call(sound, position, category, volume, pitch, SoundAttenuation.LINEAR, 0, seed)
        }
        override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) {
            calls += Call(sound, position, category, volume, pitch, attenuation, delay, seed)
        }
        override fun play(sound: SoundInstance) {
            calls += Call(sound.sound, sound.position, sound.category, sound.volume, sound.pitch, sound.attenuation, 0, null)
        }
        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private class RecordingParticles : AbstractParticleRenderer {
        data class Spawn(val type: ResourceLocation, val position: Vec3d, val velocity: Vec3d, val data: ParticleData)
        override val random = Random(1234L)
        val spawns = mutableListOf<Spawn>()
        val added = mutableListOf<Particle>()
        override fun add(particle: Particle) {
            added += particle
        }
        override fun spawn(session: PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d, data: ParticleData, configure: ((Particle) -> Unit)?): Particle? {
            spawns += Spawn(type.identifier, position, Vec3d(velocity.x, velocity.y, velocity.z), data)
            return null
        }
        override fun removeAll() {
            spawns.clear()
            added.clear()
        }
    }

    private fun prepareSession(worldSize: Int = 0): Pair<PlaySession, RecordingParticles> {
        val session = SessionTestUtil.createSession(worldSize)
        EntityDataLayout.load(session.registries)
        val particles = RecordingParticles()
        session.world.particle = particles
        for (name in listOf("poof", "crit", "enchanted_hit", "totem_of_undying", "entity_effect", "item", "block", "firework", "flash", "smoke", "heart", "angry_villager", "happy_villager", "splash", "witch", "portal", "bubble", "explosion_emitter")) {
            val id = minecraft(name)
            if (session.registries.particleType[id] == null) {
                session.registries.particleType.add(session.registries.particleType.size, ParticleType(id))
            }
        }
        return session to particles
    }

    private fun <T : Entity> spawn(session: PlaySession, entity: T, id: Int? = null): T {
        entity.init()
        if (id != null) {
            session.world.entities.add(id, null, entity)
        }
        return entity
    }

    private fun entityType(session: PlaySession, name: String, width: Float? = null, height: Float? = null, eyeHeight: Float? = null): EntityType {
        val base = session.registries.entityType[minecraft(name)] ?: EntityType(minecraft(name), null, width ?: 0.6f, height ?: 1.8f, emptyMap(), Pig, eyeHeight = eyeHeight ?: 1.62f)
        if (width == null && height == null && eyeHeight == null) return base
        return base.copy(width = width ?: base.width, height = height ?: base.height, eyeHeight = eyeHeight ?: base.eyeHeight)
    }

    private fun itemOf(session: PlaySession, name: String): Item =
        session.registries.item[minecraft(name)] ?: object : Item(minecraft(name)) {}

    fun `red overlay conditions for living, ender dragon, and creaking`() {
        val (session, _) = prepareSession()
        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        assertFalse(pig.redOverlay)
        pig.hurtTime = 5
        assertTrue(pig.redOverlay)
        pig.hurtTime = 0
        pig.deathTime = 1
        assertTrue(pig.redOverlay)

        val dragon = spawn(session, EnderDragon(session, entityType(session, "ender_dragon"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        dragon.deathTime = 10
        assertFalse(dragon.redOverlay)
        dragon.hurtTime = 1
        assertTrue(dragon.redOverlay)

        val creakingData = EntityData(session)
        val creaking = spawn(session, Creaking(session, entityType(session, "creaking"), creakingData, Vec3d.EMPTY, EntityRotation.EMPTY))
        creaking.hurtTime = 5
        assertTrue(creaking.redOverlay)
        val tearingDownIdx = session.registries.entityDataIndexMap.entries.first { it.key.names.contains("CREAKING_TEARING_DOWN") }.value
        creakingData[tearingDownIdx] = true
        assertFalse(creaking.redOverlay)
    }

    fun `damage event sets timers, walk speed, and plays hurt sound only for local player`() {
        val (session, _) = prepareSession()
        val audio = RecordingAudio()
        session.world.audio = audio
        val fire = DamageType(minecraft("on_fire"), 0.1, "onFire", "when_caused_by_living_non_player", "burning")

        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        var draws = 0
        pig.random = object : Random() {
            override fun nextFloat(): Float {
                draws++
                return 0.5f
            }
        }
        pig.onDamageEvent(DamageSource(fire))
        assertEquals(pig.walk.speed, 1.5f)
        assertEquals(pig.damageCooldown, 20)
        assertEquals(pig.hurtDuration, 10)
        assertEquals(pig.hurtTime, 10)
        assertEquals(draws, 2)
        assertTrue(audio.calls.isEmpty())

        session.player.onDamageEvent(DamageSource(fire))
        assertEquals(audio.calls.size, 1)
        assertEquals(audio.calls[0].sound, minecraft("entity.player.hurt_on_fire"))
        assertEquals(audio.calls[0].category, SoundCategories.PLAYER)
        assertEquals(audio.calls[0].volume, 1.0f)
    }

    fun `hurt animation packet on living, player, boat, and minecart`() {
        val (session, _) = prepareSession()
        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        pig.animateHurt(45.0f)
        assertEquals(pig.hurtTime, 10)
        assertEquals(pig.hurtDuration, 10)
        assertEquals(pig.hurtDirection, 0.0f)

        val player = spawn(session, RemotePlayerEntity(session, entityType(session, "player"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("p")))
        player.animateHurt(45.0f)
        assertEquals(player.hurtTime, 10)
        assertEquals(player.hurtDuration, 10)
        assertEquals(player.hurtDirection, 45.0f)

        val minecart = spawn(session, Minecart(session, entityType(session, "minecart"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        minecart.shakingDirection = 1
        minecart.shakingMultiplier = 5.0f
        minecart.animateHurt(0.0f)
        assertEquals(minecart.shakingDirection, -1)
        assertEquals(minecart.shakingPower, 10)
        assertEquals(minecart.shakingMultiplier, 55.0f)

        minecart.shakingPower = 1
        minecart.shakingMultiplier = 10.0f
        minecart.shakingDirection = 1
        assertEquals(minecart.wobbleRotation(0.0f), 0.8414514f, 1.0E-6f)

        val boat = spawn(session, Boat(session, entityType(session, "oak_boat"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        boat.hitDirection = 1
        boat.damageTaken = 5.0f
        boat.animateHurt(0.0f)
        assertEquals(boat.hitDirection, -1)
        assertEquals(boat.timeSinceLastHit, 10)
        assertEquals(boat.damageTaken, 55.0f)
    }

    fun `set health packet vectors on local player`() {
        run {
            val (session, _) = prepareSession()
            val p = session.player
            p.resetCombatStateForSpawn()
            p.applySetHealth(16.0f, 20, 5.0f)
            assertEquals(p.healthCondition.hp, 16.0f)
            assertTrue(p.healthReceived)
            assertEquals(p.hurtTime, 0)

            p.applySetHealth(14.0f, 20, 5.0f)
            assertEquals(p.healthCondition.hp, 14.0f)
            assertEquals(p.lastHurt, 2.0f)
            assertEquals(p.damageCooldown, 20)
            assertEquals(p.hurtTime, 10)
            assertEquals(p.hurtDuration, 10)
        }
        run {
            val (session, _) = prepareSession()
            val p = session.player
            p.resetCombatStateForSpawn()
            p.applySetHealth(25.0f, 20, 5.0f)
            assertEquals(p.healthCondition.hp, 20.0f)
            assertEquals(p.hurtTime, 0)

            p.applySetHealth(18.0f, 20, 5.0f)
            assertEquals(p.healthCondition.hp, 18.0f)
            assertEquals(p.lastHurt, 2.0f)
            assertEquals(p.damageCooldown, 20)
            assertEquals(p.hurtTime, 10)
        }
        run {
            val (session, _) = prepareSession()
            val p = session.player
            p.resetCombatStateForSpawn()
            p.applySetHealth(20.0f, 20, 5.0f)
            p.applySetHealth(25.0f, 20, 5.0f)
            assertEquals(p.healthCondition.hp, 20.0f)
            assertEquals(p.damageCooldown, 10)
            assertEquals(p.hurtTime, 0)
        }
        run {
            val (session, _) = prepareSession()
            val p = session.player
            p.resetCombatStateForSpawn()
            p.applySetHealth(5.0f, 20, 5.0f)
            p.applySetHealth(-3.0f, 20, 5.0f)
            assertEquals(p.healthCondition.hp, 0.0f)
            assertEquals(p.lastHurt, 8.0f)
            assertEquals(p.damageCooldown, 20)
            assertEquals(p.hurtTime, 10)
        }
        run {
            val (session, _) = prepareSession()
            val p = session.player
            p.resetCombatStateForSpawn()
            p.applySetHealth(10.0f, 20, 5.0f)
            p.applySetHealth(Float.NaN, 20, 5.0f)
            assertTrue(p.healthCondition.hp.isNaN())
            assertTrue(p.lastHurt.isNaN())
            assertEquals(p.damageCooldown, 20)
            assertEquals(p.hurtTime, 10)
        }
    }

    fun `shield blocking delay, third-person block pose, and head-body yaw clamp`() {
        val (session, _) = prepareSession()
        val p = session.player
        val shield = ItemStack(itemOf(session, "shield"))
        p.equipment[EquipmentSlots.MAIN_HAND] = shield
        p.using = ItemUsing(Hands.MAIN, shield, 72000).apply { tick = 4 }
        assertFalse(p.isBlocking)
        assertEquals(p.armPose(Hands.MAIN), Avatar.ArmPose.BLOCK)
        assertEquals(p.maxBodyDifference, 50.0f)

        p.using = ItemUsing(Hands.MAIN, shield, 72000).apply { tick = 5 }
        assertTrue(p.isBlocking)
        assertEquals(p.armPose(Hands.MAIN), Avatar.ArmPose.BLOCK)
        assertEquals(p.maxBodyDifference, 15.0f)
    }

    fun `entity event 47 slot item break vector`() {
        val (session, particles) = prepareSession()
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        val pig = spawn(session, Pig(session, entityType(session, "pig", 0.9f, 0.9f, 1.62f), EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation(0.0f, 90.0f)))
        pig.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(itemOf(session, "stone"))
        pig.random = object : Random() {
            override fun nextFloat(): Float = 0.5f
        }
        EntityEventHandler.handle(session, pig, 47)
        assertEquals(particles.spawns.size, 5)
        val first = particles.spawns[0]
        assertEquals(first.type, minecraft("item"))
        assertEquals(first.position.x, 0.0)
        assertEquals(first.position.y, 65.02, 1.0E-4)
        assertEquals(first.position.z, -0.6)
        assertEquals(first.velocity.x, 0.0)
        assertEquals(first.velocity.y, 0.05)
        assertEquals(first.velocity.z, 0.15, 1.0E-5)
    }

    /** Entity event ids that no longer carry a damage event hurt neither a mob nor a player. */
    fun `unassigned entity events leave the hurt state alone`() {
        EntityEvents.load()
        val (session, _) = prepareSession()
        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        val player = spawn(session, RemotePlayerEntity(session, entityType(session, "player"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("Dummy")))
        for (entity in listOf(pig, player)) for (id in intArrayOf(29, 30, 33, 36, 37, 43, 44, 57)) {
            EntityEventHandler.handle(session, entity, id)
            assertEquals(entity.hurtTime, 0, "event $id on ${entity.type.identifier}")
        }
    }

    /** A totem used while the session's rendering is still being prepared: its emitter and sound are held and handed over on attaching, not dropped. */
    fun `entity event 35 before the renderer and audio player are attached`() {
        val (session, particles) = prepareSession()
        val pendingParticles = PendingParticles()
        val pendingAudio = PendingAudio()
        session.world.particle = pendingParticles
        session.world.audio = pendingAudio
        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY))
        EntityEventHandler.handle(session, pig, 35)
        assertEquals(pendingParticles.size, 1)
        assertEquals(pendingAudio.size, 1)

        val audio = RecordingAudio()
        pendingParticles.attach(particles)
        pendingAudio.attach(audio)
        assertEquals((particles.added.single() as TrackingEmitter).entity, pig)
        assertEquals(audio.calls.map { it.sound }, listOf(minecraft("item.totem.use")))
        assertEquals(audio.calls[0].position, Vec3d(0.0, 64.0, 0.0))
        assertEquals(pendingParticles.size, 0)
        assertEquals(pendingAudio.size, 0)

        EntityEventHandler.handle(session, pig, 35)
        assertEquals(particles.added.size, 2)
        assertEquals(audio.calls.size, 2)
    }

    /** Spawns while the rendering is prepared are held as requests: the particles are only created once the renderer, and the models their sprites come from, are attached. */
    fun `entity event 47 before the renderer is attached spawns once attached`() {
        val (session, particles) = prepareSession()
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        val pending = PendingParticles()
        session.world.particle = pending
        val pig = spawn(session, Pig(session, entityType(session, "pig", 0.9f, 0.9f, 1.62f), EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation(0.0f, 90.0f)))
        pig.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(itemOf(session, "stone"))
        pig.random = object : Random() {
            override fun nextFloat(): Float = 0.5f
        }
        EntityEventHandler.handle(session, pig, 47)
        assertEquals(pending.size, 5)
        assertEquals(particles.spawns.size, 0)

        pending.attach(particles)
        assertEquals(particles.spawns.size, 5)
        assertEquals(particles.spawns[0].type, minecraft("item"))
        assertEquals(particles.spawns[0].position.y, 65.02, 1.0E-4)
        assertEquals(particles.spawns[0].velocity.z, 0.15, 1.0E-5)
    }

    fun `slot item break plays the default break sound of the item`() {
        val (session, _) = prepareSession()
        val audio = RecordingAudio()
        session.world.audio = audio
        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY))
        val expected = listOf("shield" to "item.shield.break", "stone" to "entity.item.break", "iron_pickaxe" to "entity.item.break")
        for ((item, sound) in expected) {
            audio.calls.clear()
            pig.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(itemOf(session, item))
            EntityEventHandler.handle(session, pig, 47)
            assertEquals(audio.calls.map { it.sound }, listOf(minecraft(sound)), item)
            assertEquals(audio.calls[0].volume, 0.8f)
        }
        audio.calls.clear()
        pig.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(itemOf(session, "shield"), components = ItemComponents(removed = setOf(minecraft("break_sound"))))
        EntityEventHandler.handle(session, pig, 47)
        assertEquals(audio.calls, emptyList<Any>())
    }

    fun `ravager stun tick and roar event vectors`() {
        val (session, particles) = prepareSession()
        val ravagerType = entityType(session, "ravager", 1.95f, 2.2f, 1.9f)
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        val ravager = spawn(session, Ravager(session, ravagerType, EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation(90.0f, 0.0f)), id = 10)
        ravager.random = object : Random() {
            override fun nextInt(bound: Int): Int = 0
            override fun nextDouble(): Double = 0.5
        }
        ravager.bodyYaw = 90.0f
        EntityEventHandler.handle(session, ravager, 39)
        assertEquals(ravager.stunned, 40)
        ravager.tick()
        assertEquals(ravager.stunned, 39)
        assertEquals(particles.spawns.size, 1)
        val p = particles.spawns[0]
        assertEquals(p.type, minecraft("entity_effect"))
        assertEquals(p.position.x, -1.950000047683714, 1.0E-9)
        assertEquals(p.position.y, 65.90000004768372, 1.0E-9)
        assertEquals(p.position.z, -8.523721e-8, 1.0E-9)

        particles.spawns.clear()
        ravager.random = Random(1L)
        session.player.forceTeleport(Vec3d(2.0, 64.0, 0.0))
        session.player.physics.velocity.clear()
        session.world.entities.add(1, null, session.player)
        EntityEventHandler.handle(session, ravager, 69)
        assertEquals(particles.spawns.count { it.type == minecraft("poof") }, 40)
        assertEquals(session.player.physics.velocity.x, 2.0, 1.0E-6)
        assertEquals(session.player.physics.velocity.y, 0.2, 1.0E-6)
        assertEquals(session.player.physics.velocity.z, 0.0, 1.0E-6)
    }

    fun `totem activation tick gating for frozen, step ticks, and paused`() {
        val (session, _) = prepareSession()
        val totemStack = ItemStack(itemOf(session, "totem_of_undying"))
        val totem = session.player.totemActivation

        totem.activate(totemStack, 0.0f, 0.0f, remainingTicks = 20)
        session.world.ticks.state(20.0f, true)
        session.world.ticks.tick()
        totem.tick(paused = false, levelRunsNormally = session.world.runsNormally)
        assertEquals(totem.remainingTicks, 20)
        assertEquals(TotemActivation.worldPartialTick(session.world.ticks.frozen, session.world.ticks.steps, false, 0.3f, 0.3f), 1.0f)

        session.world.ticks.step(1)
        session.world.ticks.tick()
        totem.tick(paused = false, levelRunsNormally = session.world.runsNormally)
        assertEquals(totem.remainingTicks, 19)

        totem.activate(totemStack, 0.0f, 0.0f, remainingTicks = 20)
        session.world.ticks.state(20.0f, false)
        session.world.ticks.tick()
        totem.tick(paused = true, levelRunsNormally = session.world.runsNormally)
        assertEquals(totem.remainingTicks, 20)
    }

    fun `arrow potion burst event 0 vectors`() {
        val (session, particles) = prepareSession()
        val arrowData = EntityData(session)
        arrowData[Arrow.EFFECT_COLOR_DATA] = 0x00FF8040
        val arrow = spawn(session, Arrow(session, entityType(session, "arrow", 0.5f, 0.5f, 0.13f), arrowData, Vec3d.EMPTY, EntityRotation.EMPTY))
        EntityEventHandler.handle(session, arrow, 0)
        assertEquals(particles.spawns.size, 20)
        val first = particles.spawns[0]
        assertEquals(first.type, minecraft("entity_effect"))
        assertEquals(first.velocity, Vec3d.EMPTY)
        val color = (first.data as CodecParticleData).values["color"] as Int
        assertEquals(color ushr 24, 0xFF)
        assertEquals(((color shr 16) and 0xFF) / 255.0f, 1.0f, 1.0E-6f)
        assertEquals(((color shr 8) and 0xFF) / 255.0f, 128.0f / 255.0f, 1.0E-6f)
        assertEquals((color and 0xFF) / 255.0f, 64.0f / 255.0f, 1.0E-6f)

        particles.spawns.clear()
        arrowData[Arrow.EFFECT_COLOR_DATA] = -1
        EntityEventHandler.handle(session, arrow, 0)
        assertTrue(particles.spawns.isEmpty())
    }

    fun `firework empty color list defaults to 0x1E1B1B for sparks and flash`() {
        val (session, particles) = prepareSession()
        val components = ItemComponents(
            added = mapOf(
                minecraft("fireworks") to mapOf(
                    "flight_duration" to 1,
                    "explosions" to listOf(
                        mapOf(
                            "shape" to 0,
                            "colors" to emptyList<Int>(),
                            "fade_colors" to emptyList<Int>(),
                            "has_trail" to false,
                            "has_twinkle" to false,
                        ),
                    ),
                ),
            ),
        )
        val rocketStack = ItemStack(itemOf(session, "firework_rocket"), components = components)
        val rocketData = EntityData(session)
        rocketData[FireworkRocketEntity.ITEM_DATA] = rocketStack
        val rocket = spawn(session, FireworkRocketEntity(session, entityType(session, "firework_rocket"), rocketData, Vec3d.EMPTY, EntityRotation.EMPTY))
        EntityEventHandler.handle(session, rocket, 17)
        val starter = particles.added.single() as FireworkStarterParticle
        starter.tick()

        val sparks = particles.added.filterIsInstance<FireworkSparkParticle>()
        assertTrue(sparks.isNotEmpty())
        for (spark in sparks) {
            assertEquals(spark.red, 30.0f / 255.0f, 1.0E-6f)
            assertEquals(spark.green, 27.0f / 255.0f, 1.0E-6f)
            assertEquals(spark.blue, 27.0f / 255.0f, 1.0E-6f)
            assertNull(spark.fade)
        }
        val flash = particles.added.filterIsInstance<FlashParticle>().single()
        assertEquals(flash.red, 30.0f / 255.0f, 1.0E-6f)
        assertEquals(flash.green, 27.0f / 255.0f, 1.0E-6f)
        assertEquals(flash.blue, 27.0f / 255.0f, 1.0E-6f)
    }

    fun `honey slide event 53 exception on four entity types vs pig`() {
        val (session, particles) = prepareSession()
        val snowball = spawn(session, ThrownSnowball(session, entityType(session, "snowball"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        val egg = spawn(session, ThrownEgg(session, entityType(session, "egg"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        val spawnerCart = spawn(session, SpawnerMinecart(session, entityType(session, "spawner_minecart"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        val iceBall = spawn(session, IceBall(session, entityType(session, "ice_ball"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))

        for (e in listOf(snowball, egg, spawnerCart, iceBall)) {
            EntityEventHandler.handle(session, e, 53)
        }
        assertTrue(particles.spawns.isEmpty())

        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        EntityEventHandler.handle(session, pig, 53)
        assertEquals(particles.spawns.size, 5)
        for (s in particles.spawns) {
            assertEquals(s.type, minecraft("block"))
            assertTrue(s.data is BlockParticleData)
        }
    }

    fun `event 4 rng draws on hoglin vs iron golem`() {
        val (session, _) = prepareSession()
        val audio = RecordingAudio()
        session.world.audio = audio

        val hoglin = spawn(session, Hoglin(session, entityType(session, "hoglin"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        val hoglinFloats = floatArrayOf(0.3f, 0.1f, 0.7f)
        var hi = 0
        hoglin.random = object : Random() {
            override fun nextFloat(): Float = hoglinFloats[hi++]
        }
        EntityEventHandler.handle(session, hoglin, 4)
        assertEquals(hoglin.attackTicks, 10)
        assertTrue(audio.calls.isEmpty())
        assertEquals(hoglin.random.nextFloat(), 0.7f)

        val golem = spawn(session, IronGolem(session, entityType(session, "iron_golem"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        val golemFloats = floatArrayOf(0.3f)
        var gi = 0
        golem.random = object : Random() {
            override fun nextFloat(): Float = golemFloats[gi++]
        }
        EntityEventHandler.handle(session, golem, 4)
        assertEquals(golem.attackTicks, 10)
        assertTrue(audio.calls.isEmpty())
        assertEquals(golem.random.nextFloat(), 0.3f)
    }

    fun `packet handling error disconnects for invalid entity types and empty snowball`() {
        val (session, _) = prepareSession()

        // Empty snowball on event 3 -> PacketHandleException
        val snowballData = EntityData(session)
        val snowball = spawn(session, ThrownSnowball(session, entityType(session, "snowball"), snowballData, Vec3d.EMPTY, EntityRotation.EMPTY))
        snowballData[ThrowableItemProjectile.ITEM_DATA] = null
        assertNull(snowball.item)
        assertThrows(PacketHandleException::class.java) {
            EntityEventHandler.handle(session, snowball, 3)
        }

        // Non-player id 42 on minecraft:animate action 0 -> PacketHandleException
        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY), id = 42)
        val animatePacket = PlayPacketTestUtil.read(session, "2A 00", ::EntityAnimationS2CP)
        assertThrows(PacketHandleException::class.java) {
            animatePacket.handle(session)
        }

        // Non-guardian id 42 on event 21 -> PacketHandleException
        assertThrows(PacketHandleException::class.java) {
            EntityEventHandler.handle(session, pig, 21)
        }

        // Non-sniffer id 42 on event 63 -> PacketHandleException
        assertThrows(PacketHandleException::class.java) {
            EntityEventHandler.handle(session, pig, 63)
        }
    }

    fun `guardian event 21 and sniffer event 63 do not draw from level shared random`() {
        val (session, _) = prepareSession()
        val audio = RecordingAudio()
        session.world.audio = audio
        session.world.random.setSeed(987654321L)
        val expectedNext = Random(987654321L).nextLong()

        val guardian = spawn(session, Guardian(session, entityType(session, "guardian"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        EntityEventHandler.handle(session, guardian, 21)
        assertEquals(audio.calls.size, 1)
        assertEquals(audio.calls[0].sound, minecraft("entity.guardian.attack"))

        val sniffer = spawn(session, Sniffer(session, entityType(session, "sniffer"), EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY))
        EntityEventHandler.handle(session, sniffer, 63)
        assertEquals(audio.calls.size, 2)
        assertEquals(audio.calls[1].sound, minecraft("entity.sniffer.digging"))

        assertEquals(session.world.random.nextLong(), expectedNext)
    }

    fun `evoker spell id 6 emits 2 black entity_effect particles and evoker fangs crit burst`() {
        val (session, particles) = prepareSession()
        val evokerData = EntityData(session)
        val evoker = spawn(session, Evoker(session, entityType(session, "evoker"), evokerData, Vec3d.EMPTY, EntityRotation.EMPTY))
        evokerData[SpellcasterIllager.SPELL_DATA] = 6.toByte()
        evoker.tick()
        assertEquals(particles.spawns.size, 2)
        for (s in particles.spawns) {
            assertEquals(s.type, minecraft("entity_effect"))
            assertEquals((s.data as CodecParticleData).values["color"], 0xFF000000.toInt())
        }

        // Evoker fangs crit burst at y=64.0, life ticks reaching 14, u1..u6=0.5
        particles.spawns.clear()
        session.player.forceTeleport(Vec3d(1.0, 64.0, 2.0))
        val fangs = spawn(session, EvokerFangs(session, entityType(session, "evoker_fangs", 0.5f, 0.8f, 0.4f), EntityData(session), Vec3d(1.0, 64.0, 2.0), EntityRotation.EMPTY))
        fangs.random = object : Random() {
            override fun nextDouble(): Double = 0.5
        }
        EntityEventHandler.handle(session, fangs, 4)
        repeat(8) { fangs.tick() }
        assertEquals(fangs.life, 14)
        assertEquals(particles.spawns.size, 12)
        val first = particles.spawns[0]
        assertEquals(first.type, minecraft("crit"))
        assertEquals(first.position.x, 1.0, 1.0E-9)
        assertEquals(first.position.y, 65.55, 1.0E-9)
        assertEquals(first.position.z, 2.0, 1.0E-9)
        assertEquals(first.velocity.x, 0.0, 1.0E-9)
        assertEquals(first.velocity.y, 0.45, 1.0E-9)
        assertEquals(first.velocity.z, 0.0, 1.0E-9)
    }

    fun `spell particle offset multiplies by 0_6 times scale`() {
        val (session, particles) = prepareSession()
        val data = EntityData(session)
        val evoker = spawn(session, Evoker(session, entityType(session, "evoker"), data, Vec3d.EMPTY, EntityRotation.EMPTY))
        evoker.attributes.getOrCreate(MinecraftAttributes.SCALE).base = 1.3f.toDouble()
        data[SpellcasterIllager.SPELL_DATA] = 1.toByte()
        evoker.tick()
        val a = SineTable.cos((evoker.age * 0.6662f).toDouble()) * 0.25f
        val c = SineTable.cos(a.toDouble()).toDouble()
        val scale = 1.3f.toDouble()
        assertNotEquals(c * 0.6 * scale, c * (0.6 * scale))
        assertEquals(particles.spawns[0].position.x, c * (0.6 * scale))
        assertEquals(particles.spawns[1].position.x, -(c * (0.6 * scale)))
    }

    fun `local player removes itself at death time 20`() {
        val (session, _) = prepareSession(1)
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        val uuid = UUID.randomUUID()
        session.world.entities.add(42, uuid, session.player)
        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY), id = 10)
        pig.dead = true
        repeat(25) { pig.tick() }
        assertEquals(pig.deathTime, 25)
        assertFalse(pig.removed)

        session.player.id = 42
        session.player.dead = true
        repeat(19) { session.player.tick() }
        assertEquals(session.player.deathTime, 19)
        assertFalse(session.player.removed)
        session.player.tick()
        assertEquals(session.player.deathTime, 20)
        assertTrue(session.player.removed)
        val deadline = System.nanoTime() + 10_000_000_000L
        while (session.player in session.world.entities && System.nanoTime() < deadline) Thread.sleep(1L)
        assertFalse(session.player in session.world.entities)
        assertNull(session.world.entities[42])
        assertNull(session.world.entities[uuid])

        session::util.forceSet(SessionUtil(session))
        session.player.respawn(false, false)
        assertFalse(session.player.removed)
        assertSame(session.world.entities[42], session.player)
        assertSame(session.world.entities[uuid], session.player)
    }

    fun `swing animation packet keeps one swing state for rendering and body orientation`() {
        val (session, _) = prepareSession()
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        val pig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY), id = 42)
        pig.effects += StatusEffectInstance(MiningEffect.Haste, 1, Ticks(1000))
        PlayPacketTestUtil.read(session, "2A 00 01 06", ::SwingAnimationS2CP).handle(session)
        assertEquals(pig.swing.active?.hand, Hands.MAIN)
        assertEquals(pig.swing.active?.type, SwingTypes.WHACK)
        assertEquals(pig.swing.active?.adjusted, 4)
        repeat(7) { pig.tick() }
        assertNull(pig.swing.active)
        assertEquals(pig.swingAnimation(0.0f), 0.0f)

        val player = spawn(session, RemotePlayerEntity(session, entityType(session, "player"), EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation(90.0f, 0.0f), PlayerAdditional("p")), id = 43)
        player.startSwing(Hands.MAIN, SwingTypes.WHACK, 6)
        player.tick()
        player.physics.storeOld()
        player.forceTeleport(Vec3d(0.0, 64.0, 1.0))
        player.tick()
        assertEquals(player.bodyYaw, 55.0f, 1.0E-4f)
    }

    fun `death ticking pauses outside simulation distance and dragon death particles`() {
        val (session, particles) = prepareSession()
        session.world.view::serverSimulationDistance.forceSet(2)
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))

        val farPig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d(100.0, 64.0, 0.0), EntityRotation.EMPTY))
        farPig.dead = true
        farPig.tick()
        assertEquals(farPig.deathTime, 0)

        val nearPig = spawn(session, Pig(session, entityType(session, "pig"), EntityData(session), Vec3d(16.0, 64.0, 0.0), EntityRotation.EMPTY))
        nearPig.dead = true
        nearPig.tick()
        assertEquals(nearPig.deathTime, 1)

        // Ender dragon death ticks 180..200 emit explosion_emitter and lift by 0.1f
        val dragon = spawn(session, EnderDragon(session, entityType(session, "ender_dragon"), EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY))
        dragon.dead = true
        dragon.dragonDeathTime = 179
        dragon.tick()
        assertEquals(dragon.dragonDeathTime, 180)
        assertEquals(particles.spawns.count { it.type == minecraft("explosion_emitter") }, 1)
        assertEquals(dragon.physics.position.y, 64.0 + 0.1f.toDouble(), 1.0E-12)
    }
}
