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

package org.libreblock.gui.rendering.models.loader

import de.bixilon.kutil.unsafe.UnsafeUtil
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.protocol.versions.Versions
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BlockLoaderTest {
    private val loader: BlockLoader

    init {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        val profiles = UnsafeUtil.UNSAFE.allocateInstance(SelectedProfiles::class.java) as SelectedProfiles
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(104)))
        context.environment = RenderEnvironment(profiles, assets, null)
        loader = ModelLoader(context).block
    }

    @Test
    fun `absent blockstate file uses the missing model for a solid block`() {
        val prototype = assertNotNull(loader.loadState(TestBlock("crafting_table")))
        assertNull(prototype.model.choose(emptyMap()))
    }

    @Test
    fun `absent blockstate file leaves non-model blocks invisible`() {
        for (id in listOf("air", "water", "barrier", "end_portal")) {
            assertNull(loader.loadState(TestBlock(id)), id)
        }
    }

    private class TestBlock(id: String) : Block(minecraft(id), BlockSettings(Versions.AUTOMATIC))
}
