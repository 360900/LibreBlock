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


package org.libreblock.gui.rendering

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignTextRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.item.ItemFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.model.human.PlayerModel
import org.libreblock.gui.rendering.entities.renderer.display.TextDisplayFeature
import org.libreblock.gui.rendering.entities.renderer.item.FallingBlockEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.NauseaOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.VignetteOverlay
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The item, text, moving block and extra ears pipelines cull back faces, the GUI does not; the extra ears draw alone, before the cape. */
@Test(groups = ["rendering"])
class PipelineCullingTest {

    fun `item pipelines cull`() {
        assertTrue(ItemFeature.settings(translucent = false, culled = true).faceCulling)
        assertFalse(ItemFeature.settings(translucent = false, culled = true).blending)
        assertTrue(ItemFeature.settings(translucent = true, culled = true).faceCulling)
        assertTrue(ItemFeature.settings(translucent = true, culled = true).blending)
        assertFalse(ItemFeature.settings(translucent = true, culled = false).faceCulling)
    }

    fun `text pipelines cull`() {
        assertTrue(BillboardTextFeature.settings(false).faceCulling)
        assertTrue(BillboardTextFeature.settings(false).depthMask)
        assertTrue(BillboardTextFeature.settings(true).faceCulling)
        assertFalse(BillboardTextFeature.settings(true).depthMask)
        assertFalse(BillboardTextFeature.settings(true).depthTest)
        for (settings in listOf(BillboardTextFeature.settings(true), TextDisplayFeature.settings(true))) {
            assertFalse(settings.depthTest)
            assertFalse(settings.depthMask)
            assertEquals(BlendingFunctions.ONE, settings.sourceAlpha)
            assertEquals(BlendingFunctions.ONE_MINUS_SOURCE_ALPHA, settings.destinationAlpha)
        }
        assertTrue(TextDisplayFeature.settings(false).faceCulling)
        assertTrue(TextDisplayFeature.settings(true).faceCulling)
        assertTrue(SignTextRenderer.OUTLINE.faceCulling)
        assertTrue(SignTextRenderer.TEXT.faceCulling)
        assertTrue(SignTextRenderer.TEXT.polygonOffset)
    }

    fun `gui does not cull and vignette culls`() {
        assertFalse(GUIRenderer.SETTINGS.faceCulling)
        assertFalse(GUIRenderer.SETTINGS.depthTest)
        assertTrue(TitleBackgroundRenderer.VIGNETTE.faceCulling)
        assertFalse(TitleBackgroundRenderer.VIGNETTE.depthTest)
    }

    fun `nausea and vignette overlays set their blend and omit depth`() {
        val context = EntityRendererTestUtil.createContext()
        val system = context.system as DummyRenderSystem
        NauseaOverlay(context).draw()
        var settings = system.settings
        assertFalse(settings.depthTest)
        assertTrue(settings.blending)
        assertEquals(BlendingFunctions.ONE, settings.sourceRGB)
        assertEquals(BlendingFunctions.ONE, settings.destinationRGB)
        assertEquals(BlendingFunctions.ONE, settings.sourceAlpha)
        assertEquals(BlendingFunctions.ONE, settings.destinationAlpha)
        VignetteOverlay(context).draw()
        settings = system.settings
        assertFalse(settings.depthTest)
        assertTrue(settings.blending)
        assertEquals(BlendingFunctions.ZERO, settings.sourceRGB)
        assertEquals(BlendingFunctions.ONE_MINUS_SOURCE_COLOR, settings.destinationRGB)
        assertEquals(BlendingFunctions.ZERO, settings.sourceAlpha)
        assertEquals(BlendingFunctions.ONE, settings.destinationAlpha)
    }

    fun `extra ears are solid`() {
        assertTrue(PlayerModel.EARS.faceCulling)
        assertFalse(PlayerModel.EARS.blending)
        assertTrue(PlayerModel.EARS.depthMask)
        assertSame(PlayerModel.ears(PlayerModel.BODY), PlayerModel.EARS)
    }

    fun `extra ears stay translucent on a ghost body`() {
        assertSame(PlayerModel.ears(PlayerModel.GHOST), PlayerModel.GHOST)
        assertTrue(PlayerModel.ears(PlayerModel.GHOST).blending)
    }

    fun `extra ears get their own element range before the cape`() {
        val builder = PlayerModelMeshBuilder(GuiRenderTestUtil.create().context)
        val texture = builder.context.textures.whiteTexture.texture
        val uv = UnpackedUVArray(FloatArray(UnpackedUVArray.SIZE))
        for (path in listOf("cape", "head.left_ear", "body", "left_wing", "head", "head.right_ear", "head.hat")) {
            builder.addQuad(FloatArray(4 * Vec3f.LENGTH), uv, 0, Vec3f(0.0f, 0.0f, 1.0f), texture, path)
        }
        val perQuad = if (builder.primitive == PrimitiveTypes.QUAD) 4 else 6
        val mesh = builder.bake()
        assertEquals(mesh.ears, 3 * perQuad)
        assertEquals(mesh.layers, 5 * perQuad)
        val data = (mesh.buffer as DummyVertexBuffer).data
        val floats = PlayerModelMeshBuilder.PlayerMeshStruct.floats
        val parts = (0 until data.size / (4 * floats)).map { quad -> data[quad * 4 * floats + floats - 1].toRawBits() ushr 19 and 0xFF }
        val ears = PlayerModelMeshBuilder.EARS
        val cape = SkinParts.CAPE.ordinal + 1
        assertEquals(parts, listOf(PlayerModelMeshBuilder.BASE, 0, SkinParts.HAT.ordinal + 1, ears, ears, cape, PlayerModelMeshBuilder.WINGS))
    }

    fun `falling block draws in the moving block pipeline`() {
        val renderer = EntityRendererTestUtil.create().create(FallingBlockEntity) as FallingBlockEntityRenderer
        assertTrue(renderer.block.moving)
        assertSame(renderer.block.layer, EntityLayer.Opaque)
        assertEquals(renderer.block.run, 0)
        assertTrue(renderer.block.settings.faceCulling)
    }

    fun `standalone block features stay translucent`() {
        val renderer = EntityRendererTestUtil.create().create(FallingBlockEntity) as FallingBlockEntityRenderer
        val block = BlockFeature(renderer, null)
        assertSame(block.layer, EntityLayer.TranslucentBlocks)
        assertEquals(block.run, 1)
        assertSame(block.settings, EntityLayer.TranslucentBlocks.settings)
    }
}
