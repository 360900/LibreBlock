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

package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.shader.types.TextureShader
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.textures.atlas.AnimationSectionMeta
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.LoadedSprite
import org.libreblock.gui.rendering.textures.atlas.SpriteLoader
import org.libreblock.gui.rendering.textures.atlas.SpriteMetadata
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

internal class FailingTextureShader(context: RenderContext) : Shader(DummyNativeShader(context)), TextureShader {
    override var textures = context.textures
    var fail = false

    override fun use() {
        if (fail) {
            fail = false
            error("shader refresh failure")
        }
        super.use()
    }
}

@Test(groups = ["textures"])
class ReloadAnimationTest {
    private val id = minecraft("particle/probe")
    private val file = TextureAtlasRegistry.file(id)

    /** A [width] wide sprite, two frames high when [animated]. */
    private fun sprite(width: Int, animated: Boolean): LoadedSprite {
        val height = if (animated) width * 2 else width
        val meta = if (animated) AnimationSectionMeta() else null
        val animation = meta?.let { SpriteLoader.resolveAnimation(id, width, height, width, width, it) }
        return LoadedSprite(id, file, RGBA8Buffer(Vec2i(width, height)), width, width, SpriteMetadata(animation = meta), animation)
    }

    private fun manager(): DummyTextureManager {
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        context.profile = createProfiles().rendering
        return DummyTextureManager(context).also { context::textures.forceSet(it) }
    }

    private fun DummyTextureManager.select(sprite: LoadedSprite) {
        val atlas = BuiltTextureAtlas.buildFromLoaded(TextureAtlasType.ITEMS, listOf(SpriteLoader.createMissingSprite(), sprite), composite = false)
        atlases = TextureAtlasRegistry(mapOf(atlas.type to atlas))
    }

    fun `unloading a session keeps base animations a reload added or removed`() {
        for (animated in listOf(false, true)) with(manager()) {
            select(sprite(16, animated))
            val base = static.sprite(TextureAtlasType.ITEMS, id)
            static.load(null)
            static.upload(null)
            select(sprite(16, !animated))
            static.rebuild(0)
            static.unloadSession()
            assertEquals(static.animator.size, if (animated) 0 else 1)
            if (!animated) assertSame(base.animation!!.texture, base)
        }
    }

    fun `a failed reload registers no animation until the recovery reload`() {
        for (capacity in listOf(true, false)) with(manager()) {
            static.load(null)
            static.upload(null)
            select(sprite(16, true))
            val particle = static.sprite(TextureAtlasType.ITEMS, id)
            static.create(minecraft("textures/anchor.png"), loader = MemoryLoader { RGBA8Buffer(Vec2i(16)) })
            static.load(null)
            static.upload(null)
            val units = context.system.textureUnits
            val initial = units.used
            val shader = FailingTextureShader(context)
            static.use(shader)
            assertEquals(static.animator.size, 1)

            if (capacity) units.limit = initial else shader.fail = true
            select(sprite(32, true))
            assertThrows(IllegalStateException::class.java) { static.rebuild(0) }
            assertEquals(static.animator.size, 0, "capacity=$capacity")

            units.limit = initial + 1
            static.rebuild(0)
            assertEquals(static.animator.size, 1)
            assertSame(particle.animation!!.texture, particle)
            assertEquals(particle.size, Vec2i(32))
            static.unloadSession()
            assertEquals(static.animator.size, 0)
            assertEquals(units.used, initial - 1)
        }
    }
}
