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

package org.libreblock.gui.rendering.entities.draw

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.renderer.vehicle.BoatRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["entity_renderer", "rendering"])
class ModelBatchesTest {
    private val body = libreblock("batch_body")
    private val armor = libreblock("batch_armor")
    private val buffers = HashMap<ResourceLocation, DummyVertexBuffer>()

    private fun setup(): EntitiesRenderer {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        context::transparency.forceSet(ImprovedTransparency(context))
        val field = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val baked = field.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        for (name in listOf(body, armor)) {
            val buffer = DummyVertexBuffer(context.system as DummyRenderSystem, PositionOnlyMeshStruct)
            buffers[name] = buffer
            baked[name] = BakedSkeletalModel(Mesh(buffer).apply { load() }, BakedSkeletalTransform(0, Vec3f.EMPTY, mapOf("root" to BakedSkeletalTransform(1, Vec3f.EMPTY, emptyMap()))), 2, emptyMap())
        }
        return entities
    }

    private fun draw(name: ResourceLocation, tint: RGBColor = ChatColors.WHITE.rgb(), glint: Int = 0, mode: ModelDrawFeature.Mode = ModelDrawFeature.Mode.DRAW) =
        ModelDrawFeature.Draw(name, BoatRenderer.PATCH.mesh, emptyMap(), MMat4f().unsafe, tint, LightLevel.MAX, glint = glint, mode = mode)

    private fun EntitiesRenderer.bucket(vararg draws: ModelDrawFeature.Draw, layer: EntityLayer = EntityLayer.Opaque): ModelDrawFeature.Bucket {
        val feature = ModelDrawFeature(create(Pig), layer)
        draws.forEach(feature::submit)
        feature.commit()
        return feature.buckets.single()
    }

    private fun List<ModelBatches.Batch>.names() = map { batch -> buffers.entries.firstOrNull { it.value === batch.material?.mesh?.buffer }?.key to batch.instances.size }

    fun `equal opaque models are one draw per layer of the model`() {
        val entities = setup()
        val overlay = ItemGlint.OVERLAY
        val buckets = List(100) { entities.bucket(draw(body, RGBColor(it, 0, 0)), draw(armor), draw(armor, glint = overlay)) }
        val batches = ModelBatches.batches(buckets, false)
        assertEquals(batches.names(), listOf(body to 100, armor to 100, armor to 100))
        assertEquals(batches.map { it.material!!.glint }, listOf(0, 0, overlay))
        assertEquals(batches[0].instances.map { it.tint.red }, (0 until 100).toList())
        ModelBatches.draw(buckets, false)
        assertEquals(buffers[body]!!.instanced, listOf(85, 15), "256 matrices hold 85 instances of 2 transforms and their values")
        assertEquals(buffers[armor]!!.instanced, listOf(85, 15, 85, 15))
    }

    fun `blended models keep their order`() {
        val entities = setup()
        val far = entities.bucket(draw(body), draw(armor), layer = EntityLayer.Translucent)
        val near = entities.bucket(draw(armor), draw(body), layer = EntityLayer.Translucent)
        assertEquals(ModelBatches.batches(listOf(far, near), true).names(), listOf(body to 1, armor to 2, body to 1))
    }

    fun `depth only draws come last`() {
        val entities = setup()
        val buckets = List(2) { entities.bucket(draw(body, mode = ModelDrawFeature.Mode.DEPTH), draw(armor)) }
        val batches = ModelBatches.batches(buckets, false)
        assertEquals(batches.names(), listOf(armor to 2, null to 0, null to 0))
    }

    fun `many equal models are few draws`() {
        val entities = setup()
        entities::layers.forceSet(LayerSettings())
        val drawer = EntityDrawer(entities).apply { registerLayers() }
        repeat(80) { drawer += entities.bucket(draw(body), draw(armor)) }
        drawer.prepare()
        var draws = 0
        (entities.context.system as DummyRenderSystem).onDraw = { draws++ }
        for (element in entities.layers.elements) element.renderer()
        assertEquals(draws, 2)
    }

    fun `the water masks of many boats are few draws`() {
        val context = setup().context
        fun masks(name: ResourceLocation, count: Int) = List(count) { context.models.skeletal[name]!!.createInstance(context) }
        context.skeletal.batch.drawWaterMask(masks(body, 60) + masks(armor, 3) + masks(body, 40))
        assertEquals(buffers[body]!!.instanced, listOf(85, 15))
        assertEquals(buffers[armor]!!.instanced, listOf(3))
    }
}
