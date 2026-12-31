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

package org.libreblock.gui.rendering.entities.feature.beam

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.shader.pack.PackBackendFake
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.shader.pack.PackBatch
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.model.PackModels
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["entity_renderer", "rendering"])
class BeamFeatureTest {
    fun `a beam drawn by the client's own shader leaves its vertices behind in the world batch`() {
        val entities = EntityRendererTestUtil.create()
        val context = entities.context
        val crystal = entities.create(EndCrystal)
        context.textures.static.create(BeamRegister.CRYSTAL).apply {
            this::loader.forceSet(DummyTextureLoader)
            load(context)
            renderData = DummyTextureRenderData
            state = TextureStates.LOADED
        }
        val beam = BeamFeature(crystal, BeamRegister.CRYSTAL, perFace = false)
        val normal = Vec3f(0.0f, 0.0f, 1.0f)
        beam.commit(List(4) { index -> BeamFeature.Vertex(Vec3f(index.toFloat(), 0.0f, 0.0f), index.toFloat(), 0.0f, normal, -1) }, LightLevel.MAX)
        beam.prepare()

        val backend = PackBackendFake().apply { batch = PackBatch.HAND }
        context.packModels = PackModels(context, backend, context.packFrame(backend)) { PackBackendFake.Program(it) }
        try {
            beam.draw()
            assertEquals(backend.skipped, listOf(Triple(PackBatch.WORLD, 4, PackShaderFamilies.ENTITY.stride)))
        } finally {
            context.packModels = null
            beam.unload()
        }
    }
}
