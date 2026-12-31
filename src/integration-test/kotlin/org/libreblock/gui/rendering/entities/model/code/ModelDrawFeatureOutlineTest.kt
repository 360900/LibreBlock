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
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.renderer.vehicle.BoatRenderer
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.annotations.Test

@Test(groups = ["entity_renderer", "rendering"])
class ModelDrawFeatureOutlineTest {
    private val name = libreblock("outline_culling_test")

    fun `eyes outlines cull back faces like their draw`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        context::thread.forceSet(Thread.currentThread())
        context::transparency.forceSet(ImprovedTransparency(context))
        val dummy = context.system as DummyRenderSystem
        val field = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val baked = field.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        val mesh = Mesh(DummyVertexBuffer(dummy, PositionOnlyMeshStruct)).apply { load() }
        baked[name] = BakedSkeletalModel(mesh, BakedSkeletalTransform(0, Vec3f.EMPTY, mapOf("root" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap()))), 2, emptyMap())
        val feature = ModelDrawFeature(entities.create(Pig))
        for (eyes in listOf(false, true)) feature.submit(ModelDrawFeature.Draw(name, BoatRenderer.PATCH.mesh, emptyMap(), MMat4f().unsafe, ChatColors.WHITE.rgb(), LightLevel.MAX, eyes = eyes))
        feature.commit()
        val bucket = feature.buckets.single()
        bucket.prepare()
        bucket.draw()
        assertEquals(bucket.outlineInstances.map { it.faceCulling }, listOf(false, true))
        assertNotSame(bucket.outlineInstances[0].instance, bucket.outlineInstances[1].instance, "each draw of a model has its own pose")
    }
}
