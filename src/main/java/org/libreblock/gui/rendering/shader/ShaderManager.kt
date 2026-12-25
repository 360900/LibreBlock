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

package org.libreblock.gui.rendering.shader

import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextShader
import org.libreblock.gui.rendering.shader.generic.ColorShader
import org.libreblock.gui.rendering.shader.generic.Generic2dTextureShader
import org.libreblock.gui.rendering.shader.generic.GenericTextureShader

class ShaderManager(
    val context: RenderContext,
) {
    val genericColorShader = context.system.shader.create(libreblock("generic/color")) { ColorShader(it) }
    val genericTextureShader = context.system.shader.create(libreblock("generic/texture")) { GenericTextureShader(it) }
    val genericTexture2dShader = context.system.shader.create(libreblock("generic/texture_2d")) { Generic2dTextureShader(it) }

    private var billboardText: BillboardTextShader? = null
    private var billboardTextLoaded = false

    /** Session billboard text shader of the debug labels and game test markers, also without entities. */
    val billboardTextShader: BillboardTextShader
        get() = createBillboardText().also {
            if (billboardTextLoaded) return@also
            it.load()
            billboardTextLoaded = true
        }

    private fun createBillboardText() = billboardText ?: context.system.shader.create(libreblock("entities/features/text"), ::BillboardTextShader).also { billboardText = it }

    /** Creates the [billboardTextShader] of a joining session, so it compiles together with those of the renderers */
    fun preparePlay() {
        createBillboardText()
    }

    /** Unloads the session's [billboardTextShader], so the next session loads its own with its own camera's fog. */
    fun unloadPlay() {
        val shader = billboardText ?: return
        billboardText = null
        if (billboardTextLoaded) shader.unload() else context.system.shader.forget(shader.native)
        billboardTextLoaded = false
    }

    fun postInit() {
        genericColorShader.load()
        genericTextureShader.load()
        genericTexture2dShader.load()
    }
}
