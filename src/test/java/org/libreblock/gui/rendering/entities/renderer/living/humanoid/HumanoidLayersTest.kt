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

package org.libreblock.gui.rendering.entities.renderer.living.humanoid

import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.swing.SwingTypes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.ModelCube
import org.libreblock.gui.rendering.chunk.entities.model.ModelPart
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EquipmentLayers
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of rendering/entity-models: humanoid armor, held-item and worn-head layers (behaviors 41, 42, 155 and 156). */
class HumanoidLayersTest {
    private val pi = PI.toFloat()

    private fun assertVec(expected: Vec3f, actual: Vec3f, delta: Float = 1.0E-5f) {
        assertEquals(expected.x, actual.x, delta, "x")
        assertEquals(expected.y, actual.y, delta, "y")
        assertEquals(expected.z, actual.z, delta, "z")
    }

    private fun inflation(cube: ModelCube) = cube.inflateAxes ?: Vec3f(cube.inflate)

    /** Cube corners about the part pivot. */
    private fun extents(cube: ModelCube): Pair<Vec3f, Vec3f> {
        val g = inflation(cube)
        return Pair(cube.from - g, cube.from + cube.size + g)
    }

    private fun origin(matrix: MMat4f) = matrix.unsafe * Vec3f.EMPTY

    @Test
    fun `leather layers as drawn`() {
        val leather = MountEquipment.parse(mapOf("layers" to mapOf("humanoid" to listOf(mapOf("texture" to "minecraft:leather", "dyeable" to mapOf("color_when_undyed" to 0xA06540)), mapOf("texture" to "minecraft:leather_overlay")))))
        val layers = leather.getValue(EquipmentLayers.HUMANOID)
        assertEquals(0xFFA06540.toInt(), MountEquipment.color(layers[0], 0))
        assertEquals(-1, MountEquipment.color(layers[1], 0))
        assertEquals(0xFF3366FF.toInt(), MountEquipment.color(layers[0], 0x3366FF or EquipmentLayers.OPAQUE))
        assertEquals(-1, MountEquipment.color(layers[1], 0x3366FF or EquipmentLayers.OPAQUE))
        assertEquals(minecraft("entity/equipment/humanoid/leather"), MountEquipment.texture(EquipmentLayers.HUMANOID, layers[0].texture))
        assertEquals(minecraft("entity/equipment/humanoid/leather_overlay"), MountEquipment.texture(EquipmentLayers.HUMANOID, layers[1].texture))
    }

    @Test
    fun `equippable slot and asset`() {
        val chest = HumanoidArmor.equippable(mapOf("slot" to 3, "asset_id" to "minecraft:leather"))!!
        assertEquals(EquipmentSlots.CHEST, chest.slot)
        assertEquals(minecraft("leather"), chest.asset)
        assertEquals(EquipmentSlots.HEAD, HumanoidArmor.equippable(mapOf("slot" to 4))!!.slot)
        assertNull(HumanoidArmor.equippable(mapOf("slot" to 4))!!.asset)
        assertEquals(EquipmentSlots.FEET, HumanoidArmor.equippable(mapOf("slot" to "feet"))!!.slot)
        assertNull(HumanoidArmor.equippable(null))
    }

    @Test
    fun `leggings and helmet extents on an adult zombie`() {
        val legs = HumanoidArmor.HUMANOID.use(EquipmentSlots.LEGS, false)!!
        assertEquals(EquipmentLayers.HUMANOID_LEGGINGS, legs.type)
        val (legMin, legMax) = extents(legs.mesh.find("right_leg")!!.cubes[0])
        assertVec(Vec3f(-2.4f, -0.4f, -2.4f), legMin)
        assertVec(Vec3f(2.4f, 12.4f, 2.4f), legMax)
        val (bodyMin, bodyMax) = extents(legs.mesh.find("body")!!.cubes[0])
        assertVec(Vec3f(-4.5f, -0.5f, -2.5f), bodyMin)
        assertVec(Vec3f(4.5f, 12.5f, 2.5f), bodyMax)

        val helmet = HumanoidArmor.HUMANOID.use(EquipmentSlots.HEAD, false)!!
        assertEquals(EquipmentLayers.HUMANOID, helmet.type)
        val (headMin, headMax) = extents(helmet.mesh.find("head")!!.cubes[0])
        assertVec(Vec3f(-5.0f, -9.0f, -5.0f), headMin)
        assertVec(Vec3f(5.0f, 1.0f, 5.0f), headMax)
        val (hatMin, hatMax) = extents(helmet.mesh.find("hat")!!.cubes[0])
        assertVec(Vec3f(-5.5f, -9.5f, -5.5f), hatMin)
        assertVec(Vec3f(5.5f, 1.5f, 5.5f), hatMax)
        for (part in listOf("body", "right_arm", "left_arm", "right_leg", "left_leg")) assertTrue(helmet.mesh.find(part)!!.cubes.isEmpty(), part)
    }

    @Test
    fun `baby zombie boots`() {
        val boots = HumanoidArmor.HUMANOID.use(EquipmentSlots.FEET, true)!!
        assertEquals(EquipmentLayers.HUMANOID_BABY, boots.type)
        val leg: ModelPart = boots.mesh.find("left_leg")!!
        assertTrue(leg.cubes.isEmpty())
        assertTrue(boots.mesh.find("right_leg")!!.cubes.isEmpty())
        val foot = boots.mesh.find("left_foot")!!
        val (min, max) = extents(foot.cubes[0])
        val pivot = leg.pivot + foot.pivot
        assertVec(Vec3f(-0.4f, 22.4f, -1.8f), pivot + min)
        assertVec(Vec3f(2.4f, 24.4f, 1.8f), pivot + max)
    }

    @Test
    fun `small armor stand chestplate`() {
        val chest = HumanoidArmor.ARMOR_STAND.use(EquipmentSlots.CHEST, true)!!
        assertEquals(EquipmentLayers.HUMANOID, chest.type)
        val small = EquipmentLayers.armorStandArmor(EquipmentSlots.CHEST, small = true)
        assertEquals(small.find("body")!!.pivot, chest.mesh.find("body")!!.pivot)
        assertEquals(0.5f, chest.mesh.find("body")!!.scale.x, 1.0E-5f)
        assertEquals(EquipmentLayers.HUMANOID_LEGGINGS, HumanoidArmor.ARMOR_STAND.use(EquipmentSlots.LEGS, true)!!.type)
    }

    @Test
    fun `piglin brute uses adult armor for baby slots and skeletons have no baby armor`() {
        val adult = HumanoidArmor.PIGLIN_BRUTE.use(EquipmentSlots.CHEST, false)!!.mesh
        val baby = HumanoidArmor.PIGLIN_BRUTE.use(EquipmentSlots.CHEST, true)!!.mesh
        assertEquals(adult, baby)
        assertNull(HumanoidArmor.WITHER_SKELETON.use(EquipmentSlots.CHEST, true))
        assertEquals(1.2f, HumanoidArmor.WITHER_SKELETON.use(EquipmentSlots.CHEST, false)!!.mesh.find("root")!!.scale.x, 1.0E-5f)
        assertEquals(1.0625f, HumanoidArmor.HUSK.use(EquipmentSlots.CHEST, false)!!.mesh.find("root")!!.scale.x, 1.0E-5f)
        assertEquals(6.0f, HumanoidArmor.GIANT.use(EquipmentSlots.CHEST, false)!!.mesh.find("root")!!.scale.x, 1.0E-5f)
    }

    @Test
    fun `armor follows the body pose`() {
        val body = ModelPose(PlayerMeshes.WIDE)
        body["hat"].visible = false
        body["right_arm"].pitch = 0.5f
        body["right_leg"].y += 1.0f
        val helmet = ModelPose(HumanoidArmor.PLAYER.use(EquipmentSlots.HEAD, false)!!.mesh)
        HumanoidArmor.follow(helmet, body, visibility = true)
        assertFalse(helmet["hat"].visible)
        assertTrue(helmet["head"].visible)

        val chest = ModelPose(HumanoidArmor.PLAYER.use(EquipmentSlots.CHEST, false)!!.mesh)
        HumanoidArmor.follow(chest, body, visibility = true)
        assertEquals(0.5f, chest["right_arm"].pitch, 1.0E-6f)

        val stand = ModelPose(HumanoidMeshes.armorStand())
        stand["right_leg"].y += 1.0f
        stand["right_arm"].visible = false
        val standLegs = ModelPose(HumanoidArmor.ARMOR_STAND.use(EquipmentSlots.LEGS, false)!!.mesh)
        HumanoidArmor.follow(standLegs, stand)
        assertEquals(12.0f, standLegs["right_leg"].y, 1.0E-5f)
        val standChest = ModelPose(HumanoidArmor.ARMOR_STAND.use(EquipmentSlots.CHEST, false)!!.mesh)
        HumanoidArmor.follow(standChest, stand)
        assertTrue(standChest["right_arm"].visible)

        val babyBody = ModelPose(HumanoidMeshes.babyZombie())
        babyBody["right_leg"].pitch = 0.3f
        val babyLegs = ModelPose(HumanoidArmor.HUMANOID.use(EquipmentSlots.LEGS, true)!!.mesh)
        HumanoidArmor.follow(babyLegs, babyBody)
        assertEquals(0.3f, babyLegs["right_leg"].pitch, 1.0E-6f)
        assertEquals(19.0f, babyLegs["waist"].y, 1.0E-6f)
        assertEquals(-1.5f, babyLegs["right_leg"].x, 1.0E-6f)
    }

    @Test
    fun `held item hand transforms`() {
        val zombie = ModelPose(HumanoidMeshes.humanoid())
        val right = HeldItems.matrix(MMat4f(), Arms.RIGHT, false) { m, arm -> HeldItems.humanoid(m, zombie, arm) }
        assertVec(Vec3f(-6.0f / 16.0f, 12.0f / 16.0f, -2.0f / 16.0f), origin(right))
        val left = HeldItems.matrix(MMat4f(), Arms.LEFT, false) { m, arm -> HeldItems.humanoid(m, zombie, arm) }
        assertVec(Vec3f(6.0f / 16.0f, 12.0f / 16.0f, -2.0f / 16.0f), origin(left))
        val baby = HeldItems.matrix(MMat4f(), Arms.RIGHT, true) { m, arm -> HeldItems.humanoid(m, zombie, arm) }
        assertVec(Vec3f(-5.0f / 16.0f, 6.5f / 16.0f, -1.0f / 16.0f), origin(baby))

        zombie["right_arm"].pitch = -pi / 2.0f
        val raised = HeldItems.matrix(MMat4f(), Arms.RIGHT, false) { m, arm -> HeldItems.humanoid(m, zombie, arm) }
        assertVec(Vec3f(-6.0f / 16.0f, 0.0f, -10.0f / 16.0f), origin(raised))

        val skeleton = ModelPose(HumanoidMeshes.skeleton())
        val skelRight = HeldItems.matrix(MMat4f(), Arms.RIGHT, false) { m, arm -> HeldItems.humanoid(m, skeleton, arm, 1.0f) }
        assertVec(Vec3f(-5.0f / 16.0f, 12.0f / 16.0f, -2.0f / 16.0f), origin(skelRight))
        val skelLeft = HeldItems.matrix(MMat4f(), Arms.LEFT, false) { m, arm -> HeldItems.humanoid(m, skeleton, arm, 1.0f) }
        assertVec(Vec3f(5.0f / 16.0f, 12.0f / 16.0f, -2.0f / 16.0f), origin(skelLeft))

        val slim = ModelPose(PlayerMeshes.SLIM)
        val slimRight = HeldItems.matrix(MMat4f(), Arms.RIGHT, false) { m, arm -> HeldItems.humanoid(m, slim, arm, 0.5f) }
        assertVec(Vec3f(-5.5f / 16.0f, 12.0f / 16.0f, -2.0f / 16.0f), origin(slimRight))
    }

    @Test
    fun `spear item use transform applies only to the using hand`() {
        val state = LivingRenderState().apply {
            mainHand = ItemStack(object : Item(minecraft("iron_spear")) {}, components = ItemComponents(
                added = mapOf(minecraft("kinetic_weapon") to mapOf("delay_ticks" to 10, "forward_movement" to 1.0f)),
            ))
            usingArm = Arms.LEFT
            usingTicks = 5
        }
        val other = MMat4f()
        HeldItems.useItem(other, state, Arms.RIGHT)
        assertVec(Vec3f(0.0f, 0.0f, 0.0f), origin(other))
        assertVec(Vec3f(0.0f, 1.0f, 0.0f), other.unsafe * Vec3f(0.0f, 1.0f, 0.0f))
        assertNull(state.spearUse(Arms.RIGHT))

        state.usingArm = Arms.RIGHT
        val actual = MMat4f().apply { HeldItems.useItem(this, state, Arms.RIGHT) }
        val expected = MMat4f().apply {
            translateZAssign(0.0876975f)
            translateAssign(Vec3f(0.0f, -0.03125f, 0.125f))
            rotateXAssign(-35.0f * pi / 180.0f)
            translateAssign(Vec3f(0.0f, 0.03125f, -0.125f))
            translateZAssign(0.125f)
            rotateYAssign(-22.5f * pi / 180.0f)
            translateZAssign(-0.125f)
        }
        assertVec(origin(expected), origin(actual))
        assertVec(expected.unsafe * Vec3f(0.0f, 1.0f, 0.0f), actual.unsafe * Vec3f(0.0f, 1.0f, 0.0f))
    }

    @Test
    fun `baby zombie villager no-hat model keeps only the head pivot`() {
        val overlay = VillagerOverlays.Overlay("zombie_villager/baby/plains", noHat = true)
        val head = ZombieVillagerRenderer.OVERLAYS[overlay]!!.mesh.find("head")!!
        assertVec(Vec3f(0.0f, 16.0f, 0.0f), head.pivot)
        assertTrue(head.cubes.isEmpty())
        assertTrue(head.children.isEmpty())
    }

    @Test
    fun `worn player head draws the profile skin over its default skin`() {
        fun texture(id: Int, end: Vec2f) = object : ShaderTexture {
            override val shaderId = id
            override val transparency = TextureTransparencies.OPAQUE
            override fun transformUV(uv: Vec2f) = Vec2f(uv.x * end.x, uv.y * end.y)
            override fun transformUV(u: Float, v: Float) = PackedUV(u * end.x, v * end.y)
            override fun transformU(u: Float) = u * end.x
            override fun transformV(v: Float) = v * end.y
            override fun transformUV(uv: PackedUV) = uv
        }
        val skin = texture(1, Vec2f(1.0f, 1.0f))
        val override = WornHead.skinOverride(skin, texture(2, Vec2f(0.5f, 0.25f)))
        assertSame(skin, override.texture)
        assertEquals(Vec2f(2.0f, 4.0f), override.scale)
    }

    @Test
    fun `worn player head resolves its profile skin and falls back to the default skin`() {
        class Skin(name: String, val end: Vec2f = Vec2f(1.0f, 1.0f)) : DynamicTexture(name) {
            override val shaderId = 1
            override fun transformUV(uv: Vec2f) = Vec2f(uv.x * end.x, uv.y * end.y)
        }
        val profile = mapOf("name" to "Alex", "id" to "0f3b1c2d-1111-2222-3333-444455556666")
        val skin = Skin("skin")
        val default = Skin("default", Vec2f(0.5f, 0.25f))
        val indices = ArrayList<Int>()
        val resolved = ArrayList<Any>()
        fun resolve(skull: WornHead.Skull, texture: DynamicTexture?, fallback: ShaderTexture? = default) = WornHead.profileSkin(skull, { resolved += it; texture }) { indices += it; fallback }

        val player = WornHead.Skull("player", profile)
        assertNull(resolve(player, skin), "the skin is still loading")
        assertEquals(listOf<Any>(profile), resolved)
        skin.state = DynamicTextureState.LOADED
        val override = resolve(player, skin)!!
        assertSame(skin, override.texture)
        assertEquals(Vec2f(2.0f, 4.0f), override.scale)
        assertEquals(listOf(BlockEntityRenderLogic.profileSkinIndex(profile)), indices.distinct())

        assertNull(resolve(player, null), "an unresolved profile keeps the default skin")
        assertNull(resolve(player, skin, null), "a missing default skin keeps the default skin")
        resolved.clear()
        assertNull(resolve(WornHead.Skull("player", null), skin), "a head without a profile")
        assertNull(resolve(WornHead.Skull("zombie", profile), skin), "not a player head")
        assertTrue(resolved.isEmpty())
    }

    @Test
    fun `stab swing turns the swinging hand item`() {
        val state = LivingRenderState().apply { swingType = SwingTypes.STAB; swing = 0.2f; swingArm = Arms.RIGHT }
        val right = MMat4f().apply { HeldItems.stab(this, state, Arms.RIGHT, null) }
        val expected = MMat4f().apply { translateAssign(Vec3f(0.0f, -0.125f, 0.125f)); rotateXAssign(-70.0f * pi / 180.0f); translateAssign(Vec3f(0.0f, 0.125f, -0.125f)) }
        fun assertMatrix(expected: MMat4f, actual: MMat4f) = (0 until 16).forEach { assertEquals(expected.unsafe[it / 4, it % 4], actual.unsafe[it / 4, it % 4], 1.0E-6f) }
        assertMatrix(expected, right)
        val spear = ItemStack(object : Item(minecraft("iron_spear")) {}, components = ItemComponents(added = mapOf(minecraft("kinetic_weapon") to mapOf("forward_movement" to 0.5f))))
        assertMatrix(MMat4f(expected).apply { translateAssign(Vec3f(0.0f, 0.5f, 0.0f)) }, MMat4f().apply { HeldItems.stab(this, state, Arms.RIGHT, spear) })
        val defaulted = ItemStack(object : Item(minecraft("wooden_spear")) {}.apply { defaults = mapOf("minecraft:kinetic_weapon" to mapOf("forward_movement" to 0.25f)) })
        assertMatrix(MMat4f(expected).apply { translateAssign(Vec3f(0.0f, 0.25f, 0.0f)) }, MMat4f().apply { HeldItems.stab(this, state, Arms.RIGHT, defaulted) })
        assertEquals(MMat4f().unsafe, MMat4f().apply { HeldItems.stab(this, state, Arms.LEFT, spear) }.unsafe)
        state.swingType = SwingTypes.WHACK
        assertEquals(MMat4f().unsafe, MMat4f().apply { HeldItems.stab(this, state, Arms.RIGHT, spear) }.unsafe)
    }

    @Test
    fun `part transform order and skipped rotation`() {
        val pose = ModelPose(HumanoidMeshes.humanoid())
        val part = pose["head"]
        part.offset(16.0f, 0.0f, 0.0f)
        part.rotation(0.0f, pi / 2.0f, 0.0f)
        val matrix = MMat4f().apply { HeldItems.part(this, part) }
        assertVec(Vec3f(1.0f, 0.0f, -1.0f), matrix.unsafe * Vec3f(1.0f, 0.0f, 0.0f))
        part.rotation(0.0f, 0.0f, 0.0f)
        part.sx = 2.0f
        val scaled = MMat4f().apply { HeldItems.part(this, part) }
        assertVec(Vec3f(3.0f, 0.0f, 0.0f), scaled.unsafe * Vec3f(1.0f, 0.0f, 0.0f))
    }

    @Test
    fun `allay, vex and copper golem hands`() {
        val allay = ModelPose(org.libreblock.gui.rendering.entities.renderer.living.creature.CreatureMeshes.allay())
        allay["right_arm"].pitch = 0.4f
        allay["left_arm"].pitch = -0.9f
        val a = MMat4f().apply { HeldItems.allay(this, allay) }
        val expected = MMat4f().apply {
            HeldItems.chain(this, allay, "body")
            translateAssign(Vec3f(0.0f, 1.0f / 16.0f, 3.0f / 16.0f))
            rotateXAssign(0.4f)
            scaleAssign(Vec3f(0.7f))
            translateAssign(Vec3f(1.0f / 16.0f, 0.0f, 0.0f))
        }
        assertVec(origin(expected), origin(a))

        val vex = ModelPose(org.libreblock.gui.rendering.entities.renderer.living.monster.MonsterMeshes.vex())
        val arm = MMat4f().apply { HeldItems.chain(this, vex, "right_arm") }
        val v = MMat4f().apply { HeldItems.vex(this, vex, Arms.RIGHT) }
        assertVec(origin(arm) + Vec3f(0.046875f * 0.55f, -0.15625f * 0.55f, 0.078125f * 0.55f), origin(v))

        val golem = ModelPose(org.libreblock.gui.rendering.entities.renderer.living.animal.CopperGolemMesh.standing())
        val golemArm = origin(MMat4f().apply { HeldItems.chain(this, golem, "left_arm") })
        val idle = MMat4f().apply { HeldItems.copperGolem(this, golem, Arms.LEFT, true) }
        assertVec(golemArm + Vec3f(0.125f, 0.0f, 0.0f), origin(idle))
        val busy = MMat4f().apply { HeldItems.copperGolem(this, golem, Arms.LEFT, false) }
        assertVec(golemArm + Vec3f(-0.125f * 0.55f, 0.3125f * 0.55f, -0.1875f * 0.55f), origin(busy))
    }

    @Test
    fun `spyglass clamps the head pitch`() {
        val pose = ModelPose(PlayerMeshes.WIDE)
        pose["head"].pitch = 2.0f
        val clamped = MMat4f().apply { HeldItems.spyglass(this, pose, Arms.RIGHT) }
        pose["head"].pitch = pi / 2.0f
        val limit = MMat4f().apply { HeldItems.spyglass(this, pose, Arms.RIGHT) }
        assertVec(origin(limit), origin(clamped))
        pose["head"].pitch = 0.0f
        assertVec(Vec3f(-2.5f / 16.0f * 0.625f, -0.25f + 1.0f / 16.0f * 0.625f, 0.0f), origin(MMat4f().apply { HeldItems.spyglass(this, pose, Arms.RIGHT) }))
    }

    @Test
    fun `worn head transforms`() {
        assertEquals(-0.1171875f, WornHead.VILLAGER.y)
        assertEquals(-0.07421875f, WornHead.VILLAGER.k)
        assertEquals(0.85f, WornHead.VILLAGER.babyScale)
        assertEquals(1.0019531f, WornHead.PIGLIN.h)
        assertEquals(1.0f, WornHead.PIGLIN.v)
        assertEquals(0.9f, WornHead.PIGLIN.babyScale)
        assertEquals(0.75f, WornHead.ZOMBIE.babyScale)

        val pose = ModelPose(HumanoidMeshes.humanoid())
        val item = MMat4f().apply {
            WornHead.headTransform(this, pose, WornHead.VILLAGER, false)
            WornHead.itemTransform(this, WornHead.VILLAGER.y)
        }
        assertVec(Vec3f(0.0f, -0.25f - 0.1171875f, 0.0f), origin(item))
        assertVec(Vec3f(-0.625f, 0.0f, 0.0f), item.unsafe * Vec3f(1.0f, 0.0f, 0.0f) - origin(item))
        assertVec(Vec3f(0.0f, -0.625f, 0.0f), item.unsafe * Vec3f(0.0f, 1.0f, 0.0f) - origin(item))
        assertVec(Vec3f(0.0f, 0.0f, 0.625f), item.unsafe * Vec3f(0.0f, 0.0f, 1.0f) - origin(item))

        val skull = MMat4f().apply {
            WornHead.headTransform(this, pose, WornHead.ZOMBIE, true)
            WornHead.skullTransform(this, 0.25f)
        }
        assertVec(Vec3f(0.0f, 0.25f * 0.75f, 0.0f), origin(skull))
        assertVec(Vec3f(1.1875f * 0.75f, 0.0f, 0.0f), skull.unsafe * Vec3f(1.0f, 0.0f, 0.0f) - origin(skull))

        val piglin = MMat4f().apply { WornHead.headTransform(this, pose, WornHead.PIGLIN, false) }
        assertVec(Vec3f(1.0019531f, 1.0f, 1.0019531f), piglin.unsafe * Vec3f(1.0f, 1.0f, 1.0f))
    }

    @Test
    fun `villager crossed arms item and enderman carried block`() {
        val villager = ModelPose(HumanoidMeshes.villager())
        val crossed = MMat4f().apply { HeldItems.crossedArms(this, villager) }
        assertVec(Vec3f(0.0f, 0.4f, -0.3996563f), origin(crossed), 1.0E-4f)
        assertVec(Vec3f(0.0f, -1.07f * 0.9375f, 0.0f), crossed.unsafe * Vec3f(0.0f, 1.0f, 0.0f) - origin(crossed), 1.0E-4f)

        val carried = MMat4f().apply { EndermanAnimation.carried(this) }
        assertVec(Vec3f(0.353553f, 0.863692f, -0.685871f), origin(carried), 1.0E-4f)
    }

    @Test
    fun `end portal and end gateway carried by an enderman`() {
        val carried = MMat4f().apply { EndermanAnimation.carried(this) }
        val portal = (MMat4f(carried) * BlockStateForms.END_PORTAL).unsafe * Vec3f(0.5f)
        assertEquals(0.902f, 1.501f - portal.y, 1.0E-3f)
        assertVec(Vec3f(0.0f, portal.y, -0.782f), portal, 1.0E-3f)
        val gateway = carried.unsafe * Vec3f(0.5f)
        assertEquals(0.872f, 1.501f - gateway.y, 1.0E-3f)
        assertVec(Vec3f(0.0f, gateway.y, -0.771f), gateway, 1.0E-3f)
        assertEquals(0.5f, (carried.unsafe * Vec3f(1.0f, 0.0f, 0.0f) - origin(carried)).length(), 1.0E-6f)
    }

    @Test
    fun `worn skulls`() {
        assertEquals("wither_skeleton", WornHead.kind("wither_skeleton_skull"))
        assertEquals("skeleton", WornHead.kind("skeleton_skull"))
        assertEquals("dragon", WornHead.kind("dragon_head"))
        assertEquals("piglin", WornHead.kind("piglin_head"))
        assertEquals("zombie", WornHead.kind("zombie_head"))
        assertEquals("creeper", WornHead.kind("creeper_head"))
        assertEquals("player", WornHead.kind("player_head"))
        assertSame(BlockEntityModels.HUMANOID_HEAD, WornHead.definition("player"))
        // entity-models 41: a skull block item is a worn skull whatever class the version's registry built it with; other head items are drawn as items
        val profile = mapOf("name" to "a")
        val head = ItemStack(object : Item(minecraft("player_head")) {}, components = ItemComponents(added = mapOf(minecraft("profile") to profile)))
        assertEquals("player", WornHead.skull(head)!!.kind)
        assertEquals(profile, WornHead.skull(head)!!.profile)
        assertNull(WornHead.item(head))
        assertEquals("wither_skeleton", WornHead.skull(ItemStack(object : Item(minecraft("wither_skeleton_skull")) {}))!!.kind)
        val pumpkin = ItemStack(object : Item(minecraft("carved_pumpkin")) {})
        assertNull(WornHead.skull(pumpkin))
        assertSame(pumpkin, WornHead.item(pumpkin))

        val dragon = ModelPose(BlockEntityModels.DRAGON_HEAD)
        WornHead.animate(dragon, "dragon", 0.0f)
        assertEquals(0.2f, dragon["jaw"].pitch, 1.0E-6f)
        WornHead.animate(dragon, "dragon", 2.5f)
        assertEquals(0.4f, dragon["jaw"].pitch, 1.0E-6f)
        val piglin = ModelPose(BlockEntityModels.PIGLIN_HEAD)
        WornHead.animate(piglin, "piglin", 0.0f)
        assertEquals(-0.7f, piglin["left_ear"].roll, 1.0E-6f)
        assertEquals(0.7f, piglin["right_ear"].roll, 1.0E-6f)
    }

    @Test
    fun `equipment passes use the standard Z offset layering`() {
        assertEquals(1.0f, EntityRenderLogic.Z_OFFSET)
        val camera = Vec3f(3, 4, 5)
        val layered = CameraUtil.layering(EntityRenderLogic.Z_OFFSET, camera) * Vec3f(3.0f, 4.0f, 5.0f + 4096.0f)
        assertEquals(5.0f + 4095.0f, layered.z, 1e-3f)
        assertEquals(3.0f, layered.x, 1e-4f)
    }

    @Test
    fun `equipment submissions with trim and glint`() {
        val copper = listOf(MountEquipment.Layer(minecraft("copper"), false, null))
        val overrides = listOf(EquipmentLayers.TrimOverride(material = minecraft("copper"), palette = minecraft("trim/copper_darker")))
        val trim = EquipmentLayers.Trim(minecraft("coast"), minecraft("coast"), minecraft("copper"), minecraft("trim/copper"))
        val layer = MountEquipment.name("armor", EquipmentLayers.HUMANOID, minecraft("copper"))

        val trimmed = MountEquipment.draws(copper, overrides, EquipmentLayers.HUMANOID, "armor", trim = trim)
        assertEquals(listOf(layer, layer), trimmed.map { it.name })
        assertEquals(0, trimmed[0].glint)
        assertNull(trimmed[0].trim)
        assertEquals(minecraft("textures/trims/entity/humanoid/coast.png"), trimmed[1].trim!!.base)
        assertEquals(minecraft("trim/copper_darker"), trimmed[1].trim!!.palette)
        assertEquals(minecraft("textures/entity/equipment/humanoid/copper.png"), trimmed[1].trim!!.layer)
        assertEquals(0xFFFFFF, trimmed[1].tint.rgb)
        assertTrue(!trimmed[1].decal && trimmed[1].outline)

        val other = MountEquipment.draws(copper, overrides, EquipmentLayers.HUMANOID, "armor", trim = EquipmentLayers.Trim(minecraft("coast"), minecraft("coast"), minecraft("gold"), minecraft("trim/gold"), decal = true))
        assertEquals(minecraft("trim/gold"), other[1].trim!!.palette)
        assertTrue(other[1].decal)

        val foil = MountEquipment.draws(copper, overrides, EquipmentLayers.HUMANOID, "armor", foil = true, trim = trim)
        assertEquals(listOf(0, 0, MountEquipment.GLINT or ItemGlint.OVERLAY), foil.map { it.glint })
        assertEquals(listOf(true, true, false), foil.map { it.outline })
        assertNull(foil[2].trim)

        val leather = listOf(MountEquipment.Layer(minecraft("leather"), true, null), MountEquipment.Layer(minecraft("leather_overlay"), false, null))
        val pending = MountEquipment.draws(leather, emptyList(), EquipmentLayers.HUMANOID, "armor", foil = true)
        assertEquals(listOf(MountEquipment.name("armor", EquipmentLayers.HUMANOID, minecraft("leather_overlay"))), pending.map { it.name })
        assertEquals(ItemGlint.STANDARD or ItemGlint.ARMOR, pending[0].glint)

        val baby = MountEquipment.draws(copper, overrides, EquipmentLayers.HUMANOID_BABY, "armor", foil = true, trim = trim)
        assertEquals(listOf(MountEquipment.GLINT), baby.map { it.glint })
        assertNull(baby[0].trim)
        assertTrue(MountEquipment.draws(emptyList(), overrides, EquipmentLayers.HUMANOID, "armor", foil = true, trim = trim).isEmpty())
    }
}
