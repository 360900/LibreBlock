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

package org.libreblock.gui.rendering.camera.arm

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.addModifier
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.damage.DamageEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.TORCH
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.models.item.ItemLighting
import org.libreblock.gui.rendering.renderer.renderer.Renderer
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.test.testEntryGamemode
import org.libreblock.test.testGamemode
import org.libreblock.util.KUtil.startInit
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** rendering/first-person-light: the local player's entity light used by the first-person pass, with the spec's test vectors. */
@Test(groups = ["entities"])
class FirstPersonLightTest {

    private fun player(position: Vec3d = Vec3d(0.5, 64.0, 0.5), previous: Vec3d = position, pose: Poses = Poses.STANDING, scale: Double = 1.0, session: PlaySession = createSession()): LocalPlayerEntity {
        val player = createPlayer(session)
        player.forceTeleport(position)
        player.physics.tickOldPosition = previous
        player.pose = pose
        if (scale != 1.0) player.addModifier(MinecraftAttributes.SCALE, scale - 1.0, 0, AttributeOperations.ADD)
        return player
    }

    private fun LocalPlayerEntity.eye(partial: Float = 1.0f) = EntityLight.probe(this, partial)

    private fun LocalPlayerEntity.cell(partial: Float = 1.0f) = EntityLight.cell(this, partial) { LightLevel.EMPTY }

    private fun light(block: Int, sky: Int): (BlockPosition) -> LightLevel = { LightLevel(block, sky) }

    private fun LocalPlayerEntity.packed(block: Int, sky: Int) = EntityLight.pack(EntityLight.light(this, 1.0f, light(block, sky)))

    private fun Entity.set(field: EntityDataField, value: Any) {
        val registries = session.registries
        data[registries.getEntityDataIndex(field) ?: 100.also { registries.entityDataIndexMap[field] = it }] = value
    }

    fun `standing probe and packed light`() {
        val player = player(Vec3d(10.5, 64.0, -3.2))
        assertEquals(player.eye().y, 64.0 + 1.62f.toDouble())
        val cells = mapOf(BlockPosition(10, 65, -4) to LightLevel(7, 12))
        val lookup: (BlockPosition) -> LightLevel = { cells[it] ?: LightLevel.EMPTY }
        assertEquals(EntityLight.cell(player, 0.5f, lookup), BlockPosition(10, 65, -4))
        assertEquals(EntityLight.pack(EntityLight.light(player, 0.5f, lookup)), 12583024)
    }

    fun `interpolated eye height`() {
        val player = player(Vec3d(0.5, 65.0, 0.5), Vec3d(0.5, 64.0, 0.5))
        assertEquals(player.eye(0.25f).y, 65.87, 1.0E-6)
        assertEquals(player.cell(0.25f), BlockPosition(0, 65, 0))
        assertEquals(player.eye(0.5f).y, 66.12, 1.0E-6)
        assertEquals(player.cell(0.5f), BlockPosition(0, 66, 0))
    }

    fun `interpolated x`() {
        val player = player(Vec3d(1.3, 64.0, 0.5), Vec3d(0.9, 64.0, 0.5))
        assertEquals(player.eye(0.2f).x, 0.98, 1.0E-6)
        assertEquals(player.cell(0.2f).x, 0)
        assertEquals(player.eye(0.5f).x, 1.1, 1.0E-6)
        assertEquals(player.cell(0.5f).x, 1)
    }

    fun `crouching and swimming`() {
        val crouching = player(Vec3d(0.5, 63.5, 0.5), pose = Poses.SNEAKING)
        assertEquals(crouching.eye().y, 64.77, 1.0E-6)
        assertEquals(crouching.cell(), BlockPosition(0, 64, 0))
        val swimming = player(Vec3d(0.5, 64.7, 0.5), pose = Poses.SWIMMING)
        assertEquals(swimming.eye().y, 65.1, 1.0E-6)
        assertEquals(swimming.cell(), BlockPosition(0, 65, 0))
    }

    fun `eye just below a block boundary`() {
        val player = player(Vec3d(0.5, 62.375, 0.5))
        assertEquals(player.eye().y, 63.995000005, 1.0E-8)
        assertEquals(player.cell(), BlockPosition(0, 63, 0))
    }

    fun `negative coordinates floor`() {
        assertEquals(player(Vec3d(-0.3, 64.0, -16.0)).cell(), BlockPosition(-1, 65, -16))
    }

    fun `scale multiplies the eye height except sleeping and dying`() {
        val standing = player(scale = 2.0)
        assertEquals(standing.eye().y, 67.24, 1.0E-5)
        assertEquals(standing.cell(), BlockPosition(0, 67, 0))
        val dying = player(pose = Poses.DYING, scale = 2.0)
        assertEquals(dying.eye().y, 65.62, 1.0E-5)
        assertEquals(dying.cell(), BlockPosition(0, 65, 0))
        val session = createSession()
        val sleeping = player(pose = Poses.SLEEPING, scale = 2.0, session = session)
        session.camera.entity = spawn(session, "zombie", Vec3d(20.5, 64.0, 20.5))
        assertEquals(sleeping.eye().y, 64.2, 1.0E-6)
        assertEquals(sleeping.cell(), BlockPosition(0, 64, 0))
    }

    fun `scale change applies after the recompute`() {
        val player = player()
        assertEquals(player.eye().y, 65.62, 1.0E-5)
        player.addModifier(MinecraftAttributes.SCALE, 1.0, 0, AttributeOperations.ADD)
        assertEquals(player.eye().y, 67.24, 1.0E-5)
    }

    fun `passenger uses its own positions`() {
        val session = createSession()
        val player = player(Vec3d(0.5, 63.6, 0.5), session = session)
        val boat = spawn(session, "boat", Vec3d(30.5, 80.0, 30.5))
        player.attachment.vehicle = boat
        assertEquals(player.eye().y, 65.22, 1.0E-6)
        assertEquals(player.cell(), BlockPosition(0, 65, 0))
    }

    fun `on fire bit raises the block level`() {
        val player = player()
        player.set(Entity.FLAGS_DATA, 0x01.toByte())
        assertEquals(player.packed(3, 10), 10486000)
        player.effects += StatusEffectInstance(DamageEffect.FireResistance, 0, 1000.ticks)
        assertEquals(player.packed(3, 10), 10486000)
    }

    fun `creative player standing in fire`() {
        val session = world()
        session[0, 64, 0] = session.state("fire")
        val player = session.spawn(onGround = true)
        player.abilities = Abilities(invulnerable = true)
        player.testEntryGamemode(Gamemodes.CREATIVE)
        player.forceTick()
        assertFalse(player.isOnFire)
        assertEquals(player.burningTime, 1)
        assertEquals(EntityLight.light(player, 1.0f, light(3, 10)).block, 15)
    }

    fun `glowing does not change the light`() {
        val player = player()
        player.set(Entity.FLAGS_DATA, 0x40.toByte())
        assertEquals(player.packed(3, 10), 10485808)
    }

    private fun lit(feet: Vec3d): Pair<LocalPlayerEntity, LightLevel> {
        val world = LightEngineTestUtil.w()
        world[8, 8, 8] = LightEngineTestUtil.GLOWSTONE
        world.light.run()
        val player = player(feet, session = world.session)
        return player to EntityLight.light(player, 1.0f, world::getLight)
    }

    fun `eye inside stone`() {
        val (player, light) = lit(Vec3d(8.5, -1.0, 8.5))
        assertEquals(player.cell(), BlockPosition(8, 0, 8))
        assertEquals(EntityLight.pack(light), 0)
    }

    fun `eye inside glowstone`() {
        val (player, light) = lit(Vec3d(8.5, 6.5, 8.5))
        assertEquals(player.cell(), BlockPosition(8, 8, 8))
        assertEquals(EntityLight.pack(light), 240)
    }

    fun `eye in a column without light data`() {
        val (_, light) = lit(Vec3d(200.5, 64.0, 200.5))
        assertEquals(light.sky, 15)
    }

    fun `light emission raises only its quad`() {
        val packed = EntityLight.pack(LightLevel(4, 8))
        assertEquals(packed, 8388672)
        assertEquals(ItemLighting.emit(packed, 12), 12583104)
        assertEquals(ItemLighting.emit(packed, 0), 8388672)
        assertEquals(BlockMeshBuilder.emissive(RGBColor(0x123456), 12).rgb, 0x0C123456)
        assertEquals(BlockMeshBuilder.emissive(RGBColor(0x123456), 0).rgb, 0x123456)
    }

    fun `first person state is built during extraction and cleared when skipped`() {
        val context = EntityRendererTestUtil.createContext()
        context.advancingGameTime = true
        val session = context.requireSession()
        session.world.loaded = true
        val player = session.player
        player.startInit()
        player.forceTeleport(Vec3d(10.5, 64.0, -3.2))
        player.pose = Poses.STANDING
        session.ticker.timer.withResidual(0.4f) { context.extractFirstPerson() }
        val state = context.firstPerson!!
        assertEquals(state.partial, 0.4f, 1.0E-5f)
        assertEquals(state.light, EntityLight.light(player, state.partial, session.world::getLight))
        assertTrue(ArmRenderer.shouldDraw(state, false, true, true, player, player))
        assertFalse(ArmRenderer.shouldDraw(state, true, true, true, player, player))
        context.advancingGameTime = false
        context.extractFirstPerson()
        assertNull(context.firstPerson)
        assertFalse(ArmRenderer.shouldDraw(context.firstPerson, false, true, true, player, player))
        context.advancingGameTime = true
        session.world.loaded = false
        context.extractFirstPerson()
        assertNull(context.firstPerson)
        session.world.loaded = true
        context::reloadDone.forceSet(false)
        context.extractFirstPerson()
        assertNull(context.firstPerson)
        context::reloadDone.forceSet(true)
        context.extractFirstPerson()
        assertNotNull(context.firstPerson)
    }

    fun `a changed block lights the hand in the same frame`() {
        val session = w().session
        val player = player(Vec3d(8.5, 7.0, 8.5), session = session)
        session.world.loaded = true
        val context = EntityRendererTestUtil.createContext()
        context::session.forceSet(session)
        context.advancingGameTime = true
        val manager = RendererManager::class.java.allocate()
        manager::context.forceSet(context)
        for ((name, value) in listOf("list" to ArrayList<Renderer>(), "base" to HashSet<Renderer>())) RendererManager::class.java.getDeclaredField(name).apply { isAccessible = true }.set(manager, value)
        val prepare = RendererManager::class.java.getDeclaredMethod("prepare").apply { isAccessible = true }
        prepare.invoke(manager)
        assertEquals(context.firstPerson!!.light.block, 0)
        session.world[BlockPosition(9, 8, 8)] = TORCH
        prepare.invoke(manager)
        assertEquals(context.firstPerson!!.light.block, 13)
    }

    fun `spectator draws no hand`() {
        val session = createSession()
        val player = player(session = session)
        val zombie = spawn(session, "zombie", Vec3d(20.5, 64.0, 20.5))
        player.testGamemode(Gamemodes.SPECTATOR)
        assertFalse(ArmRenderer.shouldDraw(true, true, zombie, player))
    }

    fun `the hand test reads the local game mode, not the list entry`() {
        val session = createSession()
        val player = player(session = session)
        player.testEntryGamemode(Gamemodes.SPECTATOR)
        assertTrue(ArmRenderer.shouldDraw(true, true, player, player))
        player.testEntryGamemode(Gamemodes.SURVIVAL)
        player.localGamemode = Gamemodes.SPECTATOR
        assertFalse(ArmRenderer.shouldDraw(true, true, player, player))
    }

    fun `camera on another entity uses the local player's light`() {
        val session = createSession()
        val player = player(session = session)
        val zombie = spawn(session, "zombie", Vec3d(20.5, 64.0, 20.5))
        session.camera.entity = zombie
        assertTrue(ArmRenderer.shouldDraw(true, true, zombie, player))
        val playerCell = player.cell()
        val zombieCell = EntityLight.cell(zombie, 1.0f) { LightLevel.EMPTY }
        val lookup: (BlockPosition) -> LightLevel = { if (it == playerCell) LightLevel(0, 15) else if (it == zombieCell) LightLevel(14, 0) else LightLevel.EMPTY }
        assertEquals(EntityLight.pack(EntityLight.light(player, 1.0f, lookup)), 15728640)
    }

    fun `partial tick of the local player`() {
        val session = createSession()
        val player = player(session = session)
        val timer = session.ticker.timer
        timer.withResidual(0.4f) { assertEquals(player.renderInfo.partial(), 0.4f, 1.0E-4f) }
        session.world.ticks.state(20.0f, true)
        session.world.ticks.tick()
        assertFalse(player.isFrozen)
        timer.withResidual(0.25f) {
            timer.frozen = true
            assertEquals(player.renderInfo.partial(), 0.25f, 1.0E-4f)
        }
    }

    private fun spawn(session: PlaySession, name: String, position: Vec3d): Entity {
        val entity = session.registries.entityType[minecraft(name)]!!.build(session, position, EntityRotation.EMPTY, null, UUID.randomUUID())!!
        entity.init()
        session.world.entities.add(null, entity.uuid, entity)
        return entity
    }
}
