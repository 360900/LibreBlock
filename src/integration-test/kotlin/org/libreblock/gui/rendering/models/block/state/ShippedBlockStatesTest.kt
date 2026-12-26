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

package org.libreblock.gui.rendering.models.block.state

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The block states and models LibreBlock ships are read like those of a pack; none may be dropped. */
@Test(groups = ["models"])
class ShippedBlockStatesTest {
    private val assets get() = IntegratedAssets.OVERRIDE.apply { if (!loaded) load(null) }

    private fun json(path: ResourceLocation) = assets.getOrNull(path)!!.readJsonObject()

    private fun files() = assets.listAssets("blockstates/", ".json").sortedBy { it.path }

    fun `every shipped block state and its models load and cover all states`() {
        val context = EntityRendererTestUtil.createContext()
        context.textures.loadDefaultTextures()
        context.models.block::assets.forceSet(assets)
        val files = files()
        assertTrue(files.size >= 38, "only ${files.size} block states")
        val failed = ArrayList<String>()
        for (file in files) {
            val block = IT.REGISTRIES.block[minecraft(file.path.removePrefix("blockstates/").removeSuffix(".json"))]
            if (block == null) {
                failed += "$file has no block"
                continue
            }
            val model = try {
                DirectBlockModel.deserialize(context.models.block, block, json(file))
            } catch (error: Exception) {
                failed += "$file: $error"
                continue
            }
            block.states.filter { model.choose(it.properties) == null }.forEach { failed += "$file does not cover $it" }
        }
        for (path in files.flatMap { file -> json(file).variants().values.map { it["model"].toString() } }.toSet()) {
            val model = context.models.block.loadBlock(minecraft(path))
            if (model == null || model === BlockModel.MISSING || model.elements.isNullOrEmpty() || model.id == null) failed += "$path is not drawn"
        }
        assertEquals(failed, emptyList<String>())
    }

    /** Clockwise, like the text; an element turns counterclockwise. */
    fun `a standing sign turns by a sixteenth for each rotation`() {
        val signs = files().filter { it.path.endsWith("_sign.json") && !it.path.endsWith("_wall_sign.json") }
        assertEquals(signs.size, 11)
        val angles = signs.associate { file ->
            val variants = json(file).variants()
            file.path to (0 until 16).map { rotation ->
                val variant = variants.getValue("rotation=$rotation")
                (((variant["y"] as? Number)?.toFloat() ?: 0.0f) + HALF - elementAngle(minecraft("models/${variant["model"]}.json")) + FULL) % FULL
            }
        }
        val expected = (0 until 16).map { it * 22.5f }
        assertEquals(angles.filterValues { it != expected }, emptyMap<String, Any>())
    }

    private fun elementAngle(path: ResourceLocation): Float {
        val model = json(path)
        val elements = model["elements"] as? List<*> ?: return elementAngle(minecraft("models/${model["parent"]}.json"))
        return elements.map { (((it as Map<*, *>)["rotation"] as Map<*, *>)["angle"] as Number).toFloat() }.distinct().single()
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any>.variants() = this["variants"] as Map<String, Map<String, Any>>

    private companion object {
        const val HALF = 180.0f
        const val FULL = 360.0f
    }
}
