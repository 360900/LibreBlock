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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Breeze
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mannequin
import org.libreblock.data.entities.entities.animal.Chicken
import org.libreblock.data.entities.entities.animal.CopperGolem
import org.libreblock.data.entities.entities.animal.HappyGhast
import org.libreblock.data.entities.entities.animal.Mooshroom
import org.libreblock.data.entities.entities.animal.Panda
import org.libreblock.data.entities.entities.animal.Parrot
import org.libreblock.data.entities.entities.animal.Rabbit
import org.libreblock.data.entities.entities.animal.SnowGolem
import org.libreblock.data.entities.entities.animation.FlapAnimation
import org.libreblock.data.entities.entities.animal.hoglin.Hoglin
import org.libreblock.data.entities.entities.animal.horse.Camel
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.entities.entities.monster.Creaking
import org.libreblock.data.entities.entities.monster.Guardian
import org.libreblock.data.entities.entities.monster.MagmaCube
import org.libreblock.data.entities.entities.monster.Phantom
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.entities.entities.monster.Slime
import org.libreblock.data.entities.entities.monster.SulfurCube
import org.libreblock.data.entities.entities.monster.Warden
import org.libreblock.data.entities.entities.monster.Zoglin
import org.libreblock.data.entities.entities.monster.piglin.Piglin
import org.libreblock.data.entities.entities.monster.raid.Ravager
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.properties.ResolvableProfile
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.entities.entities.vehicle.TNTMinecart
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.block.flashing.FlashingBlockFeature
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.KeyframeAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.BreezeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.HappyGhastRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.ShulkerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.SlimeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.SulfurCubeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.AvatarRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.MannequinRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PandaRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.WolfRenderer
import org.libreblock.gui.rendering.entities.renderer.projectile.ArrowRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.system.base.texture.skin.SkinManager
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkinProvider
import org.libreblock.gui.rendering.system.base.texture.skin.vanilla.DefaultSkins
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.reflect.Modifier
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit.SECONDS
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.reflect.full.declaredMemberFunctions
import kotlin.reflect.jvm.isAccessible
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** rendering/entity-models: renderers read the entity's animation state at the partial tick. */
@Test(groups = ["entity_renderer", "rendering"])
class EntityStateAnimationTest {

    private fun <E : LivingEntity> render(factory: EntityFactory<E>, partial: Float = 0.0f, setup: (E) -> Unit = {}): LivingModelRenderer<E> {
        val renderer = EntityRendererTestUtil.create().create(factory).unsafeCast<LivingModelRenderer<E>>()
        setup(renderer.entity)
        renderer.redraw(partial)
        return renderer
    }

    private fun LivingModelRenderer<*>.redraw(partial: Float) {
        TickTimer.GAME.withResidual(partial) { update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
    }

    private val LivingModelRenderer<*>.draws get() = opaque.draws + translucent.draws

    private fun LivingModelRenderer<*>.part(name: String, draw: Int = 0) = draws[draw].part(name)

    private fun ModelDrawFeature.Draw.part(name: String): CodeModelRenderer.PartPose {
        return poses.entries.singleOrNull { it.key == name || it.key.endsWith(".$name") }?.value ?: throw AssertionError("No part $name in ${poses.keys}")
    }

    /** Sets the [Entity] data field the entity's class declares under [name], as entity metadata would. */
    private fun Entity.set(name: String, value: Any) {
        val field = generateSequence<Class<*>>(this::class.java) { it.superclass }.flatMap { it.declaredFields.asSequence() }
            .filter { Modifier.isStatic(it.modifiers) && it.type == EntityDataField::class.java }
            .map { it.isAccessible = true; it.get(null) as EntityDataField }
            .single { name in it.names }
        set(field, value)
    }

    private fun Entity.set(field: EntityDataField, value: Any) {
        val registries = session.registries
        data[registries.getEntityDataIndex(field) ?: (1000 + registries.entityDataIndexMap.size).also { registries.entityDataIndexMap[field] = it }] = value
    }

    private fun flap(entity: LivingEntity, flap: FlapAnimation) {
        entity.physics.onGround = false
        flap.tick(entity, true)
        flap.tick(entity, true)
    }

    private fun Mannequin.awaitSkinLookup() {
        val field = Mannequin::class.java.getDeclaredField("lookup").apply { isAccessible = true }
        val lookup = field[this] as CompletableFuture<*>
        lookup.get(30, SECONDS)
    }

    fun `mannequin applies a profile skin at the next client tick`() {
        val render = EntityRendererTestUtil.create()
        EntityDataLayout.load(render.session.registries)
        val textures = render.context.textures
        render.context::queue.forceSet(Queue())
        val skins = SkinManager(textures)
        val assets = MemoryAssetsManager()
        val image = EntityStateAnimationTest::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readBytes()
        for (index in 0 until DefaultSkins.SIZE) assets.push(DefaultSkins.texture(index), image)
        render.session.assets += assets
        val provider = DefaultSkinProvider(textures.dynamic)
        provider.initialize()
        skins::default.forceSet(provider)
        textures::skins.forceSet(skins)
        SkinManager.DEFAULT_OVERRIDE = true
        try {
            val renderer = render.create(Mannequin) as MannequinRenderer
            val entity = renderer.entity
            val time = TimeSource.Monotonic.markNow()
            renderer.update(time, Duration.ZERO)
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(0))
            val profileId = UUID(0, 1)
            val username = "TestUser"
            entity.data[17] = mapOf("profile_kind" to 0, "username" to username, "uuid" to profileId, "properties" to emptyList<Any>(), "body" to null, "cape" to null, "elytra" to null, "model" to null)
            entity.awaitSkinLookup()
            renderer.update(time, Duration.ZERO)
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(0))
            entity.forceTick()
            renderer.update(time, Duration.ZERO)
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(profileId)))

            val dynamicData = mapOf<String, Any?>("profile_kind" to 0, "username" to username, "uuid" to null, "properties" to emptyList<Any>(), "body" to null, "cape" to null, "elytra" to null, "model" to null)
            val staleProfile = ResolvableProfile.of(dynamicData + ("username" to "StaleUser"))
            val staleIndex = DefaultSkins.index(staleProfile.id)
            assertEquals(skins.lookup(staleProfile, entity.session.tabList).join()?.texture?.identifier, DefaultSkins.texture(staleIndex))
            val resolvedId = generateSequence(2L) { it + 1 }.map { UUID(0, it) }.first { DefaultSkins.index(it) != DefaultSkins.index(profileId) && DefaultSkins.index(it) != staleIndex }
            entity.session.tabList.uuid[resolvedId] = PlayerAdditional(username)
            entity.data[17] = dynamicData
            entity.forceTick()
            renderer.update(time, Duration.ZERO)
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(resolvedId)))
            val recreated = MannequinRenderer(render, entity)
            recreated.update(time, Duration.ZERO)
            assertEquals(recreated.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(resolvedId)))
        } finally {
            SkinManager.DEFAULT_OVERRIDE = false
        }
    }

    fun `mannequin reuses a cached profile lookup for 300 s after its last access`() {
        val render = EntityRendererTestUtil.create()
        EntityDataLayout.load(render.session.registries)
        val textures = render.context.textures
        render.context::queue.forceSet(Queue())
        var now = 0L
        val skins = SkinManager(textures, clock = { now })
        val assets = MemoryAssetsManager()
        val image = EntityStateAnimationTest::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readBytes()
        for (index in 0 until DefaultSkins.SIZE) assets.push(DefaultSkins.texture(index), image)
        render.session.assets += assets
        val provider = DefaultSkinProvider(textures.dynamic)
        provider.initialize()
        skins::default.forceSet(provider)
        textures::skins.forceSet(skins)
        SkinManager.DEFAULT_OVERRIDE = true
        try {
            val renderer = render.create(Mannequin) as MannequinRenderer
            val entity = renderer.entity
            val time = TimeSource.Monotonic.markNow()
            renderer.update(time, Duration.ZERO)
            val profile = mapOf<String, Any?>("profile_kind" to 0, "username" to "TestUser", "uuid" to null, "properties" to emptyList<Any>(), "body" to null, "cape" to null, "elytra" to null, "model" to null)
            val offline = ResolvableProfile(null, "TestUser", emptyList(), dynamic = true).id
            entity.data[17] = profile
            entity.forceTick()
            renderer.update(time, Duration.ZERO)
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(offline)))
            val resolved = generateSequence(2L) { it + 1 }.map { UUID(0, it) }.first { DefaultSkins.index(it) != DefaultSkins.index(offline) }
            entity.session.tabList.uuid[resolved] = PlayerAdditional("testuser")
            fun receive() {
                entity.data[17] = profile
                entity.forceTick()
                renderer.update(time, Duration.ZERO)
            }
            now += 100.seconds.inWholeNanoseconds
            receive()
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(offline)))
            now += 299.seconds.inWholeNanoseconds
            receive()
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(offline)))
            now += 301.seconds.inWholeNanoseconds
            entity.forceTick()
            renderer.update(time, Duration.ZERO)
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(offline)))
            receive()
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(resolved)))
        } finally {
            SkinManager.DEFAULT_OVERRIDE = false
        }
    }

    fun `mannequin uses the player arm poses, spyglass head, spin layer and swim rotations`() {
        val render = EntityRendererTestUtil.create()
        EntityDataLayout.load(render.session.registries)
        val textures = render.context.textures
        render.context::queue.forceSet(Queue())
        val skins = SkinManager(textures)
        val assets = MemoryAssetsManager()
        val image = EntityStateAnimationTest::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readBytes()
        for (index in 0 until DefaultSkins.SIZE) assets.push(DefaultSkins.texture(index), image)
        render.session.assets += assets
        val provider = DefaultSkinProvider(textures.dynamic)
        provider.initialize()
        skins::default.forceSet(provider)
        textures::skins.forceSet(skins)
        SkinManager.DEFAULT_OVERRIDE = true
        try {
            val renderer = render.create(Mannequin) as MannequinRenderer
            val time = TimeSource.Monotonic.markNow()
            renderer.update(time, Duration.ZERO)
            val entity = renderer.entity
            renderer.model = PlayerModel::class.java.allocate().apply { this::type.forceSet(SkinModel.WIDE) }
            AvatarRenderer::class.java.getDeclaredField("pose").apply { isAccessible = true }.set(renderer, ModelPose(PlayerRenderer.AVATAR_WIDE))
            entity.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(render.session.registries.item[minecraft("spyglass")]!!)
            entity.set("LIVING_ENTITY_ARROW_COUNT", 1)
            entity.set("LIVING_ENTITY_STINGER_COUNT", 1)
            entity.set("LIVING_ENTITY_FLAGS", 0x05)
            renderer.update(time, Duration.ZERO)
            val right = renderer.model!!.frame!!.poses.entries.first { it.key == "right_arm" || it.key.endsWith(".right_arm") }.value.rotation!!
            assertEquals(right.x, -1.9198622f, 1.0E-5f)
            assertEquals(right.y, -Math.PI.toFloat() / 12.0f, 1.0E-5f)
            assertTrue(renderer.features.filterIsInstance<ItemFeature>().any { it.display == DisplayPositions.HEAD && it.stack != null })
            assertEquals((renderer.opaque.draws + renderer.translucent.draws).map { it.name }, listOf(ArrowRenderer.NORMAL.name, PlayerRenderer.SPIN_ATTACK_MODEL.name, AvatarRenderer.STINGER.name))

            entity.set("LIVING_ENTITY_FLAGS", 0x01)
            entity.data[Entity.POSE_DATA] = org.libreblock.data.entities.Poses.SWIMMING
            entity::swimAmount.forceSet(1.0f)
            entity::oldSwimAmount.forceSet(1.0f)
            renderer.update(time, Duration.ZERO)
            val placement = EntityRenderLogic.Placement(bodyRotation = renderer.state.bodyRotation, height = renderer.state.height, scale = renderer.state.scale)
            val rotations = LivingModelRenderer::class.declaredMemberFunctions.single { it.name == "rotations" }.apply { isAccessible = true }
            val actual = MMat4f().also { rotations.call(renderer, it, placement) }
            val expected = MMat4f().also {
                EntityRenderLogic.rotations(it, placement)
                it.rotateXAssign(-Math.PI.toFloat() / 2.0f)
                it.translateAssign(Vec3f(0.0f, -1.0f, 0.3f))
            }
            for (row in 0 until 4) for (column in 0 until 4) assertEquals(actual[row, column], expected[row, column], 1.0E-5f)
        } finally {
            SkinManager.DEFAULT_OVERRIDE = false
        }
    }

    fun `mannequin looks up a profile received before its renderer is created`() {
        val render = EntityRendererTestUtil.create()
        EntityDataLayout.load(render.session.registries)
        val textures = render.context.textures
        render.context::queue.forceSet(Queue())
        val skins = SkinManager(textures)
        val assets = MemoryAssetsManager()
        val image = EntityStateAnimationTest::class.java.getResourceAsStream("/skins/eb10f73d4ade6b8fb24b51eace59ddb037b84677d48086833b746f7eb076995b.png")!!.readBytes()
        for (index in 0 until DefaultSkins.SIZE) assets.push(DefaultSkins.texture(index), image)
        render.session.assets += assets
        val provider = DefaultSkinProvider(textures.dynamic)
        provider.initialize()
        skins::default.forceSet(provider)
        textures::skins.forceSet(skins)
        SkinManager.DEFAULT_OVERRIDE = true
        try {
            val entity = render.createEntity(Mannequin)
            val profileId = UUID(0, 1)
            entity.data[17] = mapOf("profile_kind" to 0, "username" to "TestUser", "uuid" to profileId, "properties" to emptyList<Any>(), "body" to null, "cape" to null, "elytra" to null, "model" to null)
            val time = TimeSource.Monotonic.markNow()
            val renderer = MannequinRenderer(render, entity)
            entity.awaitSkinLookup()
            assertEquals(entity.skin?.texture?.identifier, DefaultSkins.texture(0))
            entity.forceTick()
            assertEquals(entity.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(profileId)))
            renderer.update(time, Duration.ZERO)
            assertEquals(renderer.skin?.texture?.identifier, DefaultSkins.texture(DefaultSkins.index(profileId)))
        } finally {
            SkinManager.DEFAULT_OVERRIDE = false
        }
    }

    fun `piglin and hoglin shake unless immune no ai or nether`() {
        val piglin = render(Piglin)
        assertTrue(piglin.state.shaking)
        piglin.entity.set("ABSTRACT_PIGLIN_IMMUNE_TO_ZOMBIFICATION", true)
        piglin.redraw(0.0f)
        assertFalse(piglin.state.shaking)
        piglin.entity.set("ABSTRACT_PIGLIN_IMMUNE_TO_ZOMBIFICATION", false)
        piglin.entity.set("MOB_FLAGS", 0x01.toByte())
        piglin.redraw(0.0f)
        assertFalse(piglin.state.shaking)
        piglin.entity.set("MOB_FLAGS", 0.toByte())
        piglin.entity.session.world::dimension.forceSet(DataObserver(DimensionProperties(environment = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!)))
        piglin.redraw(0.0f)
        assertFalse(piglin.state.shaking)

        val hoglin = render(Hoglin)
        assertTrue(hoglin.state.shaking)
        hoglin.entity.set("HOGLIN_IMMUNE_TO_ZOMBIFICATION", true)
        hoglin.redraw(0.0f)
        assertFalse(hoglin.state.shaking)
    }

    fun `chicken wings roll by the interpolated flap angle`() {
        val chicken = render(Chicken, 0.5f) {
            it.session.registries.chickenVariants.add(0, MobVariant(minecraft("temperate"), mapOf("asset_id" to "minecraft:entity/test/temperate", "baby_asset_id" to "minecraft:entity/test/temperate_baby")))
            flap(it, it.flap)
        }
        val angle = sin(2.7f) + 1.0f
        assertEquals(chicken.part("right_wing").rotation!!.z, angle, 1.0E-5f)
        assertEquals(chicken.part("left_wing").rotation!!.z, -angle, 1.0E-5f)
    }

    fun `flying parrot wings roll by the flap angle`() {
        val parrot = render(Parrot, 0.25f) { flap(it, it.flap) }
        val angle = sin(2.25f) + 1.0f
        assertEquals(parrot.part("right_wing").rotation!!.z, 0.0873f + angle, 1.0E-5f)
    }

    fun `ravager attack, stun and roar come from the counters at the partial tick`() {
        val attack = render(Ravager, 0.5f) { it.handleEvent(4) }
        val a = 9.5f
        assertEquals(attack.part("mouth").rotation!!.x, sin((-4.0f + a) / 4.0f) * PI.toFloat() * 0.4f, 1.0E-5f)
        val stun = render(Ravager, 0.5f) { it.handleEvent(39) }
        assertEquals(stun.part("neck").rotation!!.x, 0.21991149f, 1.0E-6f)
        assertEquals(stun.part("neck").translation!!.x, sin(39.5f / 40.0f * 10.0f) * 3.0f, 1.0E-5f)
        val roar = render(Ravager, 0.5f) { it::roarTicks.forceSet(15) }
        assertEquals(roar.part("mouth").rotation!!.x, PI.toFloat() / 2.0f * sin((20 - 15 + 0.5f) / 20.0f * PI.toFloat() * 0.25f), 1.0E-5f)
    }

    /** The headbutt. */
    fun `hoglin and zoglin headbutt follows the attack ticks`() {
        val hoglin = render(Hoglin) { it.handleEvent(4) }
        assertEquals(hoglin.part("head").rotation!!.x, 0.87266463f, 1.0E-5f)
        hoglin.entity::attackTicks.forceSet(5)
        hoglin.redraw(0.0f)
        assertEquals(hoglin.part("head").rotation!!.x, -PI.toFloat() / 9.0f, 1.0E-5f)
        val zoglin = render(Zoglin) { it::attackTicks.forceSet(5) }
        assertEquals(zoglin.part("head").rotation!!.x, -PI.toFloat() / 9.0f, 1.0E-5f)
    }

    /** Cooldown 11 at partial 0 raises the pitch by 45 × 11 / 55 = 9 degrees. */
    fun `camel head pitch follows the jump cooldown and idle follows the camel`() {
        val camel = render(Camel) { it.dashCooldown = 11 }
        assertEquals(camel.part("head").rotation!!.x, Math.toRadians(9.0).toFloat(), 1.0E-5f)
        camel.entity.dashCooldown = 0
        camel.entity.idle.start(camel.entity.age - 20)
        camel.redraw(0.0f)
        assertEquals(camel.part("head").rotation!!.x, Math.toRadians(KeyframeAnimation.catmullRom(0.5f, 0.0f, 0.0f, -2.5f, 0.0f).toDouble()).toFloat(), 1.0E-5f)
    }

    /** The outer layer of an invisible slime is only its outline, and only while glowing. */
    fun `invisible glowing slime submits only the outer outline`() {
        val hidden = render(Slime) { it.setInvisible(true) }
        assertEquals(hidden.draws.size, 0)
        val glowing = render(Slime) { it.setInvisible(true); it.data[Entity.FLAGS_DATA] = 0x20 or 0x40 }
        assertEquals(glowing.draws.map { it.mode }, listOf(ModelDrawFeature.Mode.OUTLINE, ModelDrawFeature.Mode.OUTLINE))
    }

    /** The slime outer layer draws in translucent bucket 1, after the bucket 0 name tags; the sulfur cube inner cube in bucket minus 1, before the bucket 0 shadows. */
    fun `translucent layers of other order buckets`() {
        val slime = render(Slime)
        assertEquals(slime.translucent.buckets.map { it.order }, listOf(1))
        assertEquals(slime.translucent.draws(1).map { it.name }, listOf(SlimeRenderer.OUTER.name))
        assertTrue(slime.translucent.draws(0).isEmpty())
        val outer = slime.translucent.buckets.single()
        assertEquals(outer.layer, EntityLayer.Translucent)
        val tag = object : FeatureDrawable {
            override val layer get() = EntityLayer.Translucent
            override val priority get() = BillboardTextFeature.PRIORITY + 1
            override val sort get() = BillboardTextFeature.PRIORITY + 1
            override val distance2 get() = 0.0
            override fun draw() = Unit
        }
        assertTrue(outer > tag)

        val cube = render(SulfurCube)
        assertEquals(cube.translucent.buckets.map { it.order }, listOf(-1, 0))
        assertEquals(cube.translucent.draws(-1).map { it.name }, listOf(SulfurCubeRenderer.INNER.adult.name))
        assertEquals(cube.translucent.draws(0).map { it.name }, listOf(SulfurCubeRenderer.OUTER.adult.name))
        assertEquals(cube.translucent.buckets.map { it.layer }, listOf(EntityLayer.TranslucentBelow, EntityLayer.Translucent))
        assertTrue(EntityLayer.TranslucentBelow.priority < EntityLayer.Shadow.priority)
        assertTrue(EntityLayer.Shadow.priority < EntityLayer.Translucent.priority)
        val layers = EntityLayer.LAYERS.toList()
        assertTrue(layers.indexOf(EntityLayer.TranslucentBelow) in 0 until layers.indexOf(EntityLayer.Shadow))
    }

    /** Magma slices use the interpolated squish. */
    fun `magma cube slices follow the interpolated squish`() {
        val magma = render(MagmaCube, 0.5f) { it::squish.forceSet(1.0f) }
        assertEquals(magma.part("cube0").translation!!.y, -4 * 0.5f * 1.7f, 1.0E-5f)
    }

    /** The idle head tilt is the rabbit's own state; 5 ticks in, the body is at the 0.25 s keyframe. */
    fun `rabbit idle head tilt follows the rabbit`() {
        val rabbit = render(Rabbit) { it.idleHeadTilt.start(it.age - 5) }
        assertEquals(rabbit.part("body").rotation!!.x, -0.3927f + Math.toRadians(-62.0).toFloat(), 1.0E-4f)
    }

    /** Idle, 10 ticks in, turns the body by −35 degrees. */
    fun `copper golem idle follows the golem`() {
        val golem = render(CopperGolem) { it.idle.start(it.age - 10) }
        assertEquals(golem.part("body").rotation!!.y, Math.toRadians(-35.0).toFloat(), 1.0E-4f)
    }

    fun `copper golem draws a worn head on its head`() {
        val golem = render(CopperGolem) { it.equipment[EquipmentSlots.HEAD] = ItemStack(it.session.registries.item[minecraft("red_dye")]!!) }
        val worn = golem.features.filterIsInstance<ItemFeature>().single { it.display == DisplayPositions.HEAD }
        assertTrue(worn.stack != null)
        assertTrue(worn.transform != null)
    }

    fun `panda variant follows the main gene except brown and weak`() {
        val panda = render(Panda)
        fun variant(main: Panda.Genes, hidden: Panda.Genes): ResourceLocation {
            panda.entity.set("PANDA_MAIN_GENE", main.ordinal.toByte())
            panda.entity.set("PANDA_HIDDEN_GENE", hidden.ordinal.toByte())
            panda.redraw(0.0f)
            return panda.draws.first().name
        }
        assertEquals(variant(Panda.Genes.BROWN, Panda.Genes.WEAK), PandaRenderer.SKINS[Panda.Genes.NORMAL]!!.adult.name)
        assertEquals(variant(Panda.Genes.BROWN, Panda.Genes.BROWN), PandaRenderer.SKINS[Panda.Genes.BROWN]!!.adult.name)
        assertEquals(variant(Panda.Genes.WEAK, Panda.Genes.BROWN), PandaRenderer.SKINS[Panda.Genes.NORMAL]!!.adult.name)
        assertEquals(variant(Panda.Genes.WEAK, Panda.Genes.WEAK), PandaRenderer.SKINS[Panda.Genes.WEAK]!!.adult.name)
        assertEquals(variant(Panda.Genes.WORRIED, Panda.Genes.WEAK), PandaRenderer.SKINS[Panda.Genes.WORRIED]!!.adult.name)
    }

    /** Heart and tendril layers take the animations at the partial tick. */
    fun `warden heart and tendril layers use the animations`() {
        val warden = render(Warden, 0.5f) {
            it::heartAnimation.forceSet(10); it::oldHeartAnimation.forceSet(10)
            it::tendrilAnimation.forceSet(4); it::oldTendrilAnimation.forceSet(6)
        }
        val layers = warden.translucent.draws.associateBy { it.name.path }
        assertEquals(layers.keys.any { "heart" in it }, true)
        assertEquals(layers.entries.single { "heart" in it.key }.value.alpha, 1.0f, 1.0E-6f)
        assertEquals(layers.entries.single { "tendrils" in it.key }.value.alpha, 0.5f, 1.0E-6f)
    }

    /** The colour byte (protocol/entity-metadata): 0 to 15 a dye, 16 to 127 none, -128 to -1 white. */
    fun `shulker colours and culling fallback`() {
        val renderer = EntityRendererTestUtil.create().create(Shulker).unsafeCast<ShulkerRenderer>()
        val shulker = renderer.entity
        fun drawn(color: Byte?): ResourceLocation {
            if (color != null) shulker.set("SHULKER_COLOR", color)
            renderer.redraw(0.0f)
            return renderer.draws.first().name
        }
        assertEquals(drawn(null), ShulkerRenderer.UNCOLORED.name)
        assertEquals(drawn(DyeColors.PURPLE.ordinal.toByte()), ShulkerRenderer.COLORED[DyeColors.PURPLE]!!.name)
        assertEquals(drawn(16.toByte()), ShulkerRenderer.UNCOLORED.name)
        assertEquals(drawn(127.toByte()), ShulkerRenderer.UNCOLORED.name)
        assertEquals(drawn((-1).toByte()), ShulkerRenderer.COLORED[DyeColors.WHITE]!!.name)
        assertEquals(drawn((-128).toByte()), ShulkerRenderer.COLORED[DyeColors.WHITE]!!.name)
        assertEquals(renderer.attachedBox(), null)
        val current = shulker.physics.positionInfo.position
        shulker::oldAttachBlock.forceSet(current + BlockPosition(3, -2, 0))
        shulker::teleportInterp.forceSet(4)
        assertEquals(renderer.attachedBox(), AABB(current.x + 0.0, current.y - 2.0, current.z + 0.0, current.x + 4.0, current.y + 1.0, current.z + 1.0))
    }

    fun `torn down creaking has no death time and its eyes follow the flag`() {
        val creaking = render(Creaking) {
            it.set("CREAKING_TEARING_DOWN", true)
            it.deathTime = 5
            it.eyesGlowing = true
        }
        assertEquals(creaking.state.deathTime, 0.0f)
        assertEquals(creaking.draws.size, 2)
        creaking.entity.eyesGlowing = false
        creaking.redraw(0.0f)
        assertEquals(creaking.draws.size, 1)
        creaking.entity.attack.start(creaking.entity.age - 2)
        creaking.redraw(0.0f)
        assertEquals(creaking.part("upper_body").rotation!!.y, Math.toRadians(45.0 + 22.5 * (0.1 - 0.0833) / (0.1667 - 0.0833)).toFloat(), 1.0E-4f)
    }

    /** The states are the breeze's own and the wind scrolls by (age × 0.02) mod 1. */
    fun `breeze animates from its states and scrolls the wind`() {
        val renderer = EntityRendererTestUtil.create().create(Breeze).unsafeCast<BreezeRenderer>()
        renderer.entity.age = 30
        renderer.entity.longJump.start(30)
        TickTimer.GAME.withResidual(0.0f) { renderer.update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        val draws = renderer.opaque.draws + renderer.translucent.draws
        val wind = draws.singleOrNull { "wind" in it.name.path } ?: throw AssertionError("No wind in ${draws.map { it.name }}")
        assertEquals(wind.scroll!!.x, 0.6f, 1.0E-5f)
        assertEquals(wind.scroll!!.y, 0.0f)
        val body = draws.first().part("body")
        assertEquals(body.translation!!.y, 10.0f, 1.0E-5f)
    }

    /** The fuse flashes the inner cube, a body item replaces it with a block, and a baby uses the small meshes. */
    fun `sulfur cube fuse, contained block and baby meshes`() {
        val primed = render(SulfurCube) { it::fuse.forceSet(3) }
        val inner = primed.translucent.draws.first()
        assertEquals(inner.name, SulfurCubeRenderer.INNER.adult.name)
        assertEquals(inner.overlay, OverlayTexture.pack(1.0f, false))
        assertEquals(SulfurCubeRenderer.fuse(primed.entity, 0.5f), 3.5f)
        val idle = render(SulfurCube)
        assertEquals(SulfurCubeRenderer.fuse(idle.entity, 0.5f), 0.0f)
        assertEquals(idle.translucent.draws.first().overlay, OverlayTexture.pack(0.0f, false))
        val stone = idle.entity.session.registries.item[minecraft("stone")]!!
        val holding = render(SulfurCube) { it.equipment[EquipmentSlots.BODY] = ItemStack(stone) }
        assertEquals(holding.draws.map { it.name }, listOf(SulfurCubeRenderer.OUTER.adult.name))
        val block = holding.features.filterIsInstance<FlashingBlockFeature>().single()
        assertEquals(block.state?.block?.identifier, minecraft("stone"))
        assertEquals(block.flash, 0.0f)
        holding.entity.hurtTime = 5
        holding.redraw(0.0f)
        assertEquals(block.flashColor, RGBColor(0xFF, 0x00, 0x00))
        assertEquals(block.flash, 1.0f - 0xB2 / 255.0f, 1.0E-6f)
        holding.entity::fuse.forceSet(3)
        holding.redraw(0.0f)
        assertEquals(block.flashColor, RGBColor(0xFF, 0xFF, 0xFF))
        assertEquals(block.flash, 1.0f - 63 / 255.0f, 1.0E-6f)
        assertEquals(SulfurCubeRenderer.contained(ItemStack(stone), holding.entity.session.registries)?.block?.identifier, minecraft("stone"))
        val baby = render(SulfurCube) { it.set(AgeableMob.BABY, true) }
        assertEquals(baby.draws.map { it.name }.toSet(), setOf(SulfurCubeRenderer.INNER.baby.name, SulfurCubeRenderer.OUTER.baby.name))
    }

    fun `primed TNT and TNT minecart use the full white overlay on lit fuse ticks`() {
        val render = EntityRendererTestUtil.create()
        val tnt = render.create(PrimedTNT)
        val cart = render.create(TNTMinecart)
        val time = TimeSource.Monotonic.markNow()
        val blocks = listOf(tnt, cart).map { it.features.filterIsInstance<FlashingBlockFeature>().single() }
        TickTimer.GAME.withResidual(0.0f) {
            tnt.entity::fuseTime.forceSet(3)
            cart.entity.fuse = 3
            tnt.update(time, Duration.ZERO)
            cart.update(time, Duration.ZERO)
            for (block in blocks) {
                assertEquals(block.flashColor, ChatColors.WHITE.rgb())
                assertEquals(block.flash, 192.0f / 255.0f, 1.0E-6f)
            }
            tnt.entity::fuseTime.forceSet(5)
            cart.entity.fuse = -1
            tnt.update(time, Duration.ZERO)
            cart.update(time, Duration.ZERO)
            assertTrue(blocks.all { it.flash == 0.0f })
        }
    }

    fun `mooshroom submits all three mushrooms with the hurt overlay`() {
        assertHurtBlocks(render(Mooshroom) { it.hurtTime = 10 }, 3)
    }

    fun `snow golem submits its pumpkin with the hurt overlay`() {
        assertHurtBlocks(render(SnowGolem) { it.hurtTime = 10 }, 1)
    }

    private fun assertHurtBlocks(mob: LivingModelRenderer<*>, count: Int) {
        val blocks = mob.features.filterIsInstance<BlockFeature>()
        assertEquals(blocks.size, count)
        for (block in blocks) {
            assertTrue(block is FlashingBlockFeature)
            block as FlashingBlockFeature
            assertEquals(block.flashColor, RGBColor(0xFF0000))
            assertEquals(block.flash, 77.0f / 255.0f, 1.0E-6f)
        }
        mob.entity.hurtTime = 0
        mob.redraw(0.0f)
        assertTrue(blocks.all { (it as FlashingBlockFeature).flash == 0.0f })
    }

    fun `panda holds its main hand item only when sitting and unscared, with an eating wobble`() {
        val panda = render(Panda) {
            it.equipment[EquipmentSlots.MAIN_HAND] = ItemStack(it.session.registries.item[minecraft("stick")]!!)
        }
        val item = panda.features.filterIsInstance<ItemFeature>().single()
        assertNull(item.stack)
        panda.entity.set("PANDA_FLAGS", 0x08.toByte())
        panda.redraw(0.0f)
        assertEquals(item.stack, panda.entity.equipment[EquipmentSlots.MAIN_HAND])
        assertEquals(item.display, DisplayPositions.GROUND)
        fun checkOffset(y: Float, z: Float) {
            val origin = item.transform!!.unsafe * Vec3f.EMPTY
            val expected = panda.draws.first().matrix * Vec3f(0.1f, y, z)
            assertEquals(origin.x, expected.x, 1.0E-5f)
            assertEquals(origin.y, expected.y, 1.0E-5f)
            assertEquals(origin.z, expected.z, 1.0E-5f)
        }
        checkOffset(1.4f, -0.6f)
        panda.entity.set("PANDA_EAT_TIMER", 1)
        panda.entity.age = 2
        panda.redraw(0.5f)
        val wobble = sin(1.5f)
        checkOffset(1.4f - 0.09f * wobble, -0.8f - 0.2f * wobble)
        panda.entity.set("PANDA_MAIN_GENE", Panda.Genes.WORRIED.ordinal.toByte())
        panda.entity.session.world.apply {
            dimension = DimensionProperties(skyLight = true)
            weather = WorldWeather(rain = 1.0f, thunder = 1.0f)
        }
        assertTrue(panda.entity.isScared)
        panda.redraw(0.5f)
        assertNull(item.stack)
    }

    fun `phantom wings use the entity id plus the interpolated tick clock`() {
        for (id in listOf(5, 10)) {
            val phantom = render(Phantom, 0.5f) {
                it.session.world.entities.add(id, null, it)
                it.age = 10
            }
            val angle = Math.toRadians((id * 3 + 10.5) * 7.448451)
            assertEquals(phantom.part("left_wing_base").rotation!!.z, Math.toRadians(16.0 * cos(angle)).toFloat(), 1.0E-5f)
        }
    }

    fun `dragon flight samples still interpolate in death phase while health is positive`() {
        val dragon = EntityRendererTestUtil.create().create(EnderDragon) as EnderDragonRenderer
        val entity = dragon.entity
        entity.set("ENDER_DRAGON_PHASE", 0)
        entity.set("LIVING_ENTITY_HEALTH", 1.0f)
        entity.tick()
        entity.physics.setRotation(90.0f, 0.0f)
        repeat(8) { entity.tick() }
        entity.set("ENDER_DRAGON_PHASE", 9)
        TickTimer.GAME.withResidual(0.5f) { dragon.update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        val draw = dragon.opaque.draws.first()
        val direction = draw.matrix * Vec3f(0.0f, 0.0f, 1.0f) - draw.matrix * Vec3f.EMPTY
        assertEquals(atan2(direction.x, direction.z), -PI.toFloat() / 4.0f, 1.0E-5f)
    }

    fun `guardian looking at itself moves its eye down one pixel`() {
        val guardian = render(Guardian) {
            it.session.world.entities.add(8, null, it)
            it.set("GUARDIAN_TARGET_ENTITY_ID", 8)
        }
        val eye = guardian.part("eye").translation!!
        assertEquals(abs(eye.x), 0.0f)
        assertEquals(eye.y, 1.0f)
        assertEquals(eye.z, 0.0f)
    }

    fun `guardian eye follows the head yaw instead of the entity yaw`() {
        assertEquals(guardianEyeX {}, 2.0f, 1.0E-4f)
        assertEquals(guardianEyeX { it.bodyYaw = 30.0f; it.oldBodyYaw = 10.0f }, 2.0f, 1.0E-4f)
        // turned upside down its head angles are negated, its view is not
        assertEquals(guardianEyeX { it.set("ENTITY_CUSTOM_NAME", TextComponent("Dinnerbone")) }, 2.0f, 1.0E-4f)
    }

    /** The eye of a guardian looking along minus X at the partial tick, with the target 4 blocks along Z. */
    private fun guardianEyeX(setup: (Guardian) -> Unit): Float {
        val guardian = render(Guardian, 0.5f) {
            val target = Guardian.build(it.session, it.type, EntityData(it.session), it.physics.position + Vec3d(0.0, 0.0, 4.0), EntityRotation.EMPTY)
            target.startInit()
            it.session.world.entities.add(8, null, target)
            it.set("GUARDIAN_TARGET_ENTITY_ID", 8)
            it.oldHeadYaw = 60.0f
            it.setHeadRotation(120.0f)
            setup(it)
        }
        return guardian.part("eye").translation!!.x
    }

    /** Ropes need a leash holder whose body item is in the harnesses tag; a body item without an equippable asset draws no harness. */
    fun `happy ghast ropes follow the harnesses tag`() {
        fun ghast(tagged: Boolean) = render(HappyGhast) {
            val stone = it.session.registries.item[minecraft("stone")]!!
            it.equipment[EquipmentSlots.BODY] = ItemStack(stone)
            it.set("HAPPY_GHAST_IS_LEASH_HOLDER", true)
            val tag = Tag<RegistryItem>(if (tagged) setOf(stone) else emptySet())
            it.session.tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(HappyGhastRenderer.HARNESSES to tag))))
        }
        assertEquals(ghast(false).draws.map { it.name }, listOf(HappyGhastRenderer.SKIN.adult.name))
        assertEquals(ghast(true).draws.map { it.name }, listOf(HappyGhastRenderer.SKIN.adult.name, HappyGhastRenderer.ROPES.adult.name))
    }

    /** The crack overlay follows the armor's crackiness. */
    fun `wolf armor cracks follow the damage`() {
        val registries = EntityRendererTestUtil.create().session.registries
        val armor = registries.item[minecraft("stone")]!!
        fun crack(damage: Int) = WolfRenderer.crack(ItemStack(armor, components = ItemComponents(mapOf(minecraft("damage") to damage, minecraft("max_damage") to 64))))
        assertEquals(crack(0), null)
        assertEquals(crack(5), WolfRenderer.CRACK_LOW)
        assertEquals(crack(30), WolfRenderer.CRACK_MEDIUM)
        assertEquals(crack(50), WolfRenderer.CRACK_HIGH)
    }
}
