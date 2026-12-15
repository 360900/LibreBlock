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

package org.libreblock.gui.rendering.entities.renderer.display

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.testng.Assert.assertSame
import org.testng.annotations.Test

/** rendering/shaders-core 8 and Edge cases: opaque world text stays with the solid features, other text joins the improved transparency pass. */
@Test(groups = ["entities", "rendering"])
class TextDisplayFeatureTest {

    private fun feature(flags: Int, background: Int, alpha: Int): TextDisplayFeature {
        val renderer = create().create(TextDisplayEntity).unsafeCast<TextDisplayRenderer>()
        renderer.text.set(TextComponent("Sign"), 200, flags, background, alpha)
        return renderer.text
    }

    /** rendering/shaders-core 8.5 and Edge cases: opaque world text belongs to the solid text layer after block entities and solid crumbling, before the sky blit. */
    fun `opaque text on a transparent background is solid`() {
        val text = feature(0, 0, 0xFF)
        assertSame(text.layer, EntityLayer.OpaqueText)
        assertSame(text.layer.transparency, LayerTransparency.OPAQUE)
    }

    fun `opaque text on a background of alpha 0 with a colour is solid`() {
        assertSame(feature(0, 0x00FF0000, 0xFF).layer, EntityLayer.OpaqueText)
    }

    fun `text on a background joins the pass`() {
        val text = feature(0, 0x40000000, 0xFF)
        assertSame(text.layer, EntityLayer.Translucent)
        assertSame(text.layer.transparency, LayerTransparency.TRANSLUCENT)
    }

    fun `translucent text joins the pass`() {
        val text = feature(0, 0, 0xFE)
        assertSame(text.layer, EntityLayer.Translucent)
        assertSame(text.layer.transparency, LayerTransparency.TRANSLUCENT)
    }

    fun `see-through text stays in the see-through layer`() {
        val text = feature(DisplayRenderLogic.SEE_THROUGH, 0, 0xFF)
        assertSame(text.layer, EntityLayer.SeeThrough)
        assertSame(text.layer.transparency, LayerTransparency.OPAQUE)
    }
}
