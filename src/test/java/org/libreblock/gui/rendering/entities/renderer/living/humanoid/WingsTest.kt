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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.mount.MountEquipment
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.glint.ItemGlint
import kotlin.math.PI
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The wings layer and elytra animation of rendering/entity-models behavior 33. */
class WingsTest {
    private val pi = PI.toFloat()

    @Test
    fun wingsSitBehindTheBodyOnTheElytraModel() {
        assertEquals(0.125f, Wings.BACK)
        assertEquals("wings", Wings.TYPE)
        assertSame(PlayerMeshes.ELYTRA, Wings.ADULT.mesh)
        val avatar = PlayerMeshes.avatar(false)
        assertEquals(Wings.BACK * 16.0f, avatar.find("left_wing")!!.pivot.z)
        assertEquals(Wings.BACK * 16.0f, avatar.find("right_wing")!!.pivot.z)
        assertEquals(PlayerModelMeshBuilder.WINGS_BIT, 1 shl 10)
    }

    @Test
    fun babyUsesTheHalfScaleElytra() {
        assertSame(PlayerMeshes.BABY_ELYTRA, Wings.BABY.mesh)
        assertEquals(0.5f, Wings.BABY.mesh.parts[EntityMesh.ROOT]!!.scale.x)
        assertEquals(1.0f, Wings.ADULT.mesh.parts[EntityMesh.ROOT]!!.scale.x)
    }

    @Test
    fun anglesMoveThreeTenthsOfTheWayEachTick() {
        val state = Wings.State()
        val rest = Vec3f(pi / 12, 0.0f, -pi / 12)
        assertEquals(rest, state.angles(0.0f))
        val r = 1.0f - 0.5f.pow(1.5f)
        assertEquals(0.646447f, r, 1e-6f)
        val target = Wings.target(fallFlying = true, crouching = false, normalizedY = -0.5f)
        assertEquals(pi / 12 + r * (pi / 9 - pi / 12), target.x, 1e-6f)
        assertEquals(-pi / 12 + r * (-pi / 2 + pi / 12), target.z, 1e-6f)
        state.tick(target)
        val once = rest.x + (target.x - rest.x) * 0.3f
        assertEquals(once, state.angles(1.0f).x, 1e-6f)
        assertEquals(rest.x + 0.5f * (once - rest.x), state.angles(0.5f).x, 1e-6f)
        state.tick(target)
        assertEquals(once + (target.x - once) * 0.3f, state.angles(1.0f).x, 1e-6f)
        assertEquals(once, state.angles(0.0f).x, 1e-6f)
    }

    @Test
    fun crouchTargetsAndPose() {
        val crouch = Wings.target(fallFlying = false, crouching = true, normalizedY = 0.0f)
        assertEquals(Vec3f(2.0f * pi / 9.0f, 0.08726646f, -pi / 4.0f), crouch)
        assertEquals(Vec3f(pi / 12, 0.0f, -pi / 12), Wings.target(fallFlying = false, crouching = false, normalizedY = 0.0f))
        val rising = Wings.target(fallFlying = true, crouching = true, normalizedY = 0.3f)
        assertEquals(pi / 9, rising.x, 1e-6f); assertEquals(0.0f, rising.y); assertEquals(-pi / 2, rising.z, 1e-6f)
        val pose = ModelPose(PlayerMeshes.ELYTRA)
        Wings.pose(pose, crouch, crouching = true)
        assertEquals(crouch.x, pose["left_wing"].pitch); assertEquals(crouch.y, pose["left_wing"].yaw); assertEquals(crouch.z, pose["left_wing"].roll)
        assertEquals(crouch.x, pose["right_wing"].pitch); assertEquals(-crouch.y, pose["right_wing"].yaw); assertEquals(-crouch.z, pose["right_wing"].roll)
        assertEquals(3.0f, pose["left_wing"].y); assertEquals(3.0f, pose["right_wing"].y)
        Wings.pose(pose, crouch, crouching = false)
        assertEquals(0.0f, pose["left_wing"].y)
    }

    @Test
    fun playerTextureLayersAreParsed() {
        val layers = MountEquipment.parse(mapOf("layers" to mapOf("wings" to listOf(mapOf("texture" to "minecraft:elytra", "use_player_texture" to true)))))
        val layer = layers["wings"]!!.single()
        assertTrue(layer.player)
        assertEquals(-1, MountEquipment.color(layer, 0))
    }

    @Test
    fun playerTexturedElytraKeepsTheGlintOfItsLayer() {
        val layers = MountEquipment.parse(mapOf("layers" to mapOf("wings" to listOf(mapOf("texture" to "minecraft:elytra", "use_player_texture" to true))))).getValue("wings")
        val foil = MountEquipment.draws(layers, emptyList(), Wings.TYPE, Wings.ADULT.model, foil = true)
        assertTrue(foil.single().player)
        assertEquals(ItemGlint.STANDARD or ItemGlint.ARMOR, Wings.glint(foil))
        assertEquals(0, Wings.glint(MountEquipment.draws(layers, emptyList(), Wings.TYPE, Wings.ADULT.model)))
        assertEquals(0, Wings.glint(emptyList()))
    }
}
