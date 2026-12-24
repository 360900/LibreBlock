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

package org.libreblock.gui.rendering.entities.renderer.living

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Breeze
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.monster.Creeper
import org.libreblock.data.entities.entities.monster.Vex
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.monster.raid.Illusioner
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.projectile.Arrow
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.OutlinedFeature
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.monster.BreezeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.entities.renderer.projectile.ArrowRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.base.texture.skin.SkinLookup
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.reflect.Modifier
import java.util.concurrent.CompletableFuture
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.time.Duration
import kotlin.time.TimeSource

/** Living pipeline gaps: breeze, ghost and arrow culling, fox crouch, worn-head walk position, illusioner copies, vex arms and player layer order. */
@Test(groups = ["entity_renderer", "rendering"])
class LivingPipelineGapsTest {
    private val partial = 0.25f

    private fun <R : org.libreblock.gui.rendering.entities.renderer.EntityRenderer<*>> R.frame(): R {
        updateVisibility(EntityVisibilityLevels.VISIBLE)
        TickTimer.GAME.withResidual(partial) { update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        return this
    }

    private fun LivingModelRenderer<*>.draws() = opaque.draws + translucent.draws

    private fun ModelDrawFeature.Draw.part(name: String) = poses.entries.first { it.key == name || it.key.endsWith(".$name") }.value

    private fun Entity.set(name: String, value: Any) {
        val field = generateSequence<Class<*>>(this::class.java) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .filter { Modifier.isStatic(it.modifiers) && it.type == EntityDataField::class.java }
            .map { it.isAccessible = true; it.get(null) as EntityDataField }
            .first { name in it.names }
        data[session.registries.getEntityDataIndex(field) ?: (1000 + session.registries.entityDataIndexMap.size).also { session.registries.entityDataIndexMap[field] = it }] = value
    }

    private fun spectate(renderer: org.libreblock.gui.rendering.entities.EntitiesRenderer) {
        renderer.session.tabList.uuid[renderer.session.player.uuid] = PlayerAdditional("me", gamemode = Gamemodes.SPECTATOR)
    }

    fun `breeze runs the living pipeline with the hurt overlay, body yaw and ghost`() {
        val renderer = EntityRendererTestUtil.create()
        val breeze = renderer.create(Breeze).unsafeCast<LivingModelRenderer<Breeze>>()
        breeze.entity.hurtTime = 10
        breeze.entity.oldBodyYaw = 40.0f
        breeze.entity.bodyYaw = 40.0f
        breeze.frame()
        assertEquals(breeze.state.bodyRotation, 40.0f, 1.0E-4f)
        val draws = breeze.draws()
        assertEquals(draws.first { it.name == BreezeRenderer.BASE.name }.overlay, 196608)
        assertEquals(draws.first { it.name == BreezeRenderer.EYES.name }.overlay, OverlayTexture.NO_OVERLAY)
        assertEquals(draws.first { it.name == BreezeRenderer.WIND.name }.overlay, OverlayTexture.NO_OVERLAY)

        spectate(renderer)
        breeze.entity.hurtTime = 0
        breeze.entity.isInvisible = true
        breeze.frame()
        val ghost = breeze.draws().first { it.name == BreezeRenderer.BASE.name }
        assertEquals(ghost.alpha, LivingModelRenderer.GHOST_ALPHA)
        assertTrue(ghost.culled)
    }

    fun `glowing breeze outlines its eyes and wind, also while invisible`() {
        val breeze = EntityRendererTestUtil.create().create(Breeze).unsafeCast<LivingModelRenderer<Breeze>>()
        breeze.entity.data[Entity.FLAGS_DATA] = 0x40
        breeze.frame()
        val draws = breeze.draws().associateBy { it.name }
        for (model in listOf(BreezeRenderer.BASE, BreezeRenderer.EYES, BreezeRenderer.WIND)) {
            assertEquals(draws[model.name]!!.mode, ModelDrawFeature.Mode.DRAW)
            assertTrue(draws[model.name]!!.outline)
        }

        breeze.entity.data[Entity.FLAGS_DATA] = 0x20 or 0x40
        breeze.frame()
        val invisible = breeze.draws().associateBy { it.name }
        assertEquals(invisible[BreezeRenderer.BASE.name]!!.mode, ModelDrawFeature.Mode.OUTLINE)
        for (model in listOf(BreezeRenderer.EYES, BreezeRenderer.WIND)) {
            assertEquals(invisible[model.name]!!.mode, ModelDrawFeature.Mode.DRAW)
            assertTrue(invisible[model.name]!!.outline)
        }
    }

    fun `ghost models are translucent with back faces culled`() {
        val renderer = EntityRendererTestUtil.create()
        spectate(renderer)
        val creeper = renderer.create(Creeper).unsafeCast<LivingModelRenderer<Creeper>>()
        creeper.entity.isInvisible = true
        creeper.frame()
        val ghost = creeper.draws().single()
        assertEquals(ghost.alpha, LivingModelRenderer.GHOST_ALPHA)
        assertTrue(ghost.culled)
        creeper.entity.isInvisible = false
        creeper.frame()
        assertFalse(creeper.draws().single().culled)
    }

    fun `crouching fox takes the crouch pose and skips the head angles`() {
        val fox = EntityRendererTestUtil.create().create(Fox).unsafeCast<LivingModelRenderer<Fox>>()
        fox.entity.oldHeadYaw = 30.0f
        fox.entity.setHeadRotation(30.0f)
        fox.entity.set("FOX_FLAGS", 0x04.toByte())
        val draw = fox.frame().draws().first()
        assertEquals(draw.part("body").rotation!!.x, (PI / 2).toFloat() + 0.10471976f, 1.0E-5f)
        assertEquals(draw.part("head").rotation?.y ?: 0.0f, 0.0f, 1.0E-6f)
    }

    fun `worn head animation uses the living vehicle's walk position, otherwise the wearer's own even when dead`() {
        val renderer = EntityRendererTestUtil.create()
        val rider = renderer.createEntity(Zombie)
        val vehicle = renderer.createEntity(Pig)
        repeat(3) { vehicle.walk.update(0.4f, 0.4f, 1.0f) }
        rider.attachment.vehicle = vehicle
        val state = LivingRenderState()
        state.extract(rider, 0.5f, 0.75f, 0.5f, false)
        assertEquals(state.walkPosition, 0.0f)
        assertNotEquals(vehicle.walk.position(0.5f), 0.0f)
        assertEquals(state.headWalkPosition, vehicle.walk.position(0.5f))

        rider.attachment.vehicle = null
        rider.deathTime = 3
        state.extract(rider, 0.5f, 0.75f, 0.5f, false)
        assertEquals(state.walkPosition, 0.0f)
        assertEquals(state.headWalkPosition, 0.75f)
    }

    fun `arrows are culled cutout`() {
        val arrow = EntityRendererTestUtil.create().create(Arrow).unsafeCast<ModelEntityRenderer<Arrow>>().frame()
        assertTrue((arrow.opaque.draws + arrow.translucent.draws).single().culled)
    }

    fun `illusioner copies use the entity's illusion offsets`() {
        val illusioner = EntityRendererTestUtil.create().create(Illusioner).unsafeCast<LivingModelRenderer<Illusioner>>()
        val entity = illusioner.entity
        entity.isInvisible = true
        entity.age = 7
        entity.illusionTicks = 0
        entity.illusionTargets[0] = Vec3d(2.25, 1.5, 0.25)
        illusioner.frame()
        val offset = illusioner.copyOffsets[0]
        val age = 7 + partial
        assertEquals(offset.x, 2.25f + cos(age * 0.5f) * 0.025f, 1.0E-5f)
        assertEquals(offset.y, 1.5f + cos(age * 0.75f) * 0.0125f, 1.0E-5f)
        assertEquals(offset.z, 0.25f + cos(age * 0.7f) * 0.025f, 1.0E-5f)
    }

    fun `left-handed charging vex raises the left arm for its main-hand item`() {
        val vex = EntityRendererTestUtil.create().create(Vex).unsafeCast<LivingModelRenderer<Vex>>()
        vex.entity.set("MOB_FLAGS", 0x02.toByte())
        vex.entity.set("VEX_FLAGS", 0x01.toByte())
        vex.entity.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(object : Item(minecraft("iron_sword")) {})
        val draw = vex.frame().draws().first()
        assertEquals(draw.part("left_arm").rotation!!.x, 7.0f * PI.toFloat() / 6.0f, 1.0E-5f)
        assertEquals(draw.part("right_arm").rotation?.x ?: 0.0f, 0.0f, 1.0E-6f)
    }

    fun `player layers put arrows first, then the spin attack, then stingers`() {
        val renderer = EntityRendererTestUtil.create()
        val registries = renderer.session.registries
        val stingers = LivingEntity::class.java.getDeclaredField("STINGER_COUNT_DATA").apply { isAccessible = true }.get(null) as EntityDataField
        if (registries.getEntityDataIndex(stingers) == null) registries.entityDataIndexMap[stingers] = 1000 + registries.entityDataIndexMap.size
        val player = renderer.create(RemotePlayerEntity).unsafeCast<AvatarRenderer<*>>()
        player.model = PlayerModel::class.java.allocate().apply { this::type.forceSet(SkinModel.WIDE) }
        PlayerRenderer::class.java.getDeclaredField("entry").apply { isAccessible = true }.set(player, player.entity.unsafeCast<RemotePlayerEntity>().resolveAdditional())
        PlayerRenderer::class.java.getDeclaredField("lookup").apply { isAccessible = true }.set(player, SkinLookup(null, CompletableFuture.completedFuture(null), false))
        AvatarRenderer::class.java.getDeclaredField("pose").apply { isAccessible = true }.set(player, ModelPose(PlayerRenderer.AVATAR_WIDE))
        player.entity.set("LIVING_ENTITY_ARROW_COUNT", 1)
        player.entity.set("LIVING_ENTITY_STINGER_COUNT", 1)
        player.entity.set("LIVING_ENTITY_FLAGS", 0x04)
        player.entity.data[Entity.POSE_DATA] = Poses.SPIN_ATTACK
        player.frame()
        val names = player.draws().map { it.name }
        assertEquals(names, listOf(ArrowRenderer.NORMAL.name, PlayerRenderer.SPIN_ATTACK_MODEL.name, AvatarRenderer.STINGER.name))

        player.entity.set("LIVING_ENTITY_FLAGS", 0)
        player.frame()
        assertEquals(player.draws().map { it.name }, listOf(ArrowRenderer.NORMAL.name, AvatarRenderer.STINGER.name))
    }

    fun `player textured wings follow the avatar through draw, ghost, outline and glint`() {
        val renderer = EntityRendererTestUtil.create()
        renderer.context.textures::debugTexture.forceSet(DummyTexture())
        val player = renderer.create(RemotePlayerEntity).unsafeCast<AvatarRenderer<*>>()
        player.model = PlayerModel::class.java.allocate().apply {
            this::type.forceSet(SkinModel.WIDE)
            PlayerModel::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(this, SkeletalInstance::class.java.allocate())
            PlayerModel::class.java.getDeclaredField("avatar").apply { isAccessible = true }.set(this, player)
        }
        PlayerRenderer::class.java.getDeclaredField("entry").apply { isAccessible = true }.set(player, player.entity.unsafeCast<RemotePlayerEntity>().resolveAdditional())
        val body = object : DynamicTexture("body") { override val shaderId = 2 }
        val elytra = object : DynamicTexture("elytra") { override val shaderId = 1 }
        val skin = PlayerSkin(body, null, elytra, SkinModel.WIDE, true)
        PlayerRenderer::class.java.getDeclaredField("lookup").apply { isAccessible = true }.set(player, SkinLookup(null, CompletableFuture.completedFuture(skin), false))
        AvatarRenderer::class.java.getDeclaredField("pose").apply { isAccessible = true }.set(player, ModelPose(PlayerRenderer.AVATAR_WIDE))
        player.entity.equipment[EquipmentSlots.CHEST] = ItemStack(
            object : Item(minecraft("elytra")) {},
            components = ItemComponents(added = mapOf(
                minecraft("equippable") to mapOf("slot" to "chest", "asset_id" to "minecraft:elytra"),
                minecraft("enchantment_glint_override") to true,
            )),
        )
        val wings = MountEquipment.Layer(minecraft("elytra"), false, null, player = true)
        MountEquipment.applyReload(MountEquipment.Reloaded(mapOf(minecraft("elytra") to mapOf("wings" to listOf(wings))), emptyMap()))
        val direct = MountEquipment.name("elytra", "wings", minecraft("elytra"))
        try {
            player.frame()
            val model = player.model!!
            assertTrue(model.mask and PlayerModelMeshBuilder.WINGS_BIT != 0)
            assertSame(model.frame!!.wings, elytra)
            assertEquals(model.frame!!.glint, ItemGlint.STANDARD or ItemGlint.ARMOR)
            assertFalse(model.frame!!.outline)
            assertEquals(model.frame!!.passes.map { it.mask to it.alpha }, listOf(model.mask to 1.0f))
            assertEquals(model.outlineInstances.single().avatar, OutlinedFeature.Avatar(model.mask, 2, 1))
            assertFalse(player.draws().any { it.name == direct })

            player.entity.data[Entity.FLAGS_DATA] = 0x40
            player.frame()
            assertFalse(model.frame!!.outline)
            assertSame(model.frame!!.wings, elytra)
            assertEquals(model.frame!!.glint, ItemGlint.STANDARD or ItemGlint.ARMOR)
            assertTrue(model.outlineInstances.isNotEmpty())
            assertFalse(player.draws().any { it.name == direct })

            player.entity.data[Entity.FLAGS_DATA] = 0x20
            spectate(renderer)
            player.frame()
            assertTrue(model.frame!!.alpha < 1.0f)
            assertTrue(model.mask and PlayerModelMeshBuilder.WINGS_BIT != 0)
            assertSame(model.frame!!.wings, elytra)
            assertEquals(model.frame!!.glint, ItemGlint.STANDARD or ItemGlint.ARMOR)
            assertTrue(model.outlineInstances.single().faceCulling)
            assertSame(model.frame!!.passes, model.frame!!.passes)
            val (body, wing) = model.frame!!.passes
            assertEquals(body.mask, model.mask and PlayerModelMeshBuilder.WINGS_BIT.inv())
            assertEquals(body.alpha, LivingModelRenderer.GHOST_ALPHA)
            assertSame(body.settings, PlayerModel.GHOST)
            assertWings(wing)
            assertFalse(player.draws().any { it.name == direct })

            renderer.session.tabList.uuid[renderer.session.player.uuid] = PlayerAdditional("me")
            renderer.session.player.forgetListEntry()
            player.entity.data[Entity.FLAGS_DATA] = 0x60
            player.frame()
            assertTrue(model.frame!!.outline)
            assertWings(model.frame!!.passes.single())
            assertTrue(model.mask and PlayerModelMeshBuilder.WINGS_BIT != 0)
            assertSame(model.frame!!.wings, elytra)
            assertTrue(model.outlineInstances.isNotEmpty())
            assertFalse(player.draws().any { it.name == direct })

            player.entity.data[Entity.FLAGS_DATA] = 0x20
            player.frame()
            assertWings(model.frame!!.passes.single())
            assertTrue(model.outlineInstances.isEmpty())
            assertFalse(player.draws().any { it.name == direct })

            player.entity.equipment.remove(EquipmentSlots.CHEST)
            player.frame()
            assertNull(model.frame)

            player.entity.data[Entity.FLAGS_DATA] = 0x40
            player.frame()
            assertEquals(model.outlineInstances.single().avatar, OutlinedFeature.Avatar(model.mask, 2, 0))
            assertEquals(model.mask and PlayerModelMeshBuilder.WINGS_BIT, 0)
        } finally {
            MountEquipment.applyReload(MountEquipment.Reloaded(emptyMap(), emptyMap()))
        }
    }

    private fun assertWings(pass: PlayerModel.Pass) {
        assertTrue(pass.wings)
        assertEquals(pass.mask, PlayerModelMeshBuilder.WINGS_BIT)
        assertEquals(pass.alpha, 1.0f)
        assertSame(pass.settings, PlayerModel.BODY)
    }

    fun `wings are drawn with the ticked elytra state`() {
        val zombie = EntityRendererTestUtil.create().create(Zombie).unsafeCast<LivingModelRenderer<Zombie>>()
        zombie.entity.equipment[EquipmentSlots.CHEST] = ItemStack(
            object : Item(minecraft("elytra")) {},
            components = ItemComponents(added = mapOf(minecraft("equippable") to mapOf("slot" to "chest", "asset_id" to "minecraft:elytra"))),
        )
        MountEquipment.applyReload(MountEquipment.Reloaded(mapOf(minecraft("elytra") to mapOf("wings" to listOf(MountEquipment.Layer(minecraft("elytra"), false, null)))), emptyMap()))
        fun pitch() = zombie.frame().draws().first { it.name == MountEquipment.name("elytra", "wings", minecraft("elytra")) }.part("left_wing").rotation?.x ?: 0.0f
        try {
            assertEquals(pitch(), 0.0f)
            zombie.entity.forceTick()
            assertEquals(abs(pitch()), 0.07853982f * partial, 1.0E-6f)
            zombie.entity.isFlyingWithElytra = true
            repeat(40) { zombie.entity.forceTick() }
            assertEquals(abs(pitch()), abs(zombie.entity.elytra.x(partial)), 1.0E-6f)
            assertNotEquals(zombie.entity.elytra.x, (PI / 12.0).toFloat(), 1.0E-3f)
        } finally {
            MountEquipment.applyReload(MountEquipment.Reloaded(emptyMap(), emptyMap()))
        }
    }

    fun `cape lean is damped by the fall flying ticks of the entity`() {
        val player = EntityRendererTestUtil.create().create(RemotePlayerEntity).unsafeCast<AvatarRenderer<*>>()
        val entity = player.entity
        entity.forceTeleport(Vec3d(0.0, 0.0, 4.0))
        entity.preTick()
        entity.isFlyingWithElytra = true
        repeat(10) { entity.tick() }
        assertEquals(entity.fallFlyTicks, 10)
        entity.renderInfo.sync()
        player.state.partial = 1.0f
        val pose = ModelPose(PlayerRenderer.AVATAR_WIDE)
        AvatarRenderer::class.java.getDeclaredMethod("cape", LivingRenderState::class.java, ModelPose::class.java, Boolean::class.java).apply { isAccessible = true }.invoke(player, player.state, pose, false)
        assertEquals(pose["cape"].pitch, PlayerMeshes.capeRotation(6.0f, 0.0f, 180.0f).x, 1.0E-5f)
        entity.isFlyingWithElytra = false
        entity.tick()
        assertEquals(entity.fallFlyTicks, 0)
    }

    fun `invisible player does not draw player textured wings directly`() {
        val renderer = EntityRendererTestUtil.create()
        val player = renderer.create(RemotePlayerEntity).unsafeCast<AvatarRenderer<*>>()
        player.model = PlayerModel::class.java.allocate().apply { this::type.forceSet(SkinModel.WIDE) }
        PlayerRenderer::class.java.getDeclaredField("entry").apply { isAccessible = true }.set(player, player.entity.unsafeCast<RemotePlayerEntity>().resolveAdditional())
        val texture = object : DynamicTexture("body") { override val shaderId = 0 }
        val skin = PlayerSkin(texture, null, texture, SkinModel.WIDE, true)
        PlayerRenderer::class.java.getDeclaredField("lookup").apply { isAccessible = true }.set(player, SkinLookup(null, CompletableFuture.completedFuture(skin), false))
        AvatarRenderer::class.java.getDeclaredField("pose").apply { isAccessible = true }.set(player, ModelPose(PlayerRenderer.AVATAR_WIDE))
        player.entity.equipment[EquipmentSlots.CHEST] = ItemStack(
            object : Item(minecraft("elytra")) {},
            components = ItemComponents(added = mapOf(minecraft("equippable") to mapOf("slot" to "chest", "asset_id" to "minecraft:elytra"))),
        )
        val wings = MountEquipment.Layer(minecraft("elytra"), false, null, player = true)
        MountEquipment.applyReload(MountEquipment.Reloaded(mapOf(minecraft("elytra") to mapOf("wings" to listOf(wings))), emptyMap()))
        try {
            player.entity.setInvisible(true)
            player.frame()
            assertFalse(player.draws().any { it.name == MountEquipment.name("elytra", "wings", minecraft("elytra")) })
        } finally {
            MountEquipment.applyReload(MountEquipment.Reloaded(emptyMap(), emptyMap()))
        }
    }
}
