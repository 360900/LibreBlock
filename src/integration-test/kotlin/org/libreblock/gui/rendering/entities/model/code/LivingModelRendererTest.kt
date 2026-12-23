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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.monster.CaveSpider
import org.libreblock.data.entities.entities.monster.Endermite
import org.libreblock.data.entities.entities.monster.Silverfish
import org.libreblock.data.entities.entities.monster.Spider
import org.libreblock.data.entities.entities.projectile.Arrow
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.PickupAnimations
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.ItemEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.models.item.ItemOwnerView
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.particle.types.ItemPickupParticle
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration
import kotlin.time.TimeSource

/** rendering/entity-models behaviors 10, 13 to 15 and 19, entity/combat-visuals behaviors 1 and 2, rendering/particles rule 145. */
@Test(groups = ["entity_renderer", "rendering"])
class LivingModelRendererTest {
    private val key = libreblock("test")
    private val mesh = PlayerMeshes.STINGER

    private fun pig() = EntityRendererTestUtil.create().create(Pig) as LivingModelRenderer<*>

    private fun LivingModelRenderer<*>.drawn(submit: LivingModelRenderer<*>.() -> Unit): ModelDrawFeature.Draw {
        submit()
        opaque.commit()
        return opaque.draws.single()
    }

    /** rendering/item-glint-dye 6 and 7, rendering/shaders-core 8 and 30. */
    fun `translucent models keep inline glint but submit standalone glint once with the solid draws`() {
        val renderer = pig()
        val base = MMat4f()
        val overlay = MountEquipment.GLINT or ItemGlint.OVERLAY
        renderer.submit(key, mesh, null, base, translucent = true, glint = MountEquipment.GLINT)
        renderer.submit(key, mesh, null, base)
        renderer.submit(key, mesh, null, base, decal = true)
        renderer.submit(key, mesh, null, base, translucent = true, glint = overlay)
        renderer.submit(key, mesh, null, base, translucent = true, mode = ModelDrawFeature.Mode.OUTLINE)
        renderer.opaque.commit()
        renderer.translucent.commit()

        val solid = renderer.opaque
        val translucent = renderer.translucent
        assertTrue(solid.layer.priority < EntityLayer.Shadow.priority)
        assertTrue(solid.layer.transparency.inOrder(true))
        assertFalse(solid.layer.transparency.inPass(true))
        assertEquals(solid.draws.map { it.glint }, listOf(0, 0, overlay))
        assertTrue(solid.draws[1].decal)
        assertEquals(solid.draws.map { it.outline }, listOf(true, true, false))
        assertTrue(translucent.layer.transparency.inOrder(false))
        assertTrue(translucent.layer.transparency.inPass(true))
        assertEquals(translucent.draws.map { it.glint }, listOf(MountEquipment.GLINT, 0))
        assertEquals(translucent.draws.last().mode, ModelDrawFeature.Mode.OUTLINE)
        assertTrue(translucent.draws.all { it.outline })
    }

    fun `hurt overlay is packed apart from the white model tint`() {
        val pig = pig()
        assertEquals(pig.drawn { submitBase(key, mesh, null, MMat4f()) }.overlay, OverlayTexture.NO_OVERLAY)
        pig.entity.hurtTime = 10
        val base = pig.drawn { submitBase(key, mesh, null, MMat4f()) }
        assertEquals(base.overlay, 196608)
        assertEquals(base.tint, ChatColors.WHITE.rgb())
        assertEquals(OverlayTexture.color(base.overlay).alpha, 178)
        assertEquals(pig.drawn { submit(key, mesh, null, MMat4f()) }.overlay, 196608)
        assertEquals(pig.drawn { submit(key, mesh, null, MMat4f(), ChatColors.WHITE.rgb()) }.overlay, OverlayTexture.NO_OVERLAY)
        val copy = pig.drawn { submit(key, mesh, null, MMat4f(), RGBColor(0x3366FF), overlay = layerOverlay) }
        assertEquals(copy.tint, RGBColor(0x3366FF))
        assertEquals(copy.overlay, 196608)
        pig.entity.hurtTime = 0
        pig.entity.deathTime = 3
        assertEquals(pig.drawn { submitBase(key, mesh, null, MMat4f()) }.overlay, 196608)
    }

    fun `spiders, silverfish and endermites fall by 180 degrees`() {
        val renderer = EntityRendererTestUtil.create()
        val flips = listOf(Pig, Spider, CaveSpider, Silverfish, Endermite).map { (renderer.create(it) as LivingModelRenderer<*>).flip }
        assertEquals(flips, listOf(90.0f, 180.0f, 180.0f, 180.0f, 180.0f))
    }

    fun `body and head yaw are interpolated from the body yaw, not the entity yaw`() {
        val pig = EntityRendererTestUtil.create().createEntity(Pig)
        pig.physics.setRotation(90.0f, 0.0f)
        pig.oldBodyYaw = 10.0f
        pig.bodyYaw = 30.0f
        pig.oldHeadYaw = 20.0f
        pig.setHeadRotation(60.0f)
        val state = LivingRenderState()
        state.extract(pig, 0.5f, 0.0f, 0.0f, false)
        assertEquals(state.bodyRotation, 20.0f, 1.0E-5f)
        assertEquals(state.headYaw, 20.0f, 1.0E-5f)
        assertEquals(state.placement().bodyRotation, 20.0f, 1.0E-5f)

        pig.oldBodyYaw = 170.0f
        pig.bodyYaw = -170.0f
        pig.oldHeadYaw = 170.0f
        pig.setHeadRotation(-170.0f)
        state.extract(pig, 0.5f, 0.0f, 0.0f, false)
        assertEquals(state.bodyRotation, 180.0f, 1.0E-4f)
        assertEquals(state.headYaw, 0.0f, 1.0E-4f)
    }

    fun `walk position and speed are the entity walk animation at the partial tick`() {
        val pig = pig()
        repeat(3) { pig.entity.walk.update(0.4f, 0.4f, 1.0f) }
        TickTimer.GAME.withResidual(0.5f) { pig.update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        assertEquals(pig.state.walkSpeed, 0.2848f, 1.0E-5f)
        assertEquals(pig.state.walkPosition, 0.5728f, 1.0E-5f)
    }

    fun `picked up item is drawn moving to its collector`() {
        val renderer = EntityRendererTestUtil.create()
        val session = renderer.session
        val collector = renderer.createEntity(Pig).apply { forceTeleport(Vec3d(4.0, 64.0, 0.0)) }
        val item = ItemEntity(session, session.registries.entityType[minecraft("item")]!!, EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY).apply { init() }
        val pickup = ItemPickupParticle(session, item, collector)
        val animations = PickupAnimations(renderer)
        val copy = animations.sync(listOf(pickup), 0.0f).single()
        assertEquals(copy.entity, item)
        assertEquals(copy.positionOverride, Vec3d(0.0, 64.0, 0.0))
        assertTrue(copy.shadow.enabled)
        pickup.tick()
        val time = (1.0 / 3.0) * (1.0 / 3.0)
        val moved = animations.sync(listOf(pickup), 0.0f).single()
        assertTrue(moved === copy)
        assertEquals(moved.positionOverride!!.x, 4.0 * time, 1.0E-6)
        assertEquals(moved.positionOverride!!.y, 64.0 + collector.eyeHeight * 0.5 * time, 1.0E-6)
        pickup.tick()
        pickup.tick()
        assertTrue(pickup.removed)
        assertTrue(animations.sync(listOf(pickup), 0.0f).isEmpty())
    }

    fun `picked up arrow flies to its collector with its own renderer`() {
        val renderer = EntityRendererTestUtil.create()
        val collector = renderer.createEntity(Pig).apply { forceTeleport(Vec3d(4.0, 64.0, 0.0)) }
        val arrow = renderer.createEntity(Arrow).apply { forceTeleport(Vec3d(0.0, 64.0, 0.0)) }
        val pickup = ItemPickupParticle(renderer.session, arrow, collector)
        val copy = PickupAnimations(renderer).sync(listOf(pickup), 0.0f).single()
        assertTrue(copy.entity === arrow)
        assertFalse(copy === arrow.renderer)
        assertEquals(copy.positionOverride, Vec3d(0.0, 64.0, 0.0))
    }

    fun `pickup of an entity without a renderer is tried once and left alone after that`() {
        val renderer = EntityRendererTestUtil.create()
        val source = renderer.createEntity(Pig).apply { isInvisible = true }
        val entity = renderer.createEntity(Pig)
        var tries = 0
        entity.type.modelFactory = object : RegisteredEntityModelFactory<Pig> {
            override val identifier = Pig.identifier
            override fun create(renderer: EntitiesRenderer, entity: Pig): EntityRenderer<Pig> {
                tries++
                throw IllegalStateException("no model")
            }
        }
        val pickup = ItemPickupParticle(renderer.session, entity, renderer.createEntity(Pig), source = source)
        val animations = PickupAnimations(renderer)
        assertTrue(animations.sync(listOf(pickup), 0.0f).isEmpty())
        assertEquals(tries, 1)
        assertFalse(entity.isInvisible)
        assertTrue(animations.sync(listOf(pickup), 0.0f).isEmpty())
        assertTrue(animations.sync(listOf(pickup), 0.5f).isEmpty())
        assertEquals(tries, 1)
        assertFalse(entity.isInvisible)
    }

    fun `every pickup copy draws after the particle billboards and before the elder guardians`() {
        val renderer = EntityRendererTestUtil.create()
        val session = renderer.session
        val collector = renderer.createEntity(Pig)
        val item = ItemEntity(session, session.registries.entityType[minecraft("item")]!!, EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY).apply { init() }
        val arrow = renderer.createEntity(Arrow)
        val copies = PickupAnimations(renderer).sync(listOf(ItemPickupParticle(session, item, collector), ItemPickupParticle(session, arrow, collector)), 0.0f)
        assertEquals(copies.map { it.entity }.toSet(), setOf(item, arrow))
        assertTrue(copies.all { it.pickup })
        assertFalse(ItemEntityRenderer(renderer, item).pickup)
        assertTrue(ParticleRenderer.PARTICLE_TRANSLUCENT.priority < EntityLayer.Pickup.priority)
        assertTrue(EntityLayer.Pickup.priority < ParticleRenderer.GUARDIANS.priority)
        assertTrue(EntityLayer.Pickup in EntityLayer.LAYERS)
    }

    fun `item entity visual yaw uses the whole age plus half a tick`() {
        val renderer = EntityRendererTestUtil.create()
        val session = renderer.session
        val item = ItemEntity(session, session.registries.entityType[minecraft("item")]!!, EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY).apply { init() }
        item.age = 10
        val entityRenderer = ItemEntityRenderer(renderer, item)
        ItemEntityRenderer::class.java.getDeclaredField("partial").apply { isAccessible = true }.setFloat(entityRenderer, 0.9f)
        val owner = ItemFeature::class.java.getDeclaredMethod("owner").apply { isAccessible = true }.invoke(entityRenderer.item) as ItemOwnerView
        assertEquals(owner.visualYaw, 180.0f - Math.toDegrees((10.5f / 20.0f + entityRenderer.bobOffset).toDouble()).toFloat(), 1.0E-3f)
    }

    fun `pickup of an invisible item hides its animation shadow`() {
        val session = createSession(2, light = true)
        session.world.fill(BlockPosition(0, 63, 0), BlockPosition(0, 63, 0), session.registries.block[minecraft("stone")]!!.states.default)
        val renderer = EntityRendererTestUtil.create(session)
        (renderer.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.5, 64.3, 2.5)
        val source = ItemEntity(session, session.registries.entityType[minecraft("item")]!!, EntityData(session), Vec3d(0.5, 64.3, 0.5), EntityRotation.EMPTY).apply {
            init()
            isInvisible = true
        }
        val item = source.copy()
        assertFalse(item.isInvisible)
        val pickup = ItemPickupParticle(session, item, renderer.createEntity(Pig), source = source)
        val copy = PickupAnimations(renderer).sync(listOf(pickup), 0.0f).single()
        assertTrue(copy.isInvisible)
        assertTrue(copy.shadow.enabled)
        assertTrue(source.isInvisible)
        assertFalse(item.isInvisible)
        val drawer = EntityDrawer(renderer)
        copy.shadow.compute()
        copy.shadow.collect(drawer)
        drawer.prepare()
        assertEquals(drawer.size, 0)
    }

    fun `orb pickup shadow uses the saved invisible flag without changing the orb`() {
        val session = createSession(2, light = true)
        session.world.fill(BlockPosition(0, 63, 0), BlockPosition(0, 63, 0), session.registries.block[minecraft("stone")]!!.states.default)
        val renderer = EntityRendererTestUtil.create(session)
        (renderer.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.5, 64.3, 2.5)
        val collector = renderer.createEntity(Pig)
        val type = session.registries.entityType[minecraft("experience_orb")]!!
        val orb = type.build(session, Vec3d(0.5, 64.3, 0.5), EntityRotation.EMPTY, null, null)!!.apply { init() }
        for (invisibleAtPickup in listOf(true, false)) {
            orb.isInvisible = invisibleAtPickup
            val pickup = ItemPickupParticle(session, orb, collector)
            orb.isInvisible = !invisibleAtPickup
            val copy = PickupAnimations(renderer).sync(listOf(pickup), 0.0f).single()
            assertEquals(copy.isInvisible, invisibleAtPickup)
            val drawer = EntityDrawer(renderer)
            copy.shadow.compute()
            copy.shadow.collect(drawer)
            drawer.prepare()
            assertEquals(drawer.size, if (invisibleAtPickup) 0 else 1)
            assertEquals(orb.isInvisible, !invisibleAtPickup)
        }
    }

    fun `living pickup extracts the animation visibility without changing the entity`() {
        val renderer = EntityRendererTestUtil.create()
        val pig = renderer.createEntity(Pig).apply { isInvisible = true }
        val pickup = ItemPickupParticle(renderer.session, pig, renderer.createEntity(Pig))
        pig.isInvisible = false
        val copy = PickupAnimations(renderer).sync(listOf(pickup), 0.0f).single() as LivingModelRenderer<*>
        copy.update(TimeSource.Monotonic.markNow(), Duration.ZERO)
        assertTrue(copy.state.invisible)
        assertFalse(pig.isInvisible)
    }

    fun `pickup shadow is computed at the animation position`() {
        val session = createSession(2, light = true)
        session.world.fill(BlockPosition(-32, 63, -32), BlockPosition(47, 63, 47), session.registries.block[minecraft("stone")]!!.states.default)
        val renderer = EntityRendererTestUtil.create(session)
        (renderer.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(0.5, 64.3, 2.5)
        val item = ItemEntity(session, session.registries.entityType[minecraft("item")]!!, EntityData(session), Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY).apply { init() }
        val entityRenderer = ItemEntityRenderer(renderer, item).apply { positionOverride = Vec3d(0.5, 64.3, 0.5) }
        val drawer = org.libreblock.gui.rendering.entities.draw.EntityDrawer(renderer)
        entityRenderer.shadow.compute()
        entityRenderer.shadow.collect(drawer)
        drawer.prepare()
        val mesh = org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature::class.java.getDeclaredField("mesh").apply { isAccessible = true }.get(entityRenderer.shadow) as org.libreblock.gui.rendering.util.mesh.Mesh
        val data = (mesh.buffer as DummyVertexBuffer).data
        val stride = org.libreblock.gui.rendering.entities.feature.shadow.ShadowFeature.ShadowMeshStruct.floats
        assertEquals(data.size, 4 * stride)
        assertEquals(data[1], 64.0f, 1.0E-4f)
        assertEquals(data[3].toRawBits() and 0xFF, 75)
    }

    fun `picked up item keeps the light of the animation start`() {
        val renderer = EntityRendererTestUtil.create()
        val session = renderer.session
        val item = ItemEntity(session, session.registries.entityType[minecraft("item")]!!, EntityData(session), Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY).apply { init() }
        item.burningTime = 100
        val pickup = ItemPickupParticle(session, item, renderer.createEntity(Pig))
        assertEquals(pickup.light, EntityLight.light(item, 1.0f, session.world::getLight))
        assertEquals(pickup.light.block, 15)
        item.burningTime = 0
        assertEquals(EntityLight.light(item, 1.0f, session.world::getLight).block, session.world.getLight(BlockPosition(0, 64, 0)).block)
        val copy = PickupAnimations(renderer).sync(listOf(pickup), 0.0f).single()
        copy.update(TimeSource.Monotonic.markNow())
        assertEquals(copy.light, pickup.light)
    }
}
