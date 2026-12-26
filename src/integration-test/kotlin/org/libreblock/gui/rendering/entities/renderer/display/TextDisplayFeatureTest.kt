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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** rendering/shaders-core 8 and Edge cases: opaque world text stays with the solid features, other text joins the improved transparency pass. */
@Test(groups = ["entities", "rendering"])
class TextDisplayFeatureTest {

    private fun renderer() = create().create(TextDisplayEntity).unsafeCast<TextDisplayRenderer>().apply { this.renderer.context.font = FontManager(DummyFontType) }

    private fun feature(flags: Int, background: Int, alpha: Int): TextDisplayFeature {
        val renderer = renderer()
        renderer.text.set(TextComponent("sign"), 200, flags, background, alpha)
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

    private fun mesh(feature: TextDisplayFeature) = MeshedFeature::class.java.getDeclaredMethod("getMesh").apply { isAccessible = true }(feature)

    /** Obfuscated glyphs are chosen again every time the text is prepared. */
    fun `obfuscated text is rebuilt every update`() {
        val text = renderer().text
        text.renderer.renderer.context.font.missingGlyph.unsafeCast<TextureGlyph>().texture.renderData = DummyTextureRenderData
        text.set(TextComponent("sign").obfuscate(), 200, 0, 0, 0xFF)
        text.update(0.0.seconds)
        val first = mesh(text)
        text.update(0.0.seconds)
        assertNotSame(mesh(text), first)
        text.set(TextComponent("sign"), 200, 0, 0, 0xFF)
        text.update(0.0.seconds)
        val plain = mesh(text)
        text.update(0.0.seconds)
        assertSame(mesh(text), plain)
    }

    fun `text with nothing to draw has no mesh`() {
        val text = renderer().text
        text.renderer.renderer.context.font.missingGlyph.unsafeCast<TextureGlyph>().texture.renderData = DummyTextureRenderData
        text.set(TextComponent("\n"), 200, 0, 0, 0xFF)
        text.update(0.0.seconds)
        assertNull(mesh(text))
        text.set(TextComponent("sign"), 200, 0, 0, 0xFF)
        text.update(0.0.seconds)
        assertNotNull(mesh(text))
        text.set(TextComponent(""), 200, 0, 0, 0xFF)
        text.update(0.0.seconds)
        assertNull(mesh(text))
        text.set(TextComponent("sign"), 200, 0, 0, 0xFF)
        text.update(0.0.seconds)
        assertNotNull(mesh(text))
    }

    /** An omitted text reads as the empty text, so the background and name still show. */
    fun `default text display shows the empty text`() {
        val renderer = renderer()
        val entity = renderer.entity
        entity.interpolation.tick(entity.age, 0, 0, entity::state)
        renderer.update(TimeSource.Monotonic.markNow(), 0.0.seconds)
        assertNotNull(renderer.state)
        assertTrue(renderer.text.enabled)
        assertTrue(renderer.showsName)
    }

    fun `depth-tested text ignores its distance`() {
        for (alpha in listOf(0xFF, 0x7F)) {
            val text = feature(0, 0, alpha)
            text.renderer.distance2 = 25.0
            assertEquals(text.distance2, 0.0)
        }
        assertEquals(feature(0, 0, 0xFF).priority, BillboardTextFeature.PRIORITY)
        assertEquals(feature(0, 0, 0x7F).priority, BillboardTextFeature.TEXT_PRIORITY)
    }

    fun `see-through text stays in the see-through layer`() {
        val text = feature(DisplayRenderLogic.SEE_THROUGH, 0, 0xFF)
        assertSame(text.layer, EntityLayer.SeeThrough)
        assertSame(text.layer.transparency, LayerTransparency.OPAQUE)
    }

    /** The text keeps its language until metadata of the text or of its look arrives, then takes the new one in the entity's next tick. */
    fun `a new language shows after metadata and a tick`() {
        val render = create()
        EntityDataLayout.load(render.session.registries)
        val entity = render.create(TextDisplayEntity).unsafeCast<TextDisplayRenderer>().entity
        val session = render.session
        fun language(text: String) {
            session.language = LanguageFile("test", Namespaces.MINECRAFT, mutableMapOf("display.test" to text))
        }
        language("first")
        entity.data[23] = ChatComponent.of(mapOf("translate" to "display.test"), session.languageView)
        entity.forceTick()
        assertEquals(entity.shownText.message, "first")

        language("second")
        entity.forceTick()
        assertEquals(entity.shownText.message, "first")
        entity.data[20] = 3.0f // width, not one of them
        entity.forceTick()
        assertEquals(entity.shownText.message, "first")

        for ((index, value) in listOf(11 to Vec3f(1.0f, 2.0f, 3.0f), 12 to Vec3f(2.0f), 15 to 1.toByte(), 16 to 0x00F000F0, 18 to 2.0f, 19 to 2.0f, 24 to 100, 25 to 1, 26 to 5.toByte(), 27 to 1.toByte())) {
            language("text $index")
            entity.data[index] = value
            assertNotEquals(entity.shownText.message, "text $index")
            entity.forceTick()
            assertEquals(entity.shownText.message, "text $index")
        }
    }
}
