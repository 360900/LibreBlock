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

package org.libreblock.gui.rendering.shader.pack.model

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.glint.GlintTexture
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.testng.Assert.*
import org.testng.annotations.Test

/** What a pack can not draw completely is not drawn by it at all */
@Test(groups = ["rendering"])
class PackModelsIT {
    private class Backend : PackBackendFake() {
        val drawn = ArrayList<Pair<String, Int>>()

        /** The batch of each upload, and the sizes of its vertices */
        val uploads = ArrayList<Pair<PackBatch, List<Pair<Int, Int>>>>()
        override fun upload(vertices: List<PackVertices>) = vertices.map { PackPart(0, 0, it.quads) }.also { uploads += Pair(batch, vertices.map { Pair(it.quads, it.stride) }) }
        override fun draw(program: PackProgram, texture: PackSampled?, part: PackPart, order: IntArray?, start: Int, quads: Int, others: Map<String, PackSampled>) = true.also { drawn += Pair((program as Program).name, quads) }
    }

    private val texture = GuiRenderTestUtil.create().context.textures.whiteTexture.texture

    /** What is drawn of a player whose [missing] texture or [broken] program is not there, null if the client's own shader has to draw all of it */
    private fun draw(missing: Int = -1, broken: String? = null): List<Pair<String, Int>>? {
        val context = EntityRendererTestUtil.createContext()
        val backend = Backend().apply { this.missing = PackTexture(missing) }
        val frame = context.packFrame(backend)
        val models = PackModels(context, backend, frame) { if (it.name == broken) null else PackBackendFake.Program(it) }
        val builder = PlayerModelMeshBuilder(context)
        val uv = UnpackedUVArray(FloatArray(UnpackedUVArray.SIZE))
        for (path in listOf("body", "head.left_ear", "cape", "left_wing", "right_wing")) builder.addQuad(FloatArray(4 * Vec3f.LENGTH), uv, 0, Vec3f(0.0f, 0.0f, 1.0f), texture, path)
        val mesh = builder.bake()
        models.begin()
        fun add(kind: PackModels.PlayerPart, texture: Int, part: (Int) -> Boolean) = models.player(mesh, null, Mat4f(), texture, 0, RGBAColor(0xFF, 0xFF, 0xFF, 0xFF), OverlayTexture.NO_OVERLAY, kind, false, PlayerModel.BODY, part = part)
        val cape = SkinParts.CAPE.ordinal + 1
        val added = add(PackModels.PlayerPart.BODY, SKIN) { it != PlayerModelMeshBuilder.EARS && !PlayerModelMeshBuilder.cape(it) } &&
            add(PackModels.PlayerPart.EARS, SKIN) { it == PlayerModelMeshBuilder.EARS } &&
            add(PackModels.PlayerPart.CAPE, CAPE) { it == cape } &&
            add(PackModels.PlayerPart.WINGS, CAPE) { it == PlayerModelMeshBuilder.WINGS }
        if (added && models.flush()) return backend.drawn
        assertEquals(backend.drawn, emptyList<Any>()) // or it would be there twice
        assertEquals(backend.uploads, emptyList<Any>())
        assertEquals(backend.skipped.sumOf { it.second }, 5 * 4) // the client's own shader draws them now, after which the ids go on
        return null
    }

    fun `a player is drawn part by part`() {
        assertEquals(draw(), listOf("entity_translucent" to 1, "entity_solid" to 1, "entity_solid" to 1, "entity_armor_cutout_no_cull" to 2))
    }

    fun `nothing of a player is drawn if a later part can not be`() {
        assertNull(draw(missing = CAPE))
        assertNull(draw(broken = "entity_armor_cutout_no_cull"))
        assertNull(draw(broken = "entity_solid"))
    }

    private fun mesh(vararg textures: ShaderTexture): Mesh {
        val builder = PackItemVertices.Builder()
        for (texture in textures) builder.add(FloatArray(12), Vec3f.EMPTY, { 0.0f }, { 0.0f }, texture, -1, 0, null, reversed = false, model = false)
        return Mesh(DummyVertexBuffer(DummyRenderSystem(EntityRendererTestUtil.createContext()), PlayerModelMeshBuilder.PlayerMeshStruct)).apply { item = builder.build(null) }
    }

    fun `the first thing in the hand after the world has a buffer of its own`() {
        val context = EntityRendererTestUtil.createContext()
        val backend = Backend()
        var broken = false
        val models = PackModels(context, backend, context.packFrame(backend)) { if (broken) null else PackBackendFake.Program(it) }
        fun draw(hand: Boolean) = models.item(mesh(texture), Mat4f(), 0, blending = false, culled = false, order = null, hand = if (hand) Mat4f() else null)
        assertTrue(draw(hand = false))
        assertTrue(draw(hand = true))
        broken = true
        assertFalse(draw(hand = false))
        assertFalse(draw(hand = true))
        broken = false
        assertTrue(draw(hand = true))
        assertTrue(draw(hand = false))
        assertEquals(backend.uploads.map { it.first }, listOf(PackBatch.WORLD, PackBatch.HAND, PackBatch.HAND, PackBatch.WORLD))
        assertEquals(backend.skipped, listOf(Triple(PackBatch.WORLD, 4, 36), Triple(PackBatch.HAND, 4, 36)))
    }

    fun `the ids of an item follow its mesh over other kinds of quads`() {
        val context = EntityRendererTestUtil.createContext()
        val backend = Backend()
        val models = PackModels(context, backend, context.packFrame(backend)) { PackBackendFake.Program(it) }
        context.profile = context.environment.profiles.rendering
        val special = GlintTexture(texture, ItemGlint.SPECIAL)
        val item = mesh(texture, texture, special, texture)
        assertTrue(models.item(item, Mat4f(), 0, blending = false, culled = false, order = null))
        assertEquals(backend.uploads.single().second, listOf(Pair(2, 36), Pair(1, 44), Pair(1, 36)))
        // another order of the draws leaves the vertices where they are
        assertTrue(models.item(item, Mat4f(), 0, blending = false, culled = false, order = intArrayOf(3, 2, 1, 0)))
        assertEquals(backend.uploads.last(), backend.uploads.first())
        assertEquals(backend.drawn.takeLast(3).map { it.second }, listOf(1, 1, 2))
    }

    private companion object {
        const val SKIN = 1 shl 24
        const val CAPE = 2 shl 24
    }
}
