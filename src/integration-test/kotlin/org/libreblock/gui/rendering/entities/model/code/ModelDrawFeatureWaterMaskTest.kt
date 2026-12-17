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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.renderer.vehicle.BoatRenderer
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.WaterMaskTarget
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Boats hide water through the mask, or through depth without one. */
@Test(groups = ["entity_renderer", "rendering"])
class ModelDrawFeatureWaterMaskTest {
    private val name = libreblock("boat_water_patch_test")

    private fun setup(): Triple<ModelDrawFeature.Bucket, DummyRenderSystem, RenderContext> {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        context::thread.forceSet(Thread.currentThread())
        context::transparency.forceSet(ImprovedTransparency(context))
        val dummy = context.system as DummyRenderSystem
        val renderer = entities.create(Pig)
        val field = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val baked = field.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        val mesh = Mesh(DummyVertexBuffer(dummy, PositionOnlyMeshStruct)).apply { load() }
        val transform = BakedSkeletalTransform(0, Vec3f.EMPTY, mapOf("root" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap())))
        baked[name] = BakedSkeletalModel(mesh, transform, 2, emptyMap())
        val feature = ModelDrawFeature(renderer)
        feature.submit(ModelDrawFeature.Draw(name, BoatRenderer.PATCH.mesh, emptyMap(), MMat4f().unsafe, ChatColors.WHITE.rgb(), LightLevel.MAX, mode = ModelDrawFeature.Mode.DEPTH))
        feature.commit()
        return Triple(feature.buckets.single(), dummy, context)
    }

    fun `depth draw hides water without a water mask target and skips the main pass with one`() {
        val (feature, dummy, context) = setup()
        var draws = 0
        dummy.onDraw = { draws++ }
        feature.prepare()
        context.transparency.waterMask.pass(DummyFramebuffer())
        assertFalse(context.transparency.waterMask.used)
        feature.draw()
        assertEquals(draws, 1, "the depth fallback draws the boat water patch into the main depth buffer")
        context.transparency.unload()

        val (maskedFeature, maskedDummy, maskedContext) = setup()
        var events = 0
        maskedDummy.onDraw = { draws++ }
        val target = object : WaterMaskTarget {
            override val unit = 0
            override fun begin(framebuffer: Framebuffer) { events++ }
            override fun finish(framebuffer: Framebuffer) { events++ }
            override fun unload() = Unit
        }
        maskedContext::system.forceSet(object : RenderSystem by maskedContext.system {
            override fun createWaterMaskTarget() = target
        })
        draws = 0
        maskedFeature.prepare()
        maskedContext.transparency.waterMask.pass(DummyFramebuffer())
        assertTrue(maskedContext.transparency.waterMask.used)
        assertEquals(events, 2)
        assertEquals(draws, 1, "the mask pass draws the patch into the water mask target")
        draws = 0
        maskedFeature.draw()
        assertEquals(draws, 0, "with the mask target the patch is not drawn into the main depth buffer")
        maskedContext.transparency.unload()
    }
}
