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
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.ambient.Bat
import org.libreblock.data.entities.entities.animal.Fox
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.entities.entities.animal.Turtle
import org.libreblock.data.entities.entities.animal.Wolf
import org.libreblock.data.entities.entities.animal.horse.TraderLlama
import org.libreblock.data.entities.entities.animal.water.Nautilus
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.monster.Drowned
import org.libreblock.data.entities.entities.monster.Giant
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.entities.entities.monster.raid.Witch
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.entities.variants.WolfVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.armor.extra.ElytraItem
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.setInvisible
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityModels
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.model.code.ModelEntityRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.model.human.EquipmentLayers as CapeLayers
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.FishingBobberRenderer
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.NautilusRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureAnimation
import org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureMeshes
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.ArmorStandRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HumanoidArmor
import org.libreblock.gui.rendering.entities.renderer.living.mount.LlamaRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.mount.TrimTextures
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.FarmSkins
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.FoxRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PetAnimations
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PetMeshes
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.StriderRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.WolfRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.reflect.full.declaredMemberFunctions
import kotlin.reflect.full.declaredMemberProperties
import kotlin.reflect.jvm.isAccessible
import kotlin.time.Duration
import kotlin.time.TimeSource

/** Entity model layers, held items and pose details of the living, dragon and shulker renderers. */
@Test(groups = ["entity_renderer", "rendering"])
class EntityModelLayersTest {
    private val deg = (PI / 180.0).toFloat()
    private val renderer by lazy { EntityRendererTestUtil.create() }

    private fun ModelEntityRenderer<*>.draws(partial: Float = 0.0f): List<ModelDrawFeature.Draw> {
        TickTimer.GAME.withResidual(partial) { update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        return opaque.draws + translucent.draws
    }

    private fun LivingModelRenderer<*>.draws(partial: Float = 0.0f): List<ModelDrawFeature.Draw> {
        TickTimer.GAME.withResidual(partial) { update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        return opaque.draws + translucent.draws
    }

    private fun ModelDrawFeature.Draw.part(name: String) = poses.entries.first { it.key == name || it.key.endsWith(".$name") }.value

    private fun <E : LivingEntity> living(factory: EntityFactory<E>) = renderer.create(factory).unsafeCast<LivingModelRenderer<E>>()

    private fun item(name: String, components: ItemComponents = ItemComponents.EMPTY) = ItemStack(object : Item(minecraft(name)) {}, components = components)

    private fun ItemFeature.origin() = transform!! * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)

    fun `fox draws its main-hand item at the head at the ground display context, also when invisible`() {
        val fox = living(Fox)
        val item = fox.features.filterIsInstance<ItemFeature>().single()
        fox.draws()
        assertEquals(item.stack, null)
        fox.entity.equipment[EquipmentSlots.MAIN_HAND] = item("sweet_berries")
        fox.draws()
        assertNotNull(item.stack)
        assertEquals(item.display, DisplayPositions.GROUND)
        assertNotNull(item.transform)

        // the held-item layer does not test invisibility
        fox.entity.setInvisible(true)
        fox.draws()
        assertNotNull(item.stack)
    }

    fun `fox item offset follows the head pivot and the awake adult offset`() {
        val head = ModelPose(PetMeshes.fox()).apply { reset() }["head"]
        val origin = FoxRenderer.itemTransform(MMat4f(), head, baby = false, sleeping = false, roll = 0.0f, headYaw = 0.0f, headPitch = 0.0f) * Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        assertEquals(origin.x, -1.0f / 16.0f + 0.06f, 1.0E-5f)
        assertEquals(origin.y, 16.5f / 16.0f + 0.27f, 1.0E-5f)
        assertEquals(origin.z, -3.0f / 16.0f - 0.5f, 1.0E-5f)
        val sleeping = FoxRenderer.itemTransform(MMat4f(), head, baby = false, sleeping = true, roll = 0.0f, headYaw = 0.0f, headPitch = 0.0f)
        val up = sleeping * Vec4f(0.0f, 1.0f, 0.0f, 0.0f)
        assertEquals(up.x, -1.0f, 1.0E-5f)
    }

    fun `witch draws a potion from the nose and other items on the crossed arms`() {
        val witch = living(Witch)
        val item = witch.features.filterIsInstance<ItemFeature>().single()
        witch.entity.equipment[EquipmentSlots.MAIN_HAND] = item("stick")
        witch.draws()
        assertEquals(item.display, DisplayPositions.GROUND)
        val crossed = item.origin()
        witch.entity.equipment[EquipmentSlots.MAIN_HAND] = item("potion")
        val draw = witch.draws().first()
        assertNotEquals(item.origin(), crossed)
        val head = draw.part("head").rotation!!
        val expected = MMat4f(draw.matrix).apply {
            // root: mesh scale 0.9375 about the pivot Y 1.501 pixels
            translateAssign(Vec3f(0.0f, 1.501f / 16.0f, 0.0f))
            scaleAssign(Vec3f(0.9375f))
            rotateYAssign(head.y)
            rotateXAssign(head.x)
            // the nose while holding an item: at 0, 1, minus 1.5 pitched minus 0.9
            translateAssign(Vec3f(0.0f, 1.0f / 16.0f, -1.5f / 16.0f))
            rotateXAssign(-0.9f)
            translateAssign(Vec3f(0.0625f, 0.25f, 0.0f))
            rotateZAssign(180.0f * deg)
            rotateXAssign(140.0f * deg)
            rotateZAssign(10.0f * deg)
            rotateXAssign(180.0f * deg)
        }
        val actual = item.transform!!
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(actual[row, column], expected[row, column], 1.0E-5f, "[$row, $column]")
    }

    fun `pig and strider saddles come from the equipment asset without overlay, also when invisible`() {
        assertNull(MountEquipment.equippableAsset(item("stone")))
        val saddle = MountEquipment.Layer(minecraft("saddle"), false, null)
        MountEquipment.applyReload(MountEquipment.Reloaded(mapOf(minecraft("saddle") to mapOf("pig_saddle" to listOf(saddle), "strider_saddle" to listOf(saddle))), emptyMap()))
        try {
            renderer.session.registries.pigVariants.add(null, MobVariant(minecraft("temperate"), mapOf("asset_id" to "minecraft:entity/pig/temperate_pig")))
            for ((factory, use) in listOf(Pig to FarmSkins.PIG_SADDLE, Strider to StriderRenderer.SADDLE)) {
                val mob = living(factory)
                mob.entity.equipment[EquipmentSlots.SADDLE] = item("saddle", ItemComponents(added = mapOf(minecraft("equippable") to equippable("saddle", "saddle"))))
                mob.entity.hurtTime = 10
                mob.entity.setInvisible(true)
                val draw = mob.draws().single { it.name == MountEquipment.name(use.model, use.type, minecraft("saddle")) }
                assertEquals(draw.overlay, OverlayTexture.NO_OVERLAY)
            }
        } finally {
            MountEquipment.applyReload(MountEquipment.Reloaded(emptyMap(), emptyMap()))
        }
    }

    fun `adult nautilus registers and draws the effective body armor and saddle assets`() {
        val armor = item("iron_nautilus_armor").item.apply { defaults = mapOf("minecraft:equippable" to equippable("body", "iron")) }
        withEquipmentAssets(
            "iron" to "nautilus_body", "copper" to "nautilus_body", "saddle" to "nautilus_saddle", "unused_nautilus_armor" to "nautilus_body",
        ) { render ->
            val loader = render.context.models
            NautilusRenderer.NAUTILUS.register(loader)
            val name = MountEquipment.name("nautilus_body", "nautilus_body", minecraft("iron"))
            val patched = MountEquipment.name("nautilus_body", "nautilus_body", minecraft("copper"))
            val saddle = MountEquipment.name("nautilus_saddle", "nautilus_saddle", minecraft("saddle"))
            for (model in listOf(name, patched, saddle)) assertTrue(model in loader.skeletal, "Missing equipment model: $model")
            val unused = MountEquipment.name("nautilus_body", "nautilus_body", minecraft("unused_nautilus_armor"))
            assertFalse(unused in loader.skeletal)
            val nautilus = render.create(Nautilus) as LivingModelRenderer<Nautilus>
            val equipment = nautilus.entity.equipment
            equipment[EquipmentSlots.BODY] = ItemStack(armor)
            equipment[EquipmentSlots.SADDLE] = item("saddle", ItemComponents(added = mapOf(minecraft("equippable") to equippable("saddle", "saddle"))))
            val (_, body, seat) = nautilus.draws()
            assertEquals(listOf(body.name, seat.name), listOf(name, saddle))
            for (draw in listOf(body, seat)) {
                assertEquals(draw.order, 0)
                assertEquals(draw.overlay, OverlayTexture.NO_OVERLAY)
            }
            equipment[EquipmentSlots.BODY] = ItemStack(armor, components = ItemComponents(added = mapOf(minecraft("equippable") to equippable("body", "copper"))))
            assertEquals(nautilus.draws().drop(1).map { it.name }, listOf(patched, saddle))
            equipment[EquipmentSlots.BODY] = ItemStack(armor, components = ItemComponents(removed = setOf(minecraft("equippable"))))
            assertEquals(nautilus.draws().drop(1).map { it.name }, listOf(saddle))
            equipment[EquipmentSlots.BODY] = ItemStack(armor)
            nautilus.entity.data[AgeableMob.BABY] = true
            assertEquals(nautilus.draws().size, 1)
        }
    }

    fun `trader llama decor uses the equipment order and overlay for each age`() {
        withEquipmentAssets("trader_llama" to "llama_body", "trader_llama_baby" to "llama_body", "red_carpet" to "llama_body") { render ->
            LlamaRenderer.TRADER_LLAMA.register(render.context.models)
            val llama = render.create(TraderLlama) as LivingModelRenderer<TraderLlama>
            llama.entity.hurtTime = 10
            for (baby in listOf(false, true)) {
                llama.entity.data[AgeableMob.BABY] = baby
                val (body, decor) = llama.draws()
                val texture = if (baby) "trader_llama_baby" else "trader_llama"
                val model = if (baby) "baby_llama_decor" else "llama_decor"
                val name = MountEquipment.name(model, "llama_body", minecraft(texture))
                assertEquals(decor.name, name)
                assertEquals(EntityModels.definition(name)!!.find("body")!!.cubes.first().texture, minecraft("entity/equipment/llama_body/$texture"))
                assertEquals(decor.definition.find("body")!!.cubes.first().inflate, if (baby) 0.2f else 0.5f)
                assertEquals(decor.order, 1)
                assertEquals(decor.overlay, OverlayTexture.NO_OVERLAY)
                assertEquals(decor.tint, ChatColors.WHITE.rgb())
                assertEquals(decor.glint, 0)
                fun xScale(m: Mat4f) = sqrt(m[0, 0] * m[0, 0] + m[1, 0] * m[1, 0] + m[2, 0] * m[2, 0])
                assertEquals(xScale(decor.matrix) / xScale(body.matrix), 1.0f - 1.0f / 4096.0f, 1.0E-6f)
            }
            llama.entity.data[AgeableMob.BABY] = false
            llama.entity.equipment[EquipmentSlots.BODY] = item("red_carpet", ItemComponents(added = mapOf(minecraft("equippable") to equippable("body", "red_carpet"))))
            assertEquals(llama.draws().drop(1).map { it.name }, listOf(MountEquipment.name("llama_decor", "llama_body", minecraft("red_carpet"))))
        }
    }

    private fun equippable(slot: String, asset: String) = mapOf("slot" to slot, "asset_id" to "minecraft:$asset")

    private fun withEquipmentAssets(vararg entries: Pair<String, String>, test: (EntitiesRenderer) -> Unit) {
        val render = EntityRendererTestUtil.create()
        render.context.environment = RenderEnvironment.from(render.session)
        val assets = MemoryAssetsManager()
        for ((asset, layer) in entries) {
            assets.push(minecraft("equipment/$asset.json"), """{"layers":{"$layer":[{"texture":"minecraft:$asset"}]}}""")
        }
        render.session.assets.add(assets)
        val empty = MountEquipment.Reloaded(emptyMap(), emptyMap())
        MountEquipment.applyReload(empty)
        try {
            test(render)
        } finally {
            MountEquipment.applyReload(empty)
        }
    }

    fun `equipment assets are discovered without an explicit list`() {
        withEquipmentAssets("custom_saddle" to "pig_saddle") { render ->
            val loader = render.context.models
            MountEquipment.register(loader, listOf(FarmSkins.PIG_SADDLE))
            val name = MountEquipment.name("pig_saddle", "pig_saddle", minecraft("custom_saddle"))
            assertTrue(name in loader.skeletal)
            val reloaded = MountEquipment.prepareReload(render.session.assets)
            assertTrue(minecraft("custom_saddle") in reloaded.layers)
        }
    }

    fun `an equipment asset of a later pack gets its own layer model at the reload`() {
        withEquipmentAssets("saddle" to "pig_saddle") { render ->
            val context = render.context
            val saddle = MountEquipment.texture("pig_saddle", minecraft("saddle")).texture()
            val custom = MountEquipment.texture("pig_saddle", minecraft("custom")).texture()
            context.prepare(mapOf(saddle to png(64, 32, -1), custom to png(64, 32, -1)), mapOf())
            val loader = context.models
            MountEquipment.register(loader, listOf(FarmSkins.PIG_SADDLE), listOf(minecraft("saddle")))
            loader.skeletal.load(null)
            context.upload()
            loader.skeletal.bake(null)
            loader.skeletal.upload()
            loader.skeletal.cleanup()
            val name = MountEquipment.name("pig_saddle", "pig_saddle", minecraft("custom"))
            val previous = loader.skeletal[MountEquipment.name("pig_saddle", "pig_saddle", minecraft("saddle"))]
            assertNotNull(previous)
            assertNull(loader.skeletal[name])

            val pack = MemoryAssetsManager()
            pack.push(minecraft("equipment/custom.json"), """{"layers":{"pig_saddle":[{"texture":"minecraft:custom"}]}}""")
            render.session.assets.add(pack)
            fun reload() {
                MountEquipment.applyReload(MountEquipment.prepareReload(render.session.assets))
                MountEquipment.addReloaded(loader)
            }
            reload()
            val added = loader.skeletal[name]
            assertNotNull(added)
            assertSame(loader.skeletal[MountEquipment.name("pig_saddle", "pig_saddle", minecraft("saddle"))], previous)
            assertTrue(context.textures.static[custom]!!.uploaded)

            render.session.registries.pigVariants.add(null, MobVariant(minecraft("temperate"), mapOf("asset_id" to "minecraft:entity/pig/temperate_pig")))
            val pig = render.create(Pig).unsafeCast<LivingModelRenderer<Pig>>()
            pig.entity.equipment[EquipmentSlots.SADDLE] = item("saddle", ItemComponents(added = mapOf(minecraft("equippable") to equippable("saddle", "custom"))))
            val draw = pig.draws().last()
            assertEquals(draw.name, name)
            assertNull(draw.texture)
            assertTrue(EntityPortrait(render, pig.entity).quads(EntityPortrait.Pose(0.0f, 0.0f, 0.0f)).any { it.texture === context.textures.static[custom] })

            reload()
            assertSame(loader.skeletal[name], added)
            loader.unload()
            assertTrue(loader.equipment.isEmpty())
        }
    }

    /** The layer keeps what it resolved: a new stack, the age and reloaded assets have to show at once. */
    fun `armor follows its stack, the age and the loaded assets`() {
        withEquipmentAssets("iron" to "humanoid", "gold" to "humanoid") { render ->
            MountEquipment.register(render.context.models, HumanoidArmor.HUMANOID.uses, listOf(minecraft("iron"), minecraft("gold")))
            val zombie = render.create(Zombie).unsafeCast<LivingModelRenderer<Zombie>>()
            fun armor() = zombie.draws().drop(1).map { it.name }
            fun chest(asset: String) = item("chestplate", ItemComponents(added = mapOf(minecraft("equippable") to equippable("chest", asset))))
            fun name(asset: String) = MountEquipment.name(HumanoidArmor.HUMANOID.use(EquipmentSlots.CHEST, false)!!.model, "humanoid", minecraft(asset))
            val equipment = zombie.entity.equipment
            val bare = armor()
            equipment[EquipmentSlots.CHEST] = chest("iron")
            assertEquals(armor() - bare.toSet(), listOf(name("iron")))
            assertEquals(armor() - bare.toSet(), listOf(name("iron")))
            equipment[EquipmentSlots.CHEST] = chest("gold")
            assertEquals(armor() - bare.toSet(), listOf(name("gold")))
            zombie.entity.data[Zombie.IS_BABY_DATA] = true
            assertFalse(name("gold") in armor())
            zombie.entity.data[Zombie.IS_BABY_DATA] = false
            assertTrue(name("gold") in armor())
            MountEquipment.applyReload(MountEquipment.Reloaded(emptyMap(), emptyMap()))
            assertEquals(armor(), bare)
            equipment.remove(EquipmentSlots.CHEST)
            assertEquals(armor(), bare)
        }
    }

    fun `a portrait maps the trim into its place of the sheet`() {
        withEquipmentAssets("iron" to "humanoid") { render ->
            val context = render.context
            val layer = MountEquipment.texture("humanoid", minecraft("iron")).texture()
            val base = minecraft("textures/trims/entity/humanoid/probe.png")
            context.prepare(mapOf(layer to png(64, 32, -1), base to png(64, 32, -1)), mapOf())
            render::trims.forceSet(TrimTextures(context))
            MountEquipment.register(context.models, HumanoidArmor.HUMANOID.uses, listOf(minecraft("iron")))
            context.models.skeletal.load(null)
            context.upload()

            val zombie = render.create(Zombie).unsafeCast<LivingModelRenderer<Zombie>>()
            val trim = mapOf("pattern" to mapOf("asset_id" to "minecraft:probe"), "material" to mapOf("palette_id" to "minecraft:probe"))
            zombie.entity.equipment[EquipmentSlots.CHEST] = item("iron_chestplate", ItemComponents(added = mapOf(minecraft("equippable") to equippable("chest", "iron"), minecraft("trim") to trim)))
            zombie.draws()
            context.queue.work()
            val sheet = render.trims[base, minecraft("probe")]
            assertSame(zombie.draws().last().texture!!.texture, sheet.texture)

            val quads = EntityPortrait(render, zombie.entity).quads(EntityPortrait.Pose(0.0f, 0.0f, 0.0f))
            val trimmed = quads.filter { it.texture === sheet.texture }
            val layered = quads.filter { it.texture === context.textures.static[layer] }
            assertTrue(trimmed.isNotEmpty())
            assertEquals(trimmed.size, layered.size)
            val end = layer.let { context.textures.static[it]!!.transformUV(Vec2f(1.0f, 1.0f)) }
            for ((own, placed) in layered zip trimmed) for (vertex in 0 until 4) {
                val expected = sheet.texture.transformUV(Vec2f(sheet.slot!!.u(own.uv[vertex].u / end.x), sheet.slot!!.v(own.uv[vertex].v / end.y)))
                assertEquals(placed.uv[vertex].u, expected.x, 1.0E-3f)
                assertEquals(placed.uv[vertex].v, expected.y, 1.0E-3f)
            }
        }
    }

    fun `drowned swim tilt and pose blend by the swim amount`() {
        val drowned = living(Drowned)
        drowned.entity.data[Entity.POSE_DATA] = Poses.SWIMMING
        drowned.entity::swimAmount.forceSet(0.0f)
        drowned.entity::oldSwimAmount.forceSet(0.0f)
        val still = drowned.draws().first()
        assertTrue(abs(still.part("right_arm").rotation!!.x + 0.8f * PI.toFloat()) > 0.5f)
        drowned.entity::swimAmount.forceSet(1.0f)
        drowned.entity::oldSwimAmount.forceSet(1.0f)
        val swimming = drowned.draws().first()
        assertEquals(swimming.part("right_arm").rotation!!.x, EntityRenderLogic.rotlerp(1.0f, 0.0f, -0.8f * PI.toFloat()) + 0.35f * sin(0.1f * drowned.state.age), 1.0E-4f)
        drowned.entity.startSwing(Hands.MAIN, SwingTypes.STAB, 10)
        val spear = drowned.draws().first()
        assertEquals(spear.part("right_arm").rotation!!.x, -PI.toFloat() / 2.0f + 0.8f - 0.9599311f, 1.0E-4f)
    }

    fun `drowned swim pose fades out after the swimming pose ends`() {
        val drowned = living(Drowned)
        drowned.entity.age = 10
        val still = drowned.draws().first()
        drowned.entity::swimAmount.forceSet(0.5f)
        drowned.entity::oldSwimAmount.forceSet(0.5f)
        val fading = drowned.draws().first()
        val wave = sin(0.1f * drowned.state.age)
        assertEquals(fading.part("right_leg").rotation!!.x, (still.part("right_leg").rotation?.x ?: 0.0f) + 0.5f * 0.55f * wave, 1.0E-5f)
        assertEquals(fading.part("right_arm").rotation!!.x, EntityRenderLogic.rotlerp(0.5f, still.part("right_arm").rotation!!.x, -0.8f * PI.toFloat()) + 0.5f * 0.35f * wave, 0.05f)
        assertNotEquals(fading.matrix, still.matrix)
    }

    fun `invisible marker armor stand skips only its body`() {
        val stand = living(ArmorStand)
        stand.entity.data[ArmorStand.FLAGS_DATA] = 0x10.toByte()
        stand.entity.equipment[EquipmentSlots.HEAD] = item("stick")
        val worn = stand.features.filterIsInstance<ItemFeature>()
        stand.entity.data[Entity.FLAGS_DATA] = 0x20.toByte()
        assertTrue(stand.draws().isEmpty())
        assertEquals(worn.count { it.stack != null }, 1)
        stand.entity.data[Entity.FLAGS_DATA] = 0x60.toByte()
        assertTrue(stand.draws().isEmpty())
        assertTrue(stand.state.glowing)
        stand.entity.data[Entity.FLAGS_DATA] = 0x00.toByte()
        assertEquals(stand.draws().map { it.name }, listOf(ArmorStandRenderer.ADULT.name))
    }

    fun `riding armor stand turns its base plate by its own yaw`() {
        val stand = living(ArmorStand)
        val pig = renderer.createEntity(Pig)
        pig.bodyYaw = 90.0f
        pig.oldBodyYaw = 90.0f
        stand.entity.attachment.vehicle = pig
        stand.entity.forceRotate(EntityRotation(20.0f, 0.0f))
        stand.entity.physics.resetOldRotation()
        stand.entity.renderInfo.reset()
        val plate = stand.draws().first().part("base_plate").rotation!!
        assertNotEquals(stand.state.bodyRotation, 20.0f)
        assertEquals(plate.y, -20.0f * deg, 1.0E-5f)
    }

    fun `cape layers come from the effective equipment asset`() {
        val assets = MemoryAssetsManager()
        assets.push(minecraft("equipment/winged.json"), """{"layers":{"humanoid":[{"texture":"minecraft:winged"}],"wings":[{"texture":"minecraft:winged"}]}}""")
        assets.push(minecraft("equipment/elytra.json"), """{"layers":{"wings":[{"texture":"minecraft:elytra"}]}}""")
        CapeLayers.reload()
        try {
            val chestplate = item("winged_chestplate").item.apply { defaults = mapOf("minecraft:equippable" to equippable("chest", "winged")) }
            assertEquals(CapeLayers.of(ItemStack(chestplate), assets), setOf(CapeLayers.HUMANOID, CapeLayers.WINGS))
            val removed = ItemComponents(removed = setOf(minecraft("equippable")))
            assertEquals(CapeLayers.of(ItemStack(chestplate, components = removed), assets), emptySet<String>())
            assertEquals(CapeLayers.of(ItemStack(ElytraItem()), assets), setOf(CapeLayers.WINGS))
            assertEquals(CapeLayers.of(ItemStack(ElytraItem(), components = removed), assets), emptySet<String>())
        } finally {
            CapeLayers.reload()
        }
    }

    fun `held items are drawn at the arm of the same frame`() {
        val zombie = living(Zombie)
        zombie.entity.equipment[EquipmentSlots.MAIN_HAND] = item("stick")
        zombie.updateVisibility(EntityVisibilityLevels.VISIBLE)
        zombie.draws()
        val held = zombie.features.filterIsInstance<ItemFeature>().single { it.stack != null }
        val drawn = ItemFeature::class.declaredMemberProperties.single { it.name == "matrix" }.apply { isAccessible = true }.get(held) as MMat4f
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(drawn[row, column], held.transform!![row, column], "[$row, $column]")
    }

    fun `giant keeps its arms raised while holding an item`() {
        val giant = living(Giant)
        giant.entity.equipment[EquipmentSlots.MAIN_HAND] = item("stick")
        assertEquals(giant.draws().first().part("right_arm").rotation!!.y, -0.1f, 1.0E-5f)
    }

    fun `giant uses the spear arm pose on a stab swing`() {
        val giant = living(Giant)
        giant.entity.startSwing(Hands.MAIN, SwingTypes.STAB, 10)
        val right = giant.draws().first().part("right_arm").rotation!!
        assertEquals(right.x, -PI.toFloat() / 2.0f + 0.8f, 1.0E-5f)
        assertEquals(right.y, -0.1f, 1.0E-5f)
    }

    fun `wolf collar has no hurt overlay and armor stays on an invisible wolf`() {
        val assets = mapOf("wild" to "minecraft:entity/wolf/wolf", "tame" to "minecraft:entity/wolf/wolf_tame", "angry" to "minecraft:entity/wolf/wolf_angry")
        renderer.session.registries.wolfVariants.add(null, WolfVariant(minecraft("pale"), mapOf("assets" to assets, "baby_assets" to assets)))
        val wolf = living(Wolf)
        wolf.entity.loadOwner(UUID(1, 2))
        wolf.entity.hurtTime = 10
        assertEquals(wolf.draws().single { it.name == WolfRenderer.COLLAR[false].name }.overlay, OverlayTexture.NO_OVERLAY)

        wolf.entity.setInvisible(true)
        wolf.entity.equipment[EquipmentSlots.BODY] = ItemStack(object : Item(minecraft("wolf_armor")) {}, components = ItemComponents(added = mapOf(
            minecraft("equippable") to mapOf("slot" to "body", "asset_id" to "minecraft:armadillo_scute"),
            minecraft("max_damage") to 64,
            minecraft("damage") to 50,
        )))
        assertTrue(wolf.draws().any { it.name == WolfRenderer.CRACK_HIGH.name })
    }

    fun `dragon flaps with the entity flap time`() {
        val dragon = renderer.create(EnderDragon).unsafeCast<ModelEntityRenderer<EnderDragon>>()
        dragon.entity::oldFlap.forceSet(0.3f)
        dragon.entity.flap = 0.3f
        val jaw = dragon.draws(0.5f).first().part("jaw").rotation!!.x
        assertEquals(jaw, (sin(0.3f * 2.0f * PI.toFloat()) + 1.0f) * 0.2f, 1.0E-5f)
    }

    fun `invisible dragon still submits its body and eyes`() {
        val dragon = renderer.create(EnderDragon).unsafeCast<ModelEntityRenderer<EnderDragon>>()
        dragon.entity.setInvisible(true)
        assertFalse(dragon.isHidden())
        assertEquals(dragon.draws().map { it.name }, listOf(EnderDragonRenderer.DRAGON.name, EnderDragonRenderer.EYES.name))
    }

    fun `cat on a sleeping player shifts after the roll`() {
        val t = PetAnimations.Feline.catLieTransform(1.0f, true)
        assertEquals(t.toList(), listOf(0.4f, 0.15f, 0.1f, 90.0f, 0.15f))
    }

    fun `baby axolotl underwater walk is driven by the walk state`() {
        val states = CreatureAnimation.AxolotlStates(AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState())
        states.walk.start(0)
        val pose = ModelPose(CreatureMeshes.babyAxolotl())
        CreatureAnimation.babyAxolotl(pose, states, 0.0f, 0.0f, 0.0f)
        assertEquals(pose["top_gills"].pitch, -34.0f * deg, 1.0E-4f)
    }

    fun `baby axolotl adds the floor walk whenever the walk tracker is started`() {
        val states = CreatureAnimation.AxolotlStates(AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState(), AnimationState())
        states.walk.start(0)
        val pose = ModelPose(CreatureMeshes.babyAxolotl())
        CreatureAnimation.babyAxolotl(pose, states, 0.0f, 0.0f, 1.0f)
        assertEquals(pose["right_front_leg"].pitch, 2.5f * deg, 1.0E-5f)
    }

    fun `shulker is drawn with the standard z offset`() {
        val shulker = living(Shulker)
        val m: Mat4f = shulker.draws().first().matrix
        val det = m[0, 0] * (m[1, 1] * m[2, 2] - m[1, 2] * m[2, 1]) - m[0, 1] * (m[1, 0] * m[2, 2] - m[1, 2] * m[2, 0]) + m[0, 2] * (m[1, 0] * m[2, 1] - m[1, 1] * m[2, 0])
        val scale = 1.0f - 1.0f / 4096.0f
        assertEquals(abs(det), scale * scale * scale, 1.0E-6f)
    }

    fun `dying player keeps the swim tilt`() {
        val player = renderer.create(RemotePlayerEntity).unsafeCast<LivingModelRenderer<*>>()
        player.state.swimAmount = 1.0f
        val placement = EntityRenderLogic.Placement(bodyRotation = 0.0f, deathTime = 5.0f)
        val actual = rotations(player, placement)
        val expected = MMat4f().also { EntityRenderLogic.rotations(it, placement); it.rotateXAssign(-90.0f * deg) }
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(actual[row, column], expected[row, column], 1.0E-5f)
    }

    fun `a player fall-flying for ten ticks has full tilt on its first rendered frame`() {
        val player = living(RemotePlayerEntity)
        player.entity.isFlyingWithElytra = true
        repeat(10) { player.entity.forceTick() }
        assertEquals(player.entity.fallFlyTicks, 10)
        player.state.fallFlying = true
        val matrix = rotations(player, EntityRenderLogic.Placement(bodyRotation = 0.0f))
        assertEquals((matrix.unsafe * Vec3f(0.0f, 1.0f, 0.0f)).y, 0.0f, 1.0E-5f)
    }

    private fun rotations(player: LivingModelRenderer<*>, placement: EntityRenderLogic.Placement): MMat4f {
        val rotations = LivingModelRenderer::class.declaredMemberFunctions.single { it.name == "rotations" }.apply { isAccessible = true }
        return MMat4f().also { rotations.call(player, it, placement) }
    }

    fun `fishing bobber submits one culled cutout quad with a player owner`() {
        val bobber = renderer.create(FishingBobber) as FishingBobberRenderer
        assertTrue(bobber.draws().isEmpty())
        bobber.entity.owner = renderer.createEntity(RemotePlayerEntity)
        val quad = bobber.draws().single()
        assertTrue(quad.culled)
        assertEquals(quad.overlay, OverlayTexture.NO_OVERLAY)
        assertTrue(bobber.translucent.draws.isEmpty())
    }

    fun `bat and baby turtle are culled cutout, the adult turtle is not`() {
        assertTrue(living(Bat).draws().first().culled)
        val turtle = living(Turtle)
        assertFalse(turtle.draws().first().culled)
        turtle.entity.data[AgeableMob.BABY] = true
        assertTrue(turtle.draws().first().culled)
    }
}
