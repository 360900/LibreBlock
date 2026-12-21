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

package org.libreblock.gui.rendering.map

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.test.ITUtil.allocate
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.map.MapRecord
import org.libreblock.data.world.map.MapTextureBackend
import org.libreblock.data.world.map.MapTextureEntry
import org.libreblock.data.world.map.WorldMaps
import org.libreblock.gui.rendering.camera.arm.ArmRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.view.CameraView
import org.libreblock.gui.rendering.camera.view.ViewManager
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.camera.view.person.ThirdPersonView
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.util.math.SineTable
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["map"])
class FirstPersonMapTest {

    private class DummyItem(name: String) : Item(minecraft(name))

    @Test
    fun `two-handed pitch tilt test vectors`() {
        // p 0 or any p <= 4.5 -> t 1, m 1
        for (p in listOf(-90f, 0f, 4.5f)) {
            val tilt = FirstPersonMapLayout.twoHandedTilt(p)
            assertEquals(tilt.t, 1.0f, 1e-6f)
            assertEquals(tilt.m, 1.0f, 1e-5f)
        }

        // p 22.5 -> t 0.6, m ≈ 0.65451
        val t22 = FirstPersonMapLayout.twoHandedTilt(22.5f)
        assertEquals(t22.t, 0.6f, 1e-6f)
        assertEquals(t22.m, 0.65451f, 1e-4f)

        // p 45 -> t 0.1, m ≈ 0.02447
        val t45 = FirstPersonMapLayout.twoHandedTilt(45.0f)
        assertEquals(t45.t, 0.1f, 1e-6f)
        assertEquals(t45.m, 0.02447f, 1e-4f)

        // p >= 49.5 -> t 0, m 0
        for (p in listOf(49.5f, 60f, 90f)) {
            val tilt = FirstPersonMapLayout.twoHandedTilt(p)
            assertEquals(tilt.t, 0.0f, 1e-6f)
            assertEquals(tilt.m, 0.0f, 1e-5f)
        }
    }

    @Test
    fun `layout selection test vectors`() {
        val filledMap = DummyItem("filled_map")
        val torch = DummyItem("torch")
        val stone = DummyItem("stone")

        val mapStack = ItemStack(filledMap, components = ItemComponents(mapOf(minecraft("map_id") to 3)))
        val torchStack = ItemStack(torch)
        val stoneMapStack = ItemStack(stone, components = ItemComponents(mapOf(minecraft("map_id") to 3)))

        // main hand filled map, displayed off hand empty -> two-handed
        val twoHand = FirstPersonMapLayout.selectLayout(mapStack, null)
        assertEquals(twoHand.main, FirstPersonMapLayout.HandMode.TWO_HANDED_MAP)
        assertEquals(twoHand.off, FirstPersonMapLayout.HandMode.NONE)

        // main hand filled map, off hand torch -> one-handed map on main arm, torch normal
        val withTorch = FirstPersonMapLayout.selectLayout(mapStack, torchStack)
        assertEquals(withTorch.main, FirstPersonMapLayout.HandMode.ONE_HANDED_MAP)
        assertEquals(withTorch.off, FirstPersonMapLayout.HandMode.NORMAL_ITEM)

        // main hand empty, off hand map, main arm right -> plain right arm; one-handed map on left side (s = -1)
        val offMap = FirstPersonMapLayout.selectLayout(null, mapStack)
        assertEquals(offMap.main, FirstPersonMapLayout.HandMode.PLAIN_ARM)
        assertEquals(offMap.off, FirstPersonMapLayout.HandMode.ONE_HANDED_MAP)
        assertEquals(FirstPersonMapLayout.sideSign(FirstPersonMapLayout.armForHand(Hands.OFF, Arms.RIGHT)), -1.0f)

        // main hand minecraft:stone with minecraft:map_id 3 -> drawn as a map
        val stoneMap = FirstPersonMapLayout.selectLayout(stoneMapStack, null)
        assertEquals(stoneMap.main, FirstPersonMapLayout.HandMode.TWO_HANDED_MAP)
    }

    @Test
    fun `two-handed map uses ArmRenderer interpolated view pitch`() {
        val player = createPlayer()
        player.physics.oldRotation = EntityRotation(0.0f, 10.0f)
        player.physics.forceSetRotation(EntityRotation(0.0f, 50.0f))
        val base = ArmRenderer.twoHandedMapBase(
            player,
            Mat4f(),
            partial = 0.5f,
            h = 0.0f,
            w = 0.0f,
            swingHand = null,
            swingType = FirstPersonMapLayout.SwingType.NONE,
        )
        assertEquals(base.tilt.t, 1.0f - 30.0f / 45.0f + 0.1f, 1e-6f)
        assertEquals(ArmRenderer.viewRotation(player, 0.5f).pitch, 30.0f, 1e-6f)
    }

    @Test
    fun `first person view rotation interpolates yaw and pitch at the partial tick`() {
        val player = createPlayer()
        player.physics.oldRotation = EntityRotation(350.0f, 10.0f)
        player.physics.forceSetRotation(EntityRotation(10.0f, 30.0f))
        val view = ArmRenderer.viewRotation(player, 0.5f)
        assertEquals(view.yaw, 360.0f, 1e-5f)
        assertEquals(view.pitch, 20.0f, 1e-5f)
        val atEnd = ArmRenderer.viewRotation(player, 1.0f)
        assertEquals(atEnd.yaw, 10.0f)
        assertEquals(atEnd.pitch, 30.0f)
    }

    @Test
    fun `first person view yaw is not wrapped past half a turn`() {
        val player = createPlayer()
        player.physics.oldRotation = EntityRotation(270.0f, 0.0f)
        player.physics.forceSetRotation(EntityRotation(270.0f, 0.0f))
        for (partial in floatArrayOf(0.0f, 0.5f, 1.0f)) assertEquals(ArmRenderer.viewRotation(player, partial).yaw, 270.0f, 1e-5f)
    }

    @Test
    fun `two-handed swing type none is not swung and off-hand whack has w 0`() {
        val identity = Mat4f()

        // swing type NONE is not swung (behavior 23.1 & 23.4)
        val noneBase = FirstPersonMapLayout.twoHandedBase(identity, pitch = 49.5f, h = 0f, w = 0.5f, swingHand = Hands.MAIN, swingType = FirstPersonMapLayout.SwingType.NONE)
        assertFalse(noneBase.swung)

        // whack on main hand is swung
        val whackBase = FirstPersonMapLayout.twoHandedBase(identity, pitch = 49.5f, h = 0f, w = 0.5f, swingHand = Hands.MAIN, swingType = FirstPersonMapLayout.SwingType.WHACK)
        assertTrue(whackBase.swung)

        // two-handed with swing on off hand: main hand w = 0
        val wMain = FirstPersonMapLayout.handSwingProgress(Hands.MAIN, swingHand = Hands.OFF, swingProgress = 0.5f)
        assertEquals(wMain, 0.0f)
        val offWhack = FirstPersonMapLayout.twoHandedBase(identity, pitch = 49.5f, h = 0f, w = wMain, swingHand = Hands.OFF, swingType = FirstPersonMapLayout.SwingType.WHACK)
        val noSwing = FirstPersonMapLayout.twoHandedBase(identity, pitch = 49.5f, h = 0f, w = 0f, swingHand = null, swingType = FirstPersonMapLayout.SwingType.NONE)
        val p1 = offWhack.matrix * Vec4f(0f, 0f, 0f, 1f)
        val p2 = noSwing.matrix * Vec4f(0f, 0f, 0f, 1f)
        assertEquals(p1.x, p2.x, 1e-6f)
        assertEquals(p1.y, p2.y, 1e-6f)
        assertEquals(p1.z, p2.z, 1e-6f)

        // Verify two-handed tilt translation at p = 0 and p = 49.5 with h = 0.25
        val tilt0 = FirstPersonMapLayout.twoHandedBase(identity, pitch = 0f, h = 0.25f, w = 0f, swingHand = null, swingType = FirstPersonMapLayout.SwingType.NONE)
        val o0 = tilt0.matrix * Vec4f(0f, 0f, 0f, 1f)
        assertEquals(o0.y, 0.04f - 1.2f * 0.25f - 0.5f, 1e-5f)
        assertEquals(o0.z, -0.72f, 1e-5f)

        val tilt50 = FirstPersonMapLayout.twoHandedBase(identity, pitch = 50f, h = 0.25f, w = 0f, swingHand = null, swingType = FirstPersonMapLayout.SwingType.NONE)
        val o50 = tilt50.matrix * Vec4f(0f, 0f, 0f, 1f)
        assertEquals(o50.y, 0.04f - 1.2f * 0.25f, 1e-5f)
        assertEquals(o50.z, -0.72f, 1e-5f)
    }

    @Test
    fun `two-handed whack sines take single-precision pi products`() {
        val w = 0.25914f
        val pi = Math.PI.toFloat()
        val base = FirstPersonMapLayout.twoHandedBase(Mat4f(), pitch = 50f, h = 0f, w = w, swingHand = Hands.MAIN, swingType = FirstPersonMapLayout.SwingType.WHACK)
        val origin = base.matrix * Vec4f(0f, 0f, 0f, 1f)
        assertEquals(origin.y, 0.1f * SineTable.sin((w * pi).toDouble()) + 0.04f, 1e-7f)
        assertEquals(origin.z, -0.4f * SineTable.sin((kotlin.math.sqrt(w) * pi).toDouble()) - 0.72f, 1e-7f)
    }

    @Test
    fun `hand extraction uploads map texture even in third person`() {
        val maps = WorldMaps()
        var uploads = 0
        maps.textures.backend = object : MapTextureBackend {
            override fun upload(entry: MapTextureEntry, record: MapRecord) { uploads++ }
            override fun freeAll() = Unit
        }
        maps.getOrCreate(7, 0, false)
        maps.flag(7)
        val entry = maps.textures[7]!!
        assertEquals(uploads, 0)

        val mapStack = ItemStack(DummyItem("filled_map"), components = ItemComponents(mapOf(minecraft("map_id") to 7)))
        // Behavior 24: extraction runs unconditionally whenever local player and level exist (even third person / scoping)
        FirstPersonMapLayout.extractHandMaps(maps, mapStack, null)
        assertEquals(uploads, 1)
        assertFalse(entry.dirty)

        // Second frame without packet -> not re-uploaded
        FirstPersonMapLayout.extractHandMaps(maps, mapStack, null)
        assertEquals(uploads, 1)
    }

    /** Draws the arm renderer once with a held map and returns how many map uploads it caused. */
    private fun armDrawUploads(state: Boolean, thirdPerson: Boolean, hudHidden: Boolean): Int {
        val context = EntityRendererTestUtil.createContext()
        val renderers = RendererManager::class.java.allocate()
        val map = linkedMapOf<Any, Any>(GUIRenderer to GUIRenderer::class.java.allocate().apply { this.hudHidden = hudHidden })
        RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(renderers, map)
        context::renderer.forceSet(renderers)
        if (state) context::firstPerson.forceSet(RenderContext.FirstPersonState(0.0f, LightLevel.MAX))
        if (thirdPerson) {
            @Suppress("UNCHECKED_CAST")
            val view = ViewManager::class.java.getDeclaredField("view\$delegate").apply { isAccessible = true }.get(context.camera.view) as DataObserver<CameraView>
            view.set(ThirdPersonView(context.camera, true))
        }
        val session = context.requireSession()
        assertFalse(ArmRenderer.shouldDraw(context.firstPerson, context.panoramic, context.camera.view.view is FirstPersonView, !hudHidden, session.camera.entity, session.player))
        val maps = session.world.maps
        var uploads = 0
        maps.textures.backend = object : MapTextureBackend {
            override fun upload(entry: MapTextureEntry, record: MapRecord) { uploads++ }
            override fun freeAll() = Unit
        }
        maps.getOrCreate(7, 0, false)
        maps.flag(7)
        session.player.hands.shown[Hands.OFF.ordinal] = ItemStack(DummyItem("filled_map"), components = ItemComponents(mapOf(minecraft("map_id") to 7)))
        ArmRenderer(context).draw()
        return uploads
    }

    @Test
    fun `arm renderer extracts held maps when the hand is not drawn`() {
        assertEquals(armDrawUploads(state = false, thirdPerson = false, hudHidden = false), 1)
    }

    @Test
    fun `arm renderer extracts held maps in third person`() {
        assertEquals(armDrawUploads(state = true, thirdPerson = true, hudHidden = false), 1)
    }

    @Test
    fun `arm renderer extracts held maps with the HUD hidden`() {
        assertEquals(armDrawUploads(state = true, thirdPerson = false, hudHidden = true), 1)
    }
}
