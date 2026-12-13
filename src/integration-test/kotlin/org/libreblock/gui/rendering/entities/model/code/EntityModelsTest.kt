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

import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The model loader belongs to the render context and outlives sessions: every session's load registers the code entity models again. */
@Test(groups = ["skeletal"])
class EntityModelsTest {
    private val name = libreblock("entity_model/test/chest")

    private fun createLoader(): ModelLoader {
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(SessionTestUtil.createSession())
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        return ModelLoader(context)
    }

    private fun ModelLoader.session() {
        EntityModels.register(this, name, BlockEntityModels.CHEST_SINGLE)
        EntityModels.register(this, name, BlockEntityModels.CHEST_SINGLE)
        assertTrue(name in skeletal)
        skeletal.load(SimpleLatch(0))
        assertTrue(name in skeletal)
        skeletal.cleanup()
        unload()
    }

    fun `each session registers the models again`() {
        val loader = createLoader()
        loader.session()
        loader.session()
    }
}
