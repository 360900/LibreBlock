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

package org.libreblock.gui.rendering.font.types.dummy

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.font.renderer.code.AscentedCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.code.AscentedCodePointRenderer.Companion.DEFAULT_ASCENT
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader

class DummyCodePointRenderer(
    override val uvStart: Vec2f = Vec2f(0.1f, 0.2f),
    override val uvEnd: Vec2f = Vec2f(0.6f, 0.7f),
    override val advance: Float = 5.0f,
    override val ascent: Float = DEFAULT_ASCENT,
    override val height: Float = 8.0f,
) : AscentedCodePointRenderer {
    override val quadWidth: Float get() = advance
    override val texture = DummyTexture()
}
