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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.NameTagVisibilities
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EquipmentLayers
import org.libreblock.gui.rendering.entities.model.code.HumanoidAnimation
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import kotlin.math.PI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of rendering/entity-models: pipeline, player, humanoids and equipment layers (behaviors 3 to 58, 102, 155 to 156). */
class EquipmentAndHumanoidTest {
    private val pi = PI.toFloat()

    @Test
    fun `team name tag visibility and spectator outlines`() {
        assertFalse(EntityRenderLogic.showLivingNameTag(true, hudHidden = true, isCamera = false, visibleToLocal = false, isVehicle = false, discrete = false, distance2 = 4.0, isLocalPlayer = false, teamVisibility = NameTagVisibilities.ALWAYS))
        assertTrue(EntityRenderLogic.showLivingNameTag(true, hudHidden = true, isCamera = false, visibleToLocal = true, isVehicle = false, discrete = false, distance2 = 4.0, isLocalPlayer = false, teamVisibility = NameTagVisibilities.ALWAYS))
        assertFalse(EntityRenderLogic.showLivingNameTag(true, hudHidden = false, isCamera = false, visibleToLocal = true, isVehicle = false, discrete = true, distance2 = 1024.0, isLocalPlayer = false, teamVisibility = NameTagVisibilities.ALWAYS))
        assertTrue(EntityRenderLogic.appearsGlowing(sharedGlowing = false, isPlayer = true, localSpectator = true, outlinesKeyHeld = true))
        assertFalse(EntityRenderLogic.appearsGlowing(sharedGlowing = false, isPlayer = false, localSpectator = true, outlinesKeyHeld = true))
    }

    @Test
    fun `special shadow radii`() {
        assertEquals(0.1f, EntityRenderLogic.pufferfishShadowRadius(0), 1.0E-5f)
        assertEquals(0.2f, EntityRenderLogic.pufferfishShadowRadius(1), 1.0E-5f)
        assertEquals(0.3f, EntityRenderLogic.pufferfishShadowRadius(2), 1.0E-5f)
        assertEquals(1.0f, EntityRenderLogic.cubeShadowRadius(4), 1.0E-5f)
        assertEquals(0.125f, EntityRenderLogic.shadowRadius(0.5f, 1.0f, 0.5f, 0.5f), 1.0E-5f)
        assertEquals(1.5f, EntityRenderLogic.displayShadow(1.0f, 3.0f, 0.25f), 1.0E-5f)
        assertEquals(1.0f, EntityRenderLogic.shadowRadius(2.0f, 1.0f, 0.5f), 1.0E-5f)
    }

    @Test
    fun `player cape, elytra, stuck arrows and stingers`() {
        assertEquals(76.0f, PlayerMeshes.capePitch(100.0f, 20.0f), 1.0E-5f)
        val r = 1.0f - Math.pow(0.5, 1.5).toFloat()
        assertEquals(0.646447f, r, 1.0E-5f)
        val target = PlayerMeshes.elytraTarget(fallFlying = true, crouching = false, normalizedY = -0.5f)
        assertEquals(EntityRenderLogic.lerp(r, pi / 12.0f, pi / 9.0f), target.x, 1.0E-5f)
        assertEquals(EntityRenderLogic.lerp(r, -pi / 12.0f, -pi / 2.0f), target.z, 1.0E-5f)
        assertEquals("cape_tex", PlayerMeshes.elytraTexture<String>(null, "cape_tex", true))
        assertEquals(null, PlayerMeshes.elytraTexture<String>(null, "cape_tex", false))
        assertEquals(0.5f, PlayerMeshes.BABY_ELYTRA.find("root")!!.scale.x, 1.0E-5f)
        assertTrue(PlayerMeshes.stuckPlacements(42, 0, false).isEmpty())
        assertEquals(0.5f, PlayerMeshes.snapStingerAxis(0.3f))
        assertEquals(1.0f, PlayerMeshes.snapStingerAxis(0.7f))
    }

    @Test
    fun `stuck object placement on its part`() {
        val pose = ModelPose(PlayerMeshes.avatar(false))
        fun place(part: String, placement: PlayerMeshes.StuckPlacement) = MMat4f().apply { PlayerMeshes.stuckTransform(this, pose[part], placement) }
        val body = place("body", PlayerMeshes.StuckPlacement("body", 0.5f, 0.5f, 0.5f, 0.0f, 0.0f)) * Vec3f.EMPTY
        assertEquals(0.0f, body.x, 1.0E-6f); assertEquals(6.0f / 16.0f, body.y, 1.0E-6f); assertEquals(0.0f, body.z, 1.0E-6f)
        pose["right_arm"].pitch = pi / 2.0f
        val arm = place("right_arm", PlayerMeshes.StuckPlacement("right_arm", 1.0f, 1.0f, 0.5f, 0.0f, 0.0f)) * Vec3f.EMPTY
        assertEquals(-4.0f / 16.0f, arm.x, 1.0E-6f); assertEquals(2.0f / 16.0f, arm.y, 1.0E-6f); assertEquals(10.0f / 16.0f, arm.z, 1.0E-6f)
        val turned = place("head", PlayerMeshes.StuckPlacement("head", 0.0f, 0.0f, 0.0f, 90.0f, 0.0f)) * Vec3f(1.0f, 0.0f, 0.0f)
        assertEquals(-4.0f / 16.0f, turned.x, 1.0E-6f); assertEquals(-0.5f, turned.y, 1.0E-6f); assertEquals(-4.0f / 16.0f - 1.0f, turned.z, 1.0E-6f)
    }

    @Test
    fun `fall flying divisor and crossbow charge`() {
        assertEquals(1.0f, HumanoidAnimation.fallFlyingDivisor(0.2f), 1.0E-5f)
        assertEquals(64.0f, HumanoidAnimation.fallFlyingDivisor(0.8f), 1.0E-4f)
        val state = LivingRenderState()
        val startPose = ModelPose(HumanoidMeshes.humanoid())
        HumanoidAnimation.apply(startPose, state, HumanoidAnimation.Input(rightArm = HumanoidAnimation.ArmPose.CROSSBOW_CHARGE, crossbowCharge = 0.0f), Arms.RIGHT)
        assertEquals(-0.8f, startPose["right_arm"].yaw, 1.0E-5f)
        assertEquals(0.4f, startPose["left_arm"].yaw, 1.0E-5f)
        val fullPose = ModelPose(HumanoidMeshes.humanoid())
        HumanoidAnimation.apply(fullPose, state, HumanoidAnimation.Input(rightArm = HumanoidAnimation.ArmPose.CROSSBOW_CHARGE, crossbowCharge = 1.0f), Arms.RIGHT)
        assertEquals(0.85f, fullPose["left_arm"].yaw, 1.0E-5f)
    }

    @Test
    fun `skeleton, bogged and parched`() {
        val state = LivingRenderState()
        val skelPose = ModelPose(HumanoidMeshes.skeleton())
        SkeletonAnimation.animate(skelPose, state, aggressive = true, bow = false)
        assertEquals(-pi / 2.0f, skelPose["right_arm"].pitch, 1.0E-5f)
        assertEquals(-pi / 2.0f, skelPose["left_arm"].pitch, 1.0E-5f)
        assertEquals(-0.1f, skelPose["right_arm"].yaw, 1.0E-5f)
        assertEquals(0.1f, skelPose["left_arm"].yaw, 1.0E-5f)
        assertEquals(0.1f, skelPose["right_arm"].roll, 1.0E-5f)
        assertEquals(-0.1f, skelPose["left_arm"].roll, 1.0E-5f)

        val bogged = HumanoidMeshes.skeleton(mushrooms = true)
        assertEquals(6, bogged.find("mushrooms")!!.children.size)

        val parched = HumanoidMeshes.parched()
        val body = parched.find("body")!!
        assertEquals(Vec2i(64, 64), body.cubes[0].textureSize)
        assertEquals(Vec2i(16, 16), body.cubes[0].textureOffset)
        assertEquals(Vec2i(16, 48), body.cubes[2].textureOffset)
        assertEquals(0.025f, body.cubes[2].inflate)
        val rArm = parched.find("right_arm")!!
        assertEquals(Vec3f(3.0f, 12.0f, 3.0f), rArm.cubes[1].size)
        assertEquals(Vec2i(42, 33), rArm.cubes[1].textureOffset)
    }

    @Test
    fun `enderman, villager, witch, illager, piglin and armor stand`() {
        val enderman = HumanoidMeshes.enderman()
        assertEquals(Vec3f(0.0f, -13.0f, 0.0f), enderman.find("head")!!.pivot)
        assertEquals(Vec3f(0.0f, -14.0f, 0.0f), enderman.find("body")!!.pivot)
        assertEquals(Vec3f(2.0f, 30.0f, 2.0f), enderman.find("right_arm")!!.cubes[0].size)
        val emPose = ModelPose(enderman)
        EndermanAnimation.animate(emPose, LivingRenderState(), carrying = true, creepy = false)
        assertEquals(-0.5f, emPose["right_arm"].pitch, 1.0E-5f)
        assertEquals(-0.5f, emPose["left_arm"].pitch, 1.0E-5f)
        assertEquals(0.05f, emPose["right_arm"].roll, 1.0E-5f)
        assertEquals(-0.05f, emPose["left_arm"].roll, 1.0E-5f)

        val villager = HumanoidMeshes.villager()
        assertEquals(0.9375f, villager.find("root")!!.scale.x, 1.0E-5f)
        assertEquals(Vec3f(8.0f, 10.0f, 8.0f), villager.find("head")!!.cubes[0].size)
        assertEquals(Vec3f(8.0f, 12.0f, 6.0f), villager.find("body")!!.cubes[0].size)
        val overlays = VillagerOverlays.overlays("villager", minecraft("plains"), minecraft("none"), 1, false)
        assertEquals(listOf(VillagerOverlays.Overlay("villager/type/plains")), overlays)

        val witch = HumanoidMeshes.witch()
        assertEquals(1.501f, witch.find("root")!!.pivot.y, 1.0E-4f)
        assertEquals(0.9375f, witch.find("root")!!.scale.x, 1.0E-5f)
        val brim = witch.find("hat")!!.children["brim"]!!
        assertEquals(Vec3f(16.0f, 16.0f, 1.0f), brim.cubes[0].size)
        assertEquals(Vec2i(30, 47), brim.cubes[0].textureOffset)
        assertEquals(-pi / 2.0f, brim.rotation.x, 1.0E-5f)

        val illagerPose = ModelPose(HumanoidMeshes.illager())
        IllagerAnimation.animate(illagerPose, LivingRenderState(), IllagerAnimation.Pose.CROSSED, true)
        assertTrue(illagerPose["arms"].visible)
        assertFalse(illagerPose["right_arm"].visible)
        assertFalse(illagerPose["left_arm"].visible)

        val piglin = HumanoidMeshes.piglin()
        assertEquals(Vec2i(32, 48), piglin.find("left_arm")!!.cubes[0].textureOffset)
        assertFalse(piglin.find("left_arm")!!.cubes[0].mirror)
        assertEquals(Vec2i(48, 48), piglin.find("left_sleeve")!!.cubes[0].textureOffset)
        assertEquals(Vec2i(16, 48), piglin.find("left_leg")!!.cubes[0].textureOffset)
        assertEquals(Vec2i(0, 48), piglin.find("left_pants")!!.cubes[0].textureOffset)
        assertEquals(Vec2i(16, 32), piglin.find("jacket")!!.cubes[0].textureOffset)
        assertTrue(piglin.find("hat")!!.cubes.isEmpty())
        val pPose = ModelPose(piglin)
        PiglinAnimation.ears(pPose, 0.0f, 0.0f, 0.0f, false)
        assertEquals(-0.603599f, pPose["left_ear"].roll, 1.0E-4f)
        assertEquals(0.603599f, pPose["right_ear"].roll, 1.0E-4f)
        val bpPose = ModelPose(HumanoidMeshes.babyPiglin())
        PiglinAnimation.ears(bpPose, 0.0f, 0.0f, 0.0f, true)
        assertEquals(-0.1672665f, bpPose["left_ear"].roll, 1.0E-5f)
        assertEquals(-0.6109f, HumanoidMeshes.babyPiglin().find("left_ear_flap")!!.rotation.z, 1.0E-5f)

        val standPose = ModelPose(HumanoidMeshes.armorStand())
        ArmorStandAnimation.animate(standPose, LivingRenderState(), Vec3f.EMPTY, Vec3f(90.0f, 0.0f, 0.0f), Vec3f.EMPTY, Vec3f.EMPTY, Vec3f.EMPTY, Vec3f.EMPTY, true, true, 0.0f)
        assertEquals(pi / 2.0f, standPose["right_body_stick"].pitch, 1.0E-5f)
        assertEquals(pi / 2.0f, standPose["left_body_stick"].pitch, 1.0E-5f)
        assertEquals(pi / 2.0f, standPose["shoulder_stick"].pitch, 1.0E-5f)

        val smallStand = HumanoidMeshes.small(HumanoidMeshes.armorStand(), headCubes = true)
        val sHead = smallStand.find("head")!!
        assertEquals(Vec3f(0.0f, 12.75f, 0.0f), sHead.pivot)
        assertEquals(0.75f, sHead.scale.x, 1.0E-5f)
        assertEquals(Vec3f(-1.0f / 3.0f, 0.0f, -1.0f / 3.0f), sHead.cubes[0].inflateAxes)
        assertEquals(Vec3f(0.0f, 12.0f, 0.0f), smallStand.find("body")!!.pivot)
        assertEquals(Vec3f(0.0f, 18.0f, 0.0f), smallStand.find("base_plate")!!.pivot)
        assertEquals(0.5f, smallStand.find("body")!!.scale.x, 1.0E-5f)
    }

    @Test
    fun `equipment layers, trims, glint uv and armor meshes`() {
        val uv0 = EquipmentLayers.glintUv(1.0f, 0.0f, 0L)
        assertEquals(0.157569f, uv0.x, 1.0E-5f)
        assertEquals(0.027784f, uv0.y, 1.0E-5f)
        val uv55k = EquipmentLayers.glintUv(0.0f, 0.0f, 55000L)
        assertEquals(-0.5f, uv55k.x, 1.0E-5f)
        assertEquals(0.833333f, uv55k.y, 1.0E-5f)

        val leather = EquipmentLayers.Asset(
            mapOf(
                "humanoid" to listOf(
                    EquipmentLayers.Layer(minecraft("leather"), dyeable = true, undyed = 0xA06540),
                    EquipmentLayers.Layer(minecraft("leather_overlay")),
                ),
            ),
        )
        val undyed = EquipmentLayers.resolve(leather, "humanoid", startOrder = 1)
        assertEquals(3, undyed.nextOrder)
        assertEquals(0xFFA06540.toInt(), undyed.submissions[0].color)
        assertEquals(EquipmentLayers.WHITE, undyed.submissions[1].color)
        assertEquals(minecraft("textures/entity/equipment/humanoid/leather.png"), undyed.submissions[0].texture)
        assertEquals(minecraft("textures/entity/equipment/humanoid/leather_overlay.png"), undyed.submissions[1].texture)

        val dyed = EquipmentLayers.resolve(leather, "humanoid", dyedColor = 0x3366FF, startOrder = 1)
        assertEquals(0xFF3366FF.toInt(), dyed.submissions[0].color)
        assertEquals(EquipmentLayers.WHITE, dyed.submissions[1].color)

        val blackDyed = EquipmentLayers.resolve(leather, "humanoid", dyedColor = 0x000000, startOrder = 1)
        assertEquals(0xFF000000.toInt(), blackDyed.submissions[0].color)

        val enchanted = EquipmentLayers.resolve(leather, "humanoid", foil = true, startOrder = 1)
        assertTrue(enchanted.submissions[0].glint)
        assertFalse(enchanted.submissions[1].glint)

        val copper = EquipmentLayers.Asset(
            layers = mapOf("humanoid" to listOf(EquipmentLayers.Layer(minecraft("copper")))),
            trimOverrides = listOf(EquipmentLayers.TrimOverride(material = minecraft("copper"), palette = minecraft("trim/copper_darker"))),
        )
        val trim = EquipmentLayers.Trim(minecraft("coast"), minecraft("coast"), minecraft("copper"), minecraft("trim/copper"))
        val trimmed = EquipmentLayers.resolve(copper, "humanoid", trim = trim, startOrder = 1)
        assertEquals(3, trimmed.nextOrder)
        assertEquals(EquipmentLayers.PassKind.TRIM, trimmed.submissions[1].kind)
        assertEquals(minecraft("textures/trims/entity/humanoid/coast.png"), trimmed.submissions[1].texture)
        assertEquals(minecraft("trim/copper_darker"), trimmed.submissions[1].palette)

        val trimmedFoil = EquipmentLayers.resolve(copper, "humanoid", foil = true, trim = trim, outline = 0xFF00FF00.toInt(), startOrder = 1)
        assertFalse(trimmedFoil.submissions[0].glint)
        assertEquals(EquipmentLayers.PassKind.TRIM_GLINT, trimmedFoil.submissions[2].kind)
        assertEquals(0, trimmedFoil.submissions[2].outline)

        val wolfArmor = EquipmentLayers.Asset(
            mapOf("wolf_body" to listOf(EquipmentLayers.Layer(minecraft("armadillo_scute")), EquipmentLayers.Layer(minecraft("armadillo_scute_overlay"), dyeable = true, undyed = null))),
        )
        val wolfPlan = EquipmentLayers.resolve(wolfArmor, "wolf_body", startOrder = 1)
        assertEquals(1, wolfPlan.submissions.size)
        assertEquals(2, wolfPlan.nextOrder)

        val legs = EquipmentLayers.adultArmor(EquipmentSlots.LEGS)
        assertEquals(0.4f, legs.find("right_leg")!!.cubes[0].inflate, 1.0E-5f)
        assertEquals(0.5f, legs.find("body")!!.cubes[0].inflate, 1.0E-5f)
        assertTrue(legs.find("head")!!.cubes.isEmpty())

        val helmet = EquipmentLayers.adultArmor(EquipmentSlots.HEAD)
        assertEquals(1.0f, helmet.find("head")!!.cubes[0].inflate, 1.0E-5f)
        assertEquals(1.5f, helmet.find("hat")!!.cubes[0].inflate, 1.0E-5f)
        assertTrue(helmet.find("body")!!.cubes.isEmpty())

        val piglinChest = EquipmentLayers.adultArmor(EquipmentSlots.CHEST, piglin = true)
        assertEquals(1.02f, piglinChest.find("body")!!.cubes[0].inflate, 1.0E-5f)
        assertTrue(piglinChest.find("left_ear")!!.cubes.isEmpty())

        val babyBoots = EquipmentLayers.babyArmor(EquipmentSlots.FEET)
        assertTrue(babyBoots.find("left_leg")!!.cubes.isEmpty())
        val foot = babyBoots.find("left_foot")!!.cubes[0]
        assertEquals(Vec3f(-0.1f, 0.5f, 0.3f), foot.inflateAxes)
        assertEquals(EquipmentLayers.HUMANOID_BABY, EquipmentLayers.armorLayerType(EquipmentSlots.FEET, baby = true))
        assertEquals(EquipmentLayers.HUMANOID, EquipmentLayers.armorLayerType(EquipmentSlots.CHEST, baby = true, armorStand = true))
    }
}
