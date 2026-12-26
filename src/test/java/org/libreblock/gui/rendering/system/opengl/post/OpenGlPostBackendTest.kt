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
 * This software is not affiliated with Mojang AB.
 */

package org.libreblock.gui.rendering.system.opengl.post

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.libreblock.assets.file.ResourcesAssetsUtil
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.post.PostEffects
import org.libreblock.gui.rendering.post.PostInput
import org.libreblock.gui.rendering.post.PostProgram
import org.libreblock.gui.rendering.post.UniformType
import org.libreblock.gui.rendering.post.UniformValue
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.opengl.texture.OffscreenGl
import org.lwjgl.opengl.GL31.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class OpenGlPostBackendTest {
    @Test
    fun `passes share a program until the last reference and keep distinct binding orders`() = OffscreenGl.use {
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        context::thread.forceSet(Thread.currentThread())
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(0))).apply {
            this += ResourcesAssetsUtil.create(PostEffects::class.java, canUnload = false).apply { load() }
        }
        val profiles = UnsafeUtil.UNSAFE.allocateInstance(SelectedProfiles::class.java) as SelectedProfiles
        context.environment = RenderEnvironment(profiles, assets, null)
        Rendering.runInContext(context) {
            val system = OpenGlRenderSystem(context, log = false)
            context::system.forceSet(system)
            val backend = OpenGlPostBackend(system)
            val pass = PostEffects.COMPOSITE
            val first = backend.compile(pass)
            val second = backend.compile(pass.copy(uniforms = mapOf("BlitConfig" to listOf(UniformValue(UniformType.VEC4, doubleArrayOf(0.0, 1.0, 0.0, 1.0))))))
            assertSame(first, second)
            val handle = first.handle()

            val reordered = backend.compile(pass.copy(
                inputs = listOf(PostInput.Target("Unused", pass.output)) + pass.inputs,
                uniforms = mapOf("UnusedConfig" to emptyList<UniformValue>()) + pass.uniforms,
            ))
            assertNotSame(first, reordered)
            val other = reordered.handle()
            assertEquals(0, glGetUniformi(handle, glGetUniformLocation(handle, "InSampler")))
            assertEquals(1, glGetUniformi(other, glGetUniformLocation(other, "InSampler")))
            assertEquals(blockBinding(handle) + 1, blockBinding(other))

            first.delete()
            assertTrue(glIsProgram(handle))
            val third = backend.compile(pass)
            assertSame(second, third)
            second.delete()
            assertTrue(glIsProgram(handle))
            third.delete()
            assertFalse(glIsProgram(handle))
            assertTrue(glIsProgram(other))
            reordered.delete()
            assertFalse(glIsProgram(other))
            val recompiled = backend.compile(pass)
            assertNotSame(first, recompiled)
            recompiled.delete()
            assertEquals(GL_NO_ERROR, glGetError())
        }
    }

    private fun PostProgram.handle() = javaClass.getDeclaredField("handle").apply { isAccessible = true }.getInt(this)

    private fun blockBinding(program: Int) = glGetActiveUniformBlocki(program, glGetUniformBlockIndex(program, "BlitConfig"), GL_UNIFORM_BLOCK_BINDING)
}
