/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import de.bixilon.kmath.mat.mat4.f.UnsafeMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LightningBolt
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.EntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.OutlinedFeature
import org.libreblock.gui.rendering.entities.feature.beam.RaysFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder
import org.libreblock.gui.rendering.entities.feature.block.OutlineBlockShader
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.WorldText
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.LightningBoltRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.buffer.vertex.VertexBuffer
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.test.ITUtil.allocate
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entities", "rendering"])
class EntityDrawerTest {
    private val LAYERS = EntityDrawer::class.java.getFieldOrNull("layers")!!.field

    private fun create(): EntityDrawer {
        val renderer = EntityRendererTestUtil.create()
        return EntityDrawer(renderer)
    }

    private fun EntityDrawer.entity(): Entity {
        val entity = Pig(renderer.session, EntityRendererTestUtil.PIG, EntityData(renderer.session, Int2ObjectOpenHashMap()), Vec3d(), EntityRotation.EMPTY)
        entity.init()

        return entity
    }

    private fun EntityDrawer.feature(layer: EntityLayer, priority: Int = 0, distance: Double = 0.0, order: Int = 0, collect: Boolean = true) = object : EntityRenderer<Entity>(this.renderer, entity()) {

        val drawable = object : EntityRenderFeature(this), FeatureDrawable {
            override val layer = layer
            override val priority = priority
            override val order = order
            override val sort get() = 0
            override val distance2 = distance

            override fun collect(drawer: EntityDrawer) = Unit
            override fun draw() = Unit
        }

        init {
            this.distance2 = distance
            if (collect) collect(this@feature)
        }

        override fun collect(drawer: EntityDrawer) {
            drawer += drawable
        }

        override fun toString() = "feature"
    }

    fun `no features`() {
        val drawer = create()
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Opaque].size, 0)
        assertEquals(drawer[EntityLayer.Translucent].size, 0)
    }

    fun `single opaque features`() {
        val drawer = create()
        val feature = drawer.feature(EntityLayer.Opaque)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Opaque], listOf(feature.drawable))
        assertEquals(drawer[EntityLayer.Translucent].size, 0)
    }

    fun `single translucent features`() {
        val drawer = create()
        val feature = drawer.feature(EntityLayer.Translucent)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Opaque].size, 0)
        assertEquals(drawer[EntityLayer.Translucent], listOf(feature.drawable))
    }

    fun `two opaque features, sorted by distance`() {
        val drawer = create()
        val a = drawer.feature(EntityLayer.Opaque, priority = 0, 0.0)
        val b = drawer.feature(EntityLayer.Opaque, priority = 0, 1.0)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Opaque], listOf(a.drawable, b.drawable))
    }

    fun `two translucent features, sorted by distance`() {
        val drawer = create()
        val a = drawer.feature(EntityLayer.Translucent, priority = 0, 0.0)
        val b = drawer.feature(EntityLayer.Translucent, priority = 0, 1.0)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Translucent], listOf(b.drawable, a.drawable))
    }

    fun `two translucent features, sorted by type`() {
        val drawer = create()
        val a = drawer.feature(EntityLayer.Translucent, priority = 1, 0.0)
        val b = drawer.feature(EntityLayer.Translucent, priority = 0, 0.0)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Translucent], listOf(b.drawable, a.drawable))
    }

    fun `sorted by type and distance`() {
        val drawer = create()
        val a = drawer.feature(EntityLayer.Opaque, priority = 1, 0.0)
        val b = drawer.feature(EntityLayer.Opaque, priority = 0, 0.0)
        val c = drawer.feature(EntityLayer.Opaque, priority = 0, 5.0)
        val d = drawer.feature(EntityLayer.Opaque, priority = 0, 2.0)
        val e = drawer.feature(EntityLayer.Opaque, priority = 1, 2.0)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Opaque], listOf(b.drawable, d.drawable, c.drawable, a.drawable, e.drawable))
    }

    fun `translucent items and blocks run after the name tags and models of every bucket`() {
        val drawer = create()
        val tag = drawer.feature(EntityLayer.Translucent, priority = BillboardTextFeature.PRIORITY)
        val item = ItemFeature(tag, null, null).also { drawer += it }
        val block = BlockFeature(tag, tag.entity.session.registries.block[minecraft("player_head")]!!.states.default).also { drawer += it }
        val collar = drawer.feature(EntityLayer.Translucent, order = 1)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Translucent], listOf(tag.drawable, collar.drawable))
        assertEquals(drawer[EntityLayer.TranslucentBlocks].toSet(), setOf(item, block))
        assertTrue(EntityLayer.Translucent.priority < EntityLayer.TranslucentBlocks.priority)
    }

    fun `translucent drawables of every pickup copy go to the pickup layer`() {
        val drawer = create()
        val world = drawer.feature(EntityLayer.Translucent)
        val worldItem = ItemFeature(world, null, null).also { drawer += it }
        val model = drawer.feature(EntityLayer.Translucent, collect = false).apply { pickup = true }
        val below = drawer.feature(EntityLayer.TranslucentBelow, order = -1, collect = false).apply { pickup = true }
        val opaque = drawer.feature(EntityLayer.Opaque, collect = false).apply { pickup = true }
        model.collect(drawer)
        below.collect(drawer)
        opaque.collect(drawer)
        val item = ItemFeature(model, null, null).also { drawer += it }
        val block = BlockFeature(model, model.entity.session.registries.block[minecraft("player_head")]!!.states.default).also { drawer += it }
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Translucent], listOf(world.drawable))
        assertEquals(drawer[EntityLayer.TranslucentBlocks], listOf(worldItem))
        assertEquals(drawer[EntityLayer.TranslucentBelow], emptyList<FeatureDrawable>())
        assertEquals(drawer[EntityLayer.Opaque], listOf(opaque.drawable))
        val pickups = drawer[EntityLayer.Pickup]
        assertEquals(pickups.subList(0, 2), listOf(below.drawable, model.drawable))
        assertEquals(pickups.subList(2, 4).toSet(), setOf(item, block))
    }

    fun `a pickup copy's discrete name tag stays with the world name tags`() {
        val drawer = create()
        val copy = drawer.feature(EntityLayer.Translucent, collect = false).apply { pickup = true }
        val tag = BillboardTextFeature(copy, null).apply { capturedDiscrete = true }
        drawer += tag.faded
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Translucent], listOf(tag.faded))
        assertEquals(drawer[EntityLayer.Pickup], emptyList<FeatureDrawable>())
    }

    fun `tied drawables keep the creation order of their entities whatever the collection order`() {
        val drawer = create()
        val first = drawer.feature(EntityLayer.Translucent, priority = BillboardTextFeature.PRIORITY, collect = false)
        val second = drawer.feature(EntityLayer.Translucent, priority = BillboardTextFeature.PRIORITY)
        first.collect(drawer)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Translucent], listOf(first.drawable, second.drawable))
    }

    fun `shadows draw in entity order whatever their distance`() {
        val drawer = create()
        val far = drawer.feature(EntityLayer.Shadow, distance = 5.0, collect = false)
        val near = drawer.feature(EntityLayer.Shadow, distance = 0.0)
        far.collect(drawer)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Shadow], listOf(far.drawable, near.drawable))
    }

    fun `items and blocks of a glowing entity are outlined`() {
        val drawer = create()
        val renderer = drawer.feature(EntityLayer.Opaque)
        val item = ItemFeature(renderer, null, null)
        val block = BlockFeature(renderer, renderer.entity.session.registries.block[minecraft("player_head")]!!.states.default)
        val opaque = BlockFeature(renderer, null)
        drawer += item
        drawer += block
        drawer += opaque
        assertEquals(drawer.meshOutlines(), emptyList<Any>())
        renderer.entity.data[Entity.FLAGS_DATA] = 0x40
        assertEquals(drawer.meshOutlines(), listOf(opaque to 0xFFFFFFFF.toInt(), item to 0xFFFFFFFF.toInt(), block to 0xFFFFFFFF.toInt()))
    }

    fun `pickup copies have no outlines`() {
        val drawer = create()
        val normal = drawer.feature(EntityLayer.Opaque)
        val copy = drawer.feature(EntityLayer.Opaque, collect = false).apply { pickup = true }
        normal.entity.data[Entity.FLAGS_DATA] = 0x40
        copy.entity.data[Entity.FLAGS_DATA] = 0x40
        val normalItem = ItemFeature(normal, null, null).also { drawer += it }
        ItemFeature(copy, null, null).also { drawer += it }
        val instance = SkeletalInstance::class.java.allocate()
        fun outlined(owner: EntityRenderer<*>): OutlinedFeature.Outline {
            val outline = OutlinedFeature.Outline(instance)
            drawer += object : EntityRenderFeature(owner), FeatureDrawable, OutlinedFeature {
                override val sort = 0
                override val distance2 = 0.0
                override val outlineInstances = listOf(outline)
                override fun collect(drawer: EntityDrawer) = Unit
                override fun draw() = Unit
            }
            return outline
        }
        val normalOutlined = outlined(normal)
        outlined(copy)
        assertEquals(drawer.meshOutlines(), listOf(normalItem to 0xFFFFFFFF.toInt()))
        assertEquals(drawer.outlines(), listOf(normalOutlined to 0xFFFFFFFF.toInt()))
    }

    fun `outline draws loaded item and block meshes at their matrix`() {
        val drawer = create()
        val renderer = drawer.feature(EntityLayer.Opaque)
        val context = drawer.renderer.context
        context::thread.forceSet(Thread.currentThread())
        val system = context.system as DummyRenderSystem
        val draws = ArrayList<VertexBuffer>()
        system.onDraw = { draws += it }
        val shader = OutlineBlockShader(DummyNativeShader(context))
        fun mesh() = BlockMeshBuilder(context).bake()

        val block = object : BlockFeature(renderer, null) {
            fun mesh(mesh: Mesh) = run { this.mesh = mesh }
        }
        val item = object : ItemFeature(renderer, null, null) {
            fun mesh(mesh: Mesh) = run { this.mesh = mesh }
        }
        block.drawOutline(shader)
        item.drawOutline(shader)
        assertEquals(draws.size, 0)

        val blockMesh = mesh()
        block.mesh(blockMesh)
        block.drawOutline(shader)
        assertEquals(draws.size, 0, "a mesh that is not uploaded yet")

        blockMesh.load()
        val transform = MMat4f().apply { translateAssign(Vec3f(1.0f, 2.0f, 3.0f)) }
        block.transform = transform
        block.drawOutline(shader)
        assertEquals(draws, listOf(blockMesh.buffer))
        assertEquals(shader.matrix, transform.unsafe)

        val itemMesh = mesh().apply { load() }
        item.mesh(itemMesh)
        item.drawOutline(shader)
        assertEquals(draws, listOf(blockMesh.buffer, itemMesh.buffer))
        assertEquals(shader.matrix, MMat4f().unsafe)
        system.onDraw = null
    }

    fun `mesh outlines use their own face culling`() {
        val drawer = create()
        val renderer = drawer.feature(EntityLayer.Opaque)
        val context = drawer.renderer.context
        context::thread.forceSet(Thread.currentThread())
        val system = context.system as DummyRenderSystem
        val culling = ArrayList<Boolean>()
        system.onDraw = { culling += system[RenderingCapabilities.FACE_CULLING] }
        val shader = OutlineBlockShader(DummyNativeShader(context))
        val block = object : BlockFeature(renderer, null) {
            fun mesh(mesh: Mesh) = run { this.mesh = mesh }
        }
        val item = object : ItemFeature(renderer, null, null) {
            fun mesh(mesh: Mesh) = run { this.mesh = mesh }
        }
        block.mesh(BlockMeshBuilder(context).bake().apply { load() })
        item.mesh(BlockMeshBuilder(context).bake().apply { load() })
        system[RenderingCapabilities.FACE_CULLING] = true
        block.drawOutline(shader)
        system[RenderingCapabilities.FACE_CULLING] = true
        item.drawOutline(shader)
        assertEquals(culling, listOf(block.layer.settings.faceCulling, item.layer.settings.faceCulling))
        system.onDraw = null
    }

    fun `item frame feature outlines its loaded frame and item meshes unless the frame is invisible`() {
        val entities = EntityRendererTestUtil.create()
        val frame = entities.create(ItemFrame)
        frame.updateVisibility(EntityVisibilityLevels.VISIBLE)
        frame.entity.data[Entity.FLAGS_DATA] = 0x40
        val drawer = EntityDrawer(entities)
        frame.collect(drawer)
        drawer.prepare()
        val outline = drawer.meshOutlines().single().first
        val context = entities.context
        context::thread.forceSet(Thread.currentThread())
        val system = context.system as DummyRenderSystem
        val draws = ArrayList<VertexBuffer>()
        system.onDraw = { draws += it }
        val shader = OutlineBlockShader(DummyNativeShader(context))
        val frameMesh = BlockMeshBuilder(context).bake().apply { load() }
        val itemMesh = BlockMeshBuilder(context).bake().apply { load() }
        outline::class.java.getDeclaredField("frameMesh").apply { isAccessible = true; set(outline, frameMesh) }
        outline::class.java.getDeclaredField("itemMesh").apply { isAccessible = true; set(outline, itemMesh) }
        outline::class.java.getDeclaredField("activeItem").apply { isAccessible = true; set(outline, ItemStack::class.java.allocate()) }
        outline.drawOutline(shader)
        val contentMatrix = outline::class.java.getDeclaredField("contentMatrix").apply { isAccessible = true }.get(outline) as UnsafeMat4f
        assertEquals(draws, listOf(frameMesh.buffer, itemMesh.buffer))
        assertEquals(shader.matrix._0.array.toList(), contentMatrix.array.toList())
        frame.entity.data[Entity.FLAGS_DATA] = 0x60
        outline.drawOutline(shader)
        assertEquals(draws, listOf(frameMesh.buffer, itemMesh.buffer, itemMesh.buffer))
        assertEquals(shader.matrix._0.array.toList(), contentMatrix.array.toList())
        system.onDraw = null
    }

    private class Text(val name: String, override val pages: List<Int>, val drawn: MutableList<String>, override val layer: EntityLayer, renderer: EntityRenderer<*>, override val priority: Int = BillboardTextFeature.PRIORITY, override val polygonOffset: Boolean = false) : EntityRenderFeature(renderer), WorldText {
        override val sort get() = priority
        override val distance2 get() = 0.0
        override fun collect(drawer: EntityDrawer) = Unit
        override fun draw() = run { drawn += name }
        override fun draw(page: Int) = run { drawn += "$name$page" }
    }

    private fun EntityDrawer.drawn(layer: EntityLayer, texts: (MutableList<String>) -> List<Text>): List<String> {
        val drawn = ArrayList<String>()
        for (text in texts(drawn)) this += text
        renderer::layers.forceSet(LayerSettings())
        registerLayers()
        prepare()
        renderer.layers.elements.last { it.layer === layer }.renderer()
        return drawn
    }

    fun `depth-tested texts draw by glyph page at its first use, in submission order`() {
        for (layer in listOf(EntityLayer.Translucent, EntityLayer.OpaqueText)) {
            val drawer = create()
            val b = drawer.feature(layer, distance = 5.0, collect = false)
            val a = drawer.feature(layer, distance = 1.0, collect = false)
            val drawn = drawer.drawn(layer) { listOf(Text("A", listOf(1, 3, 2), it, layer, a), Text("B", listOf(1, 2), it, layer, b), Text("C", listOf(1), it, layer, a, polygonOffset = true)) }
            assertEquals(drawn, listOf("B1", "A1", "B2", "A2", "A3", "C1"))
        }
    }

    fun `translucent texts merge only within the name tags and within the other texts`() {
        val drawer = create()
        val owner = drawer.feature(EntityLayer.Translucent, collect = false)
        val drawn = drawer.drawn(EntityLayer.Translucent) { listOf(Text("text", listOf(1), it, EntityLayer.Translucent, owner, BillboardTextFeature.TEXT_PRIORITY), Text("tag", listOf(1, 2), it, EntityLayer.Translucent, owner)) }
        assertEquals(drawn, listOf("tag1", "tag2", "text1"))
    }

    fun `see-through texts are not merged`() {
        val drawer = create()
        val owner = drawer.feature(EntityLayer.SeeThrough, collect = false)
        val drawn = drawer.drawn(EntityLayer.SeeThrough) { listOf(Text("A", listOf(1, 2), it, EntityLayer.SeeThrough, owner), Text("B", listOf(1), it, EntityLayer.SeeThrough, owner)) }
        assertEquals(drawn, listOf("A", "B"))
    }

    fun `untextured geometry of a bucket draws after its texts and before the next bucket`() {
        val drawer = create()
        val rays = RaysFeature(drawer.feature(EntityLayer.Translucent, collect = false)).also { drawer += it }
        val collar = drawer.feature(EntityLayer.Translucent, order = 1)
        val text = drawer.feature(EntityLayer.Translucent, priority = BillboardTextFeature.TEXT_PRIORITY)
        val tag = drawer.feature(EntityLayer.Translucent, priority = BillboardTextFeature.PRIORITY)
        val model = drawer.feature(EntityLayer.Translucent)
        drawer.prepare()
        assertEquals(drawer[EntityLayer.Translucent], listOf(model.drawable, tag.drawable, text.drawable, rays, collar.drawable))
    }

    fun `lightning draws after the models and texts of its bucket, before later buckets, items, water and see-through texts`() {
        val drawer = create()
        val bolt = LightningBoltRenderer(drawer.renderer, LightningBolt(drawer.renderer.session, EntityRendererTestUtil.PIG, EntityData(drawer.renderer.session, Int2ObjectOpenHashMap()), Vec3d())).features.filterIsInstance<LightningBoltRenderer.BoltFeature>().single()
        drawer += bolt
        val seeThrough = drawer.feature(EntityLayer.SeeThrough)
        val pickup = drawer.feature(EntityLayer.Pickup)
        val item = drawer.feature(EntityLayer.TranslucentBlocks)
        val collar = drawer.feature(EntityLayer.Translucent, order = 1)
        val text = drawer.feature(EntityLayer.Translucent, priority = BillboardTextFeature.TEXT_PRIORITY)
        val tag = drawer.feature(EntityLayer.Translucent, priority = BillboardTextFeature.PRIORITY)
        val far = drawer.feature(EntityLayer.Translucent, distance = 50.0)
        val near = drawer.feature(EntityLayer.Translucent)
        val shadow = drawer.feature(EntityLayer.Shadow)
        val below = drawer.feature(EntityLayer.TranslucentBelow, order = -1)
        val solidText = drawer.feature(EntityLayer.OpaqueText)
        val opaque = drawer.feature(EntityLayer.Opaque)
        drawer.renderer::layers.forceSet(LayerSettings())
        drawer.registerLayers()
        drawer.prepare()

        val layers = drawer.renderer.layers.elements.sorted().map { it.layer }
        val drawn = layers.flatMap { drawer[it as EntityLayer] }
        assertEquals(drawn, listOf(opaque, solidText, below, shadow, far, near, tag, text).map { it.drawable } + bolt + listOf(collar, item, pickup, seeThrough).map { it.drawable })
        assertTrue(bolt.layer.priority < TranslucentLayer.priority)
        assertTrue(bolt.layer.priority > OpaqueLayer.priority)
    }

    // TODO: test if type is respected

    private operator fun EntityDrawer.get(layer: EntityLayer) = LAYERS.get<Map<EntityLayer, ArrayList<FeatureDrawable>>>(this)[layer] ?: emptyList()
}
