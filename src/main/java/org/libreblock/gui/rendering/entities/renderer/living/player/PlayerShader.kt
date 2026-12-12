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

package org.libreblock.gui.rendering.entities.renderer.living.player

import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.entities.OverlayTexture
import org.libreblock.gui.rendering.glint.GlintShader
import org.libreblock.gui.rendering.shader.types.TintedShader
import org.libreblock.gui.rendering.skeletal.shader.BaseSkeletalShader
import org.libreblock.gui.rendering.system.base.buffer.uniform.FloatUniformBuffer
import org.libreblock.gui.rendering.system.base.shader.NativeShader

class PlayerShader(native: NativeShader, buffer: FloatUniformBuffer) : BaseSkeletalShader(native, buffer), TintedShader, GlintShader {
    var texture by uniform("uIndexLayer", 0x00, NativeShader::setUInt)
    var cape by uniform("uCapeLayer", 0x00, NativeShader::setUInt)
    override var tint by uniform("uTintColor", ChatColors.WHITE.rgb())
    var alpha by uniform("uTintAlpha", 1.0f)
    var overlay by uniform("uOverlay", OverlayTexture.color())
    var skinParts by uniform("uSkinParts", 0xFF, NativeShader::setUInt)

    /** The inline glint mode bits of [org.libreblock.gui.rendering.glint.ItemGlint] of the player-textured elytra. */
    var wingsGlint by uniform("uWingsGlint", 0, NativeShader::setUInt)
}
