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

package org.libreblock.gui.rendering.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import java.util.concurrent.CompletableFuture
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Axolotl
import org.libreblock.data.entities.entities.animal.CopperGolem
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Sniffer
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.animal.Wolf
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.water.Dolphin
import org.libreblock.data.entities.entities.animation.BinaryAnimator
import org.libreblock.data.entities.entities.boss.wither.WitherBoss
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.display.BlockDisplayEntity
import org.libreblock.data.entities.entities.Breeze
import org.libreblock.data.entities.entities.monster.Creeper
import org.libreblock.data.entities.entities.monster.Enderman
import org.libreblock.data.entities.entities.monster.SulfurCube
import org.libreblock.data.entities.entities.monster.Warden
import org.libreblock.data.entities.entities.monster.raid.Evoker
import org.libreblock.data.entities.entities.monster.raid.Illusioner
import org.libreblock.data.entities.entities.monster.raid.Pillager
import org.libreblock.data.entities.entities.monster.raid.SpellcasterIllager
import org.libreblock.data.entities.entities.monster.raid.Vindicator
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.entities.entities.projectile.ThrownTrident
import org.libreblock.data.entities.entities.vehicle.ChestMinecart
import org.libreblock.data.entities.entities.vehicle.Minecart
import org.libreblock.data.entities.leash.Leash
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.leash.LeashFeature
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.boss.WitherRenderer
import org.libreblock.gui.rendering.entities.renderer.living.animal.CopperGolemRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.DolphinRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.EndermanRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.IllagerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WornHead
import org.libreblock.gui.rendering.entities.renderer.living.monster.BreezeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.CreeperRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.skin.ExpiringCache
import org.libreblock.gui.rendering.system.base.texture.skin.PlayerSkin
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTexture
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration
import kotlin.time.TimeSource

@Test(groups = ["entity_renderer", "rendering"])
class AuditGapsTest {
    private fun EntityRenderer<*>.frame() {
        // items of the shared registries can carry a model another test loaded, which draws with the tints
        renderer.context::tints.forceSet(TintManager(renderer.context))
        updateVisibility(EntityVisibilityLevels.VISIBLE)
        TickTimer.GAME.withResidual(PARTIAL) { update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
    }
    private fun EntityRenderer<*>.draws(): List<ModelDrawFeature.Draw> = when (this) {
        is LivingModelRenderer<*> -> opaque.draws + translucent.draws
        is ModelEntityRenderer<*> -> opaque.draws + translucent.draws
        else -> emptyList()
    }
    private fun Entity.stack(name: String) = ItemStack(session.registries.item[minecraft(name)]!!)
    fun `leashes collect ropes and end lights including quad leashes, copies and display entities`() {
        val renderer = EntityRendererTestUtil.create()
        val wolf = renderer.create(Wolf)
        val pig = renderer.create(Pig)
        wolf.entity.attachment.attached = pig.entity
        wolf.frame()
        val feature = wolf.features.filterIsInstance<LeashFeature>().single()
        assertEquals(feature.layer, EntityLayer.Opaque)
        val drawer = EntityDrawer(renderer)
        feature.compute()
        feature.collect(drawer)
        drawer.prepare()
        assertEquals(drawer.size, 1)
        assertEquals(feature.ropes.size, 1)
        assertEquals(feature.placements.size, 1)
        assertEquals(feature.placements.single().size, 1)
        assertEquals(wolf.entity.renderInfo.partial, PARTIAL)
        val partial = PARTIAL
        val holderPartial = PARTIAL
        assertEquals(feature.lights.single().first, EntityLight.leash(wolf.entity, partial, wolf.entity.session.world::getLight))
        assertEquals(feature.lights.single().second, EntityLight.leash(pig.entity, holderPartial, pig.entity.session.world::getLight))
        assertEquals(feature.ropes.single(), Leash.ropes(wolf.entity, pig.entity, partial, holderPartial).single())
        val player = renderer.session.player
        player.init()
        renderer.session.camera.entity = player
        wolf.entity.attachment.attached = player
        wolf.frame()
        feature.compute()
        feature.collect(EntityDrawer(renderer))
        assertEquals(feature.ropes.single(), Leash.ropes(wolf.entity, player, partial, PARTIAL, true).single())
        val horse = renderer.create(Horse)
        val ghast = renderer.create(HappyGhast)
        horse.entity.attachment.attached = ghast.entity
        horse.frame()
        val quad = horse.features.filterIsInstance<LeashFeature>().single()
        quad.compute()
        quad.collect(EntityDrawer(renderer))
        assertEquals(quad.ropes.size, 4)
        assertEquals(quad.lights.size, 4)
        assertEquals(quad.placements.single().size, 4)
        val display = renderer.create(BlockDisplayEntity)
        display.entity.attachment.attached = pig.entity
        display.frame()
        val displayLeash = display.features.filterIsInstance<LeashFeature>().single()
        displayLeash.compute()
        displayLeash.collect(EntityDrawer(renderer))
        assertEquals(displayLeash.ropes.size, 1)
        assertEquals(displayLeash.placements.size, 1)
    }

    fun `leash of an invisible glowing entity is drawn without an outline and before its name`() {
        val renderer = EntityRendererTestUtil.create()
        val wolf = renderer.create(Wolf)
        wolf.entity.attachment.attached = renderer.create(Pig).entity
        wolf.entity.data[Entity.FLAGS_DATA] = 0x60
        wolf.frame()
        val drawer = EntityDrawer(renderer)
        wolf.leash.compute()
        wolf.collect(drawer)
        assertEquals(wolf.leash.placements.single().size, 1)
        assertTrue(drawer.meshOutlines().none { (it.first as Any) === wolf.leash })
        val features = wolf.features.toList()
        assertTrue(features.indexOf(wolf.leash) < features.indexOf(wolf.score))
        assertTrue(features.indexOf(wolf.leash) < features.indexOf(wolf.name))
    }

    fun `a moved render position shifts the whole rope without changing its shape`() {
        val renderer = EntityRendererTestUtil.create()
        val wolf = renderer.create(Wolf)
        val pig = renderer.create(Pig).entity
        pig.forceTeleport(Vec3d(3.0, 1.0, 2.0))
        wolf.entity.attachment.attached = pig
        wolf.frame()
        wolf.leash.compute()
        wolf.leash.collect(EntityDrawer(renderer))
        val (start, end) = wolf.leash.placements.single().single()
        wolf.positionOverride = wolf.entity.renderInfo.position + Vec3d(0.0, 5.0, 0.0)
        wolf.leash.compute()
        wolf.leash.collect(EntityDrawer(renderer))
        val (movedStart, movedEnd) = wolf.leash.placements.single().single()
        assertEquals(movedStart.y - start.y, 5.0f, 1e-5f)
        assertEquals(movedEnd.y - end.y, 5.0f, 1e-5f)
    }
    fun `eyes emissive and swirl layers use full bright effective light`() {
        val renderer = EntityRendererTestUtil.create()
        val enderman = renderer.create(Enderman).unsafeCast<LivingModelRenderer<Enderman>>()
        enderman.frame()
        assertNotEquals(enderman.light, LightLevel.MAX)
        val base = enderman.opaque.draws.single { it.name == EndermanRenderer.BODY.name }
        assertEquals(base.effectiveLight, enderman.light.raw.toInt())
        assertNotEquals(base.effectiveLight, 0xFF)
        val eyes = enderman.translucent.draws.first { it.name == EndermanRenderer.EYES.name }
        assertTrue(eyes.eyes)
        assertFalse(eyes.emissive)
        assertEquals(eyes.effectiveLight, 0xFF)
        val warden = renderer.create(Warden).unsafeCast<LivingModelRenderer<Warden>>()
        warden.entity.age = 1
        warden.frame()
        val layers = warden.translucent.draws.filter { it.name.path.contains("/warden_") }
        assertTrue(layers.isNotEmpty())
        assertTrue(layers.all { it.emissive && !it.eyes && it.effectiveLight == 0xFF && it.overlay == warden.layerOverlay })
        val creeper = renderer.create(Creeper).unsafeCast<LivingModelRenderer<Creeper>>()
        val charged = Creeper::class.java.getDeclaredField("IS_CHARGED_DATA").apply { isAccessible = true }.get(null) as EntityDataField
        creeper.entity.data[charged] = true
        creeper.frame()
        val energy = creeper.translucent.draws.first { it.name == CreeperRenderer.CHARGED.name }
        assertEquals(energy.effectiveLight, 0xFF)
        assertEquals(energy.tint, RGBColor(0x808080))
        val wither = renderer.create(WitherBoss).unsafeCast<LivingModelRenderer<WitherBoss>>()
        val health = LivingEntity::class.java.getDeclaredField("HEALTH_DATA").apply { isAccessible = true }.get(null) as EntityDataField
        wither.entity.data[health] = 1.0f
        wither.frame()
        val armor = wither.translucent.draws.first { it.name == WitherRenderer.ARMOR.name }
        assertEquals(armor.effectiveLight, 0xFF)
        assertEquals(armor.tint, RGBColor(0x808080))
    }

    fun `copper golem saddle draws a full sized block in the animated head frame`() {
        val golem = EntityRendererTestUtil.create().create(CopperGolem).unsafeCast<CopperGolemRenderer>()
        golem.renderer.context.apply { this::tints.forceSet(TintManager(this)) }
        val entity = golem.entity
        val antenna = golem.features.filterIsInstance<BlockFeature>().single()
        entity.equipment[EquipmentSlots.SADDLE] = entity.stack("poppy")
        golem.frame()
        assertEquals(antenna.state?.block?.identifier, minecraft("poppy"))
        val transform = antenna.transform!!.unsafe
        val feet = (entity.renderInfo.position - golem.renderer.context.camera.offset.offset).y.toFloat()
        assertEquals((transform * Vec3f(0.5f, 0.0f, 0.5f)).y - feet, 1.4385f, 1e-5f)
        assertEquals((transform * Vec3f(0.5f, 1.0f, 0.5f)).y - feet, 2.4385f, 1e-5f)

        entity.equipment[EquipmentSlots.SADDLE] = entity.stack("stick")
        golem.frame()
        assertNull(antenna.state)
        assertNull(antenna.transform)
    }

    fun `flower beds on the copper golem antenna are moved by a quarter block`() {
        val renderer = EntityRendererTestUtil.create(createSession().apply { registries.parent = CreativeTestUtil.vanilla })
        val golem = renderer.create(CopperGolem).unsafeCast<CopperGolemRenderer>()
        val entity = golem.entity
        val antenna = golem.features.filterIsInstance<BlockFeature>().single()
        entity.equipment[EquipmentSlots.SADDLE] = entity.stack("poppy")
        golem.frame()
        val expected = antenna.transform!!.unsafe * Vec3f(0.5f, 0.0f, 0.75f)
        for (name in listOf("wildflowers", "pink_petals")) {
            entity.equipment[EquipmentSlots.SADDLE] = entity.stack(name)
            golem.frame()
            assertEquals(antenna.state?.block?.identifier, minecraft(name))
            val moved = antenna.transform!!.unsafe * Vec3f(0.25f, 0.0f, 0.5f)
            assertEquals(moved.x, expected.x, 1e-5f)
            assertEquals(moved.y, expected.y, 1e-5f)
            assertEquals(moved.z, expected.z, 1e-5f)
        }
    }

    fun `invisible glowing copper golem keeps its antenna but loses its eyes`() {
        val renderer = EntityRendererTestUtil.create(createSession().apply { registries.parent = CreativeTestUtil.vanilla })
        val golem = renderer.create(CopperGolem).unsafeCast<CopperGolemRenderer>()
        val entity = golem.entity
        val component = ItemComponents(added = mapOf(minecraft("block_state") to listOf(mapOf("name" to "axis", "value" to "x"))))
        entity.equipment[EquipmentSlots.SADDLE] = entity.stack("oak_log").copy(components = component)
        val textures = listOf("copper_golem_eyes", "copper_golem_eyes_exposed", "copper_golem_eyes_weathered", "copper_golem_eyes_oxidized")
        for ((oxidation, texture) in textures.withIndex()) {
            entity.data[16] = oxidation
            golem.frame()
            val eyes = golem.translucent.draws.single { it.eyes }
            val model = CopperGolemRenderer.EYES.getValue(CopperGolem.Oxidation.entries[oxidation])
            assertEquals(eyes.name, model.name)
            assertEquals(model.resource.texture(), minecraft("textures/entity/copper_golem/$texture.png"))
        }

        entity.data[Entity.FLAGS_DATA] = 0x60
        golem.frame()
        assertTrue(golem.state.glowing)
        assertTrue(golem.draws().none { it.eyes })
        val antenna = golem.features.filterIsInstance<BlockFeature>().single()
        assertEquals(antenna.state?.block?.identifier, minecraft("oak_log"))
        assertEquals(antenna.state?.getOrNull(BlockProperties.AXIS)?.name, "X")
        val drawer = EntityDrawer(renderer)
        golem.collect(drawer)
        assertTrue(drawer.meshOutlines().any { it.first === antenna })
    }

    fun `adult and baby dolphin carry the main hand item from the living layer pose`() {
        val dolphin = EntityRendererTestUtil.create().create(Dolphin).unsafeCast<DolphinRenderer>()
        dolphin.renderer.context.apply { this::tints.forceSet(TintManager(this)) }
        val entity = dolphin.entity
        val carried = dolphin.features.filterIsInstance<ItemFeature>().single()
        val stack = entity.stack("cod")
        entity.equipment[EquipmentSlots.MAIN_HAND] = stack
        entity.setVelocity(Vec3d(0.3, 0.0, 0.0))
        assertEquals(carried.display, DisplayPositions.GROUND)
        val offsets = mapOf(
            0.0f to Vec3f(0.0f, 1.0f, -1.0f),
            -30.0f to Vec3f(0.0f, 0.75f, -0.75f),
            30.0f to Vec3f(0.0f, 1.4f, -0.9f),
            -60.0f to Vec3f(0.0f, 0.5f, -0.5f),
            60.0f to Vec3f(0.0f, 1.8f, -0.8f),
        )
        for (baby in listOf(false, true)) {
            entity.isBaby = baby
            for ((pitch, offset) in offsets) {
                val rotation = EntityRotation(0.0f, pitch)
                entity.forceRotate(rotation)
                entity.physics.oldRotation = rotation
                dolphin.frame()
                assertEquals(dolphin.state.headPitch, pitch)
                assertEquals(carried.stack, stack)
                val base = dolphin.opaque.draws.single().matrix
                val item = carried.transform!!.unsafe
                for (point in listOf(Vec3f.EMPTY, Vec3f(1.0f, 2.0f, 3.0f))) {
                    val expected = base * (point + offset)
                    val actual = item * point
                    assertEquals(actual.x, expected.x, 1e-5f)
                    assertEquals(actual.y, expected.y, 1e-5f)
                    assertEquals(actual.z, expected.z, 1e-5f)
                }
            }
        }
        entity.setInvisible(true)
        dolphin.frame()
        assertEquals(carried.stack, stack)
        entity.equipment[EquipmentSlots.MAIN_HAND] = null
        entity.equipment[EquipmentSlots.OFF_HAND] = stack
        dolphin.frame()
        assertNull(carried.stack)
        assertNull(carried.transform)
    }

    fun `invisible breeze still submits eyes and wind but no base`() {
        val renderer = EntityRendererTestUtil.create().create(Breeze).unsafeCast<BreezeRenderer>()
        renderer.entity.setInvisible(true)
        renderer.frame()
        val names = renderer.draws().map { it.name }
        assertFalse(BreezeRenderer.BASE.name in names)
        assertTrue(BreezeRenderer.EYES.name in names)
        assertTrue(BreezeRenderer.WIND.name in names)
    }
    fun `invisible illusioner draws four copies with worn layers and grows the culling box`() {
        val renderer = EntityRendererTestUtil.create().create(Illusioner).unsafeCast<LivingModelRenderer<Illusioner>>()
        val stack = renderer.entity.stack("skeleton_skull")
        renderer.entity.equipment[EquipmentSlots.HEAD] = stack
        renderer.entity.setInvisible(true)
        renderer.frame()
        val skullName = WornHead.name(WornHead.skull(stack)!!)
        val draws = renderer.draws()
        assertEquals(draws.count { it.name == IllagerRenderer.ILLUSIONER_MODEL.name }, 4)
        assertEquals(draws.count { it.name == skullName }, 4)
        val base = renderer.entity.defaultAABB!! + renderer.entity.physics.position
        assertEquals(renderer.cullingBox(0.0f), AABB(base.min.x - 3.0, base.min.y, base.min.z - 3.0, base.max.x + 3.0, base.max.y, base.max.z + 3.0))
    }
    fun `every illager with a dragon head is culled by its grown box`() {
        val renderer = EntityRendererTestUtil.create()
        val uses = EntityRenderer::class.java.getDeclaredMethod("getUsesCullingBox").apply { isAccessible = true }
        for (factory in listOf(Pillager, Vindicator, Evoker, Illusioner)) {
            val illager = renderer.create(factory).unsafeCast<EntityRenderer<Entity>>()
            assertEquals(uses.invoke(illager), factory === Illusioner)
            illager.entity.unsafeCast<LivingEntity>().equipment[EquipmentSlots.HEAD] = illager.entity.stack("dragon_head")
            assertTrue(uses.invoke(illager) as Boolean, factory.identifier.toString())
        }
    }
    fun `sulfur cube wears the profile skin of a player head cutout`() {
        val renderer = EntityRendererTestUtil.create()
        val profile = mapOf("name" to "sulfur-cube-worn-head-test-profile")
        val default = minecraft(BlockEntityModelRegistry.playerHeadTexture(BlockEntityRenderLogic.profileSkinIndex(profile))).texture()
        renderer.context.prepare(mapOf(), mapOf(default to png(64, 64, -1)))
        renderer.context.textures.static.create(default)
        renderer.context.upload()
        val skin = DummyDynamicTexture(profile)
        @Suppress("UNCHECKED_CAST")
        val cache = ProfileSkins::class.java.getDeclaredField("cache").apply { isAccessible = true }.get(ProfileSkins) as ExpiringCache<Any, CompletableFuture<PlayerSkin?>?>
        cache.getOrPut(profile) { CompletableFuture.completedFuture(PlayerSkin(skin, null, null, SkinModel.WIDE, false)) }
        val cube = renderer.create(SulfurCube).unsafeCast<LivingModelRenderer<SulfurCube>>()
        val stack = ItemStack(cube.entity.stack("player_head").item, components = ItemComponents(mapOf(minecraft("profile") to profile)))
        cube.entity.equipment[EquipmentSlots.BODY] = stack
        val name = WornHead.name(WornHead.skull(stack)!!)
        fun head(): ModelDrawFeature.Draw {
            cube.frame()
            return cube.opaque.draws.single { it.name == name }
        }
        assertNull(head().texture)
        skin.state = DynamicTextureState.LOADED
        assertSame(head().texture!!.texture, skin)
    }
    fun `adult axolotl blends its pose by the animators`() {
        val axolotl = EntityRendererTestUtil.create().create(Axolotl).unsafeCast<LivingModelRenderer<Axolotl>>()
        fun leg(): Float {
            axolotl.frame()
            return axolotl.draws().single().poses.entries.single { it.key.endsWith("left_hind_leg") }.value.rotation!!.x
        }
        val rest = leg()
        repeat(5) { axolotl.entity.playingDeadAnimator.tick(true) }
        val half = leg()
        repeat(6) { axolotl.entity.playingDeadAnimator.tick(true) }
        val dead = leg()
        assertEquals(rest, 0.0f)
        assertEquals(half, 1.4137167f * BinaryAnimator.inOutSine(0.45f), 1.0E-6f)
        assertEquals(dead, 1.4137167f, 1.0E-6f)
    }

    fun `an unknown spell id above 5 still casts`() {
        for (factory in listOf(Evoker, Illusioner)) for ((id, casting) in listOf(6 to true, 5 to true, 0 to false, -1 to false)) {
            val renderer = EntityRendererTestUtil.create().create(factory)
            renderer.entity.data[SpellcasterIllager.SPELL_DATA] = id.toByte()
            renderer.frame()
            val pose = IllagerRenderer::class.java.getDeclaredField("pose").apply { isAccessible = true }.get(renderer) as ModelPose
            assertEquals(pose["arms"].visible, !casting, "$id")
            assertEquals(pose["right_arm"].visible, casting, "$id")
            assertEquals(IllagerRenderer::class.java.getDeclaredMethod("drawsHeld").apply { isAccessible = true }.invoke(renderer), casting, "$id")
        }
    }

    fun `renderer culling box growths`() {
        val renderer = EntityRendererTestUtil.create()
        val pig = renderer.create(Pig)
        pig.entity.equipment[EquipmentSlots.HEAD] = pig.entity.stack("dragon_head")
        assertEquals(pig.cullingBox(0.0f), (pig.entity.defaultAABB!! + pig.entity.physics.oldPosition).grow(0.5))
        val ghast = renderer.create(HappyGhast)
        val ghastBase = ghast.entity.defaultAABB!! + ghast.entity.physics.oldPosition
        assertEquals(ghast.cullingBox(0.0f), AABB(ghastBase.min.x, ghastBase.min.y - (ghastBase.max.y - ghastBase.min.y) * 0.5, ghastBase.min.z, ghastBase.max.x, ghastBase.max.y, ghastBase.max.z))
        val sniffer = renderer.create(Sniffer)
        assertEquals(sniffer.cullingBox(0.0f), (sniffer.entity.defaultAABB!! + sniffer.entity.physics.oldPosition).grow(0.6))
        val trident = renderer.create(ThrownTrident)
        assertEquals(trident.cullingBox(0.0f), (trident.entity.defaultAABB!! + trident.entity.physics.oldPosition).grow(1.5))
        val cart = renderer.create(ChestMinecart)
        val cartBase = cart.entity.defaultAABB!! + cart.entity.physics.oldPosition
        val growth = cart.entity.blockYOffset * 0.75 / 16.0
        assertEquals(cart.cullingBox(0.0f), AABB(cartBase.min.x, cartBase.min.y, cartBase.min.z, cartBase.max.x, cartBase.max.y + growth, cartBase.max.z))
        val plain = renderer.create(Minecart)
        assertEquals(plain.cullingBox(0.0f), plain.entity.defaultAABB!! + plain.entity.physics.oldPosition)
    }
    fun `marker armor stand draws without outline and nothing while invisible`() {
        val renderer = EntityRendererTestUtil.create().create(ArmorStand).unsafeCast<LivingModelRenderer<ArmorStand>>()
        renderer.entity.data[ArmorStand.FLAGS_DATA] = 0x10.toByte()
        renderer.frame()
        val draw = renderer.draws().single()
        assertFalse(draw.outline)
        renderer.entity.data[ArmorStand.FLAGS_DATA] = (0x10 or 0x01).toByte()
        renderer.entity.setInvisible(true)
        renderer.entity.data[Entity.FLAGS_DATA] = (renderer.entity.data.get(Entity.FLAGS_DATA, 0) or 0x40).toByte()
        renderer.frame()
        assertTrue(renderer.draws().isEmpty())
    }

    private companion object {
        const val PARTIAL = 0.5f
    }
}
