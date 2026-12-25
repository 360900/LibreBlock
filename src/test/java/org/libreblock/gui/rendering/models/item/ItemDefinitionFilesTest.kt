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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.datafixer.DataFixer
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.protocol.versions.Versions
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

class ItemDefinitionFilesTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
            DataFixer.load()
        }
    }

    private class MemoryAssets(private val files: Map<String, String>) : AssetsManager {
        override val loaded = true
        override fun get(path: ResourceLocation): InputStream = getOrNull(path) ?: throw FileNotFoundException(path.toString())
        override fun getOrNull(path: ResourceLocation): InputStream? = files[path.toString()]?.toByteArray()?.let { ByteArrayInputStream(it) }
        override fun load(latch: AbstractLatch?) = Unit
        override fun unload() = Unit
        override fun getAssetsManager(path: ResourceLocation): AssetsManager? = if (path.toString() in files) this else null
        override fun listAssets(prefix: String, suffix: String) = files.keys.map { ResourceLocation.of(it) }.filterTo(linkedSetOf()) { it.path.startsWith(prefix) && it.path.endsWith(suffix) }
    }

    @Test
    fun `every items file is a definition, registered item or not`() {
        val models = ItemModels(UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext)
        models.load(MemoryAssets(mapOf(
            "mypack:items/ruby.json" to """{"model": {"type": "minecraft:empty"}, "swap_animation_scale": 3.0}""",
            "mypack:items/gems/opal.json" to """{"model": {"type": "minecraft:empty"}}""",
        )), Registries(false, Versions.AUTOMATIC))
        assertEquals(3.0f, models.definition(ResourceLocation("mypack", "ruby"))?.swapAnimationScale)
        assertEquals(ItemModelNode.Empty, models.definition(ResourceLocation("mypack", "gems/opal"))?.model)
    }
}
