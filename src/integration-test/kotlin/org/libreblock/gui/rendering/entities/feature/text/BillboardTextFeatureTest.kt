/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.empty.EmptyCodeRenderer
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entities", "rendering"])
class BillboardTextFeatureTest {

    private fun create(text: ChatComponent? = null): BillboardTextFeature {
        val renderer = EntityRendererTestUtil.create().create(Pig)
        return BillboardTextFeature(renderer, text)
    }

    fun `simple creation`() {
        val text = create(TextComponent("Text"))
        assertEquals(text.text?.message, "Text")
    }

    fun `an update that changes only the style draws the text again`() {
        val feature = create()
        val context = feature.renderer.renderer.context
        context.font = FontManager(Font(emptyList(), EmptyCodeRenderer(5.0f)))
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        fun text(vararg style: Pair<String, Any>) = ChatComponent.of(listOf("", mapOf("text" to "ab", "underlined" to true), mapOf("text" to "cd", "underlined" to true, *style)))
        fun redraws(text: ChatComponent): Boolean {
            feature.text = text
            val outdated = feature.solid.outdated(0xFF, 0)
            feature.solid.update(text, 0xFF, 0)
            assertFalse(feature.solid.outdated(0xFF, 0))
            return outdated
        }
        assertTrue(redraws(text()))
        assertFalse(redraws(text()))
        assertTrue(redraws(text("bold" to false)))
        assertFalse(redraws(text("bold" to false)))
        assertTrue(redraws(text("italic" to false)))
        assertTrue(redraws(text()))
    }

    // TODO: unload on change(text, offset)/disable, render distance, comparing, text rendering, matrix (position, camera rotation, offset, entity dimensions, centering of it)
}
