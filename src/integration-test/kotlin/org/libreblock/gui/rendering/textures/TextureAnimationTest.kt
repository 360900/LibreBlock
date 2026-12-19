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

package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.system.base.texture.animator.TextureAnimation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.textures.atlas.AnimationSectionMeta
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.LoadedSprite
import org.libreblock.gui.rendering.textures.atlas.SpriteLoader
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.textures.atlas.SpriteMetadata
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["textures"])
class TextureAnimationTest {
    private val id = minecraft("block/test")

    /** A 2 by 6 sheet of three 2 by 2 cells with red 0, 100 and 200, shown for 10, 20 and 40 steps. */
    private fun create(interpolate: Boolean = true): Pair<TextureAnimation, Array<TextureBuffer>> {
        val sheet = RGBA8Buffer(Vec2i(2, 6))
        for (y in 0 until 6) for (x in 0 until 2) sheet.setRGBA(x, y, (y / 2) * 100, 0, 0, 255)
        val meta = AnimationSectionMeta(frames = listOf(AnimationSectionMeta.RawFrame(0, 10), AnimationSectionMeta.RawFrame(1, 20), AnimationSectionMeta.RawFrame(2, 40)), interpolate = interpolate)
        val animation = SpriteLoader.resolveAnimation(id, 2, 6, 2, 2, meta)
        val loaded = LoadedSprite(id, minecraft("textures/block/test.png"), sheet, 2, 2, SpriteMetadata(animation = meta), animation)
        val atlas = BuiltTextureAtlas.buildFromLoaded(TextureAtlasType.ITEMS, listOf(SpriteLoader.createMissingSprite(), loaded), composite = false)
        val levels = arrayOf<TextureBuffer>(RGBA8Buffer(Vec2i(2, 2)), RGBA8Buffer(Vec2i(1, 1)))
        return TextureAnimation(Texture(DummyTextureLoader), atlas[id], levels) to levels
    }

    private fun TextureAnimation.advance(): Boolean {
        state.step()
        return sync()
    }

    private fun TextureAnimation.steps(count: Int) = (0 until count).count { advance() }

    fun `first frame is drawn on creation`() {
        val (animation, levels) = create()
        assertEquals(animation.state.currentCell, 0)
        assertEquals(levels[0].getR(1, 1), 0)
        assertEquals(levels[0].getA(1, 1), 255)
        assertEquals(levels[1].getA(0, 0), 255)
    }

    fun `half of the first entry`() {
        val (animation, levels) = create()
        animation.steps(5)
        assertEquals(animation.state.currentCell, 0)
        assertEquals(animation.state.interpolationFactor, 0.5f)
        assertEquals(levels[0].getR(0, 0), 50)
    }

    fun `entry advances after its time`() {
        val (animation, levels) = create()
        animation.steps(10)
        assertEquals(animation.state.currentCell, 1)
        assertEquals(animation.state.interpolationFactor, 0.0f)
        assertEquals(levels[0].getR(0, 0), 100)
    }

    fun `wraps after the last entry`() {
        val (animation, levels) = create()
        animation.steps(70)
        assertEquals(animation.state.currentCell, 0)
        assertEquals(levels[0].getR(0, 0), 0)
        animation.steps(50)
        assertEquals(animation.state.currentCell, 2)
        assertEquals(animation.state.interpolationFactor, 0.5f)
        assertEquals(levels[0].getR(0, 0), 100)
    }

    fun `non interpolating sprite redraws only on cell change`() {
        val (animation, _) = create(interpolate = false)
        assertEquals(animation.steps(9), 0)
        assertTrue(animation.advance())
        assertFalse(animation.advance())
        assertEquals(animation.steps(59), 2)
    }

    fun `unrequested atlas animations step once on a frame with due ticks`() {
        val sheet = RGBA8Buffer(Vec2i(1, 2)).apply {
            setRGBA(0, 0, 0, 0, 0, 255)
            setRGBA(0, 1, 255, 0, 0, 255)
        }
        val meta = AnimationSectionMeta(frames = listOf(AnimationSectionMeta.RawFrame(0, 1), AnimationSectionMeta.RawFrame(1, 1)))
        val animation = SpriteLoader.resolveAnimation(id, 1, 2, 1, 1, meta)
        val loaded = LoadedSprite(id, minecraft("textures/block/test.png"), sheet, 1, 1, SpriteMetadata(animation = meta), animation)
        val atlas = BuiltTextureAtlas.buildFromLoaded(TextureAtlasType.ITEMS, listOf(SpriteLoader.createMissingSprite(), loaded), composite = false)
        val context = EntityRendererTestUtil.createContext()
        context.textures.atlases = TextureAtlasRegistry(mapOf(TextureAtlasType.ITEMS to atlas))
        val animator = context.textures.static.animator
        animator.tick(0)
        assertEquals(atlas[id]!!.animationState!!.entryIndex, 0)
        animator.tick(3)
        assertEquals(atlas[id]!!.animationState!!.entryIndex, 1)
    }

    fun `copied atlas sprite shares its animation state`() {
        val (animation, _) = create()
        assertSame(animation.sprite.animationState, animation.sprite.copy().animationState)
    }
}
