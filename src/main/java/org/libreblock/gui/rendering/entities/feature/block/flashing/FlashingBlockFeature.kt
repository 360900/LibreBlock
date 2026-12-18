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

package org.libreblock.gui.rendering.entities.feature.block.flashing

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.entities.feature.block.BlockFeature
import org.libreblock.gui.rendering.entities.feature.block.BlockShader
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.util.mesh.Mesh


open class FlashingBlockFeature(
    renderer: EntityRenderer<*>,
    state: BlockState?,
    scale: Vec3f = DEFAULT_SCALE,
    var flashColor: RGBColor = ChatColors.WHITE.rgb(),
) : BlockFeature(renderer, state, scale) {
    var flash = 0.0f

    /** Draws the block with the entity overlay texel of [packed] (OverlayTexture): its colour, mixed in by one minus its alpha. */
    fun overlay(packed: Int) {
        val texel = OverlayTexture.sample(BlockStateForms.overlay(state, packed))
        flashColor = RGBColor((texel ushr 16) and 0xFF, (texel ushr 8) and 0xFF, texel and 0xFF)
        flash = 1.0f - (texel ushr 24) / 255.0f
    }

    override fun draw(mesh: Mesh, shader: BlockShader) {
        if (state?.let { BlockStateForms.skull(it) } == true) return super.draw(mesh, renderer.renderer.features.block.shader)
        val shader = renderer.renderer.features.block.flashing
        shader.use()
        shader.flashColor = flashColor
        shader.flashProgress = flash
        super.draw(mesh, shader)
    }
}
