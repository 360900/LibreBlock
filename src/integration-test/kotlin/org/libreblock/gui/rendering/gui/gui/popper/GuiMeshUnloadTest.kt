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

package org.libreblock.gui.rendering.gui.gui.popper

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.gui.GUIMeshElement
import org.libreblock.gui.rendering.gui.gui.dragged.Dragged
import org.libreblock.gui.rendering.gui.gui.dragged.DraggedGUIElement
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** Poppers and dragged elements unload their GUI mesh when they are dropped. */
@Test(groups = ["rendering"])
class GuiMeshUnloadTest {

    private fun withRenderer(test: (RenderContext, GUIRenderer) -> Unit) {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val client = Client(createProfiles())
        try {
            client.start(audio = false, assets = false)
            test(client.context, client.context.renderer[GUIRenderer]!!)
        } finally {
            client.stop()
        }
    }

    private fun GUIMeshElement<*>.load(): Mesh {
        prepareAsync()
        postPrepare()
        return mesh ?: throw AssertionError("No mesh baked")
    }

    private fun PopperManager.elements(): List<PopperGUIElement> = PopperManager::class.java.getDeclaredField("poppers").apply { isAccessible = true }.get(this).unsafeCast()

    @Test(timeOut = 10_000)
    fun `removed, dead and cleared poppers unload`() = withRenderer { context, renderer ->
        val meshes = mutableListOf<Mesh>()
        runOnRenderThread(context) {
            val poppers = List(4) { TextPopper(renderer, Vec2f(100.0f, 100.0f), TextComponent("tooltip $it")) }
            for (popper in poppers) renderer.popper += popper
            val elements = renderer.popper.elements().toList()
            meshes += elements.map { it.load() }

            renderer.popper -= poppers[0]
            poppers[1].hide()
            renderer.popper.drawAsync()
            assertEquals(renderer.popper.elements().size, 2)
            renderer.popper.clear()

            for (element in elements) assertNull(element.mesh)
        }
        runOnRenderThread(context) {}
        for (mesh in meshes) assertEquals(mesh.state, MeshStates.UNLOADED)
    }

    @Test(timeOut = 10_000)
    fun `replaced dragged element unloads`() = withRenderer { context, renderer ->
        lateinit var mesh: Mesh
        runOnRenderThread(context) {
            val first = DraggedGUIElement(TestDragged(renderer))
            renderer.dragged.element = first
            mesh = first.load()

            renderer.dragged.element = DraggedGUIElement(TestDragged(renderer))
            assertNull(first.mesh)
            renderer.dragged.element = null
        }
        runOnRenderThread(context) {}
        assertEquals(mesh.state, MeshStates.UNLOADED)
    }

    private class TestDragged(guiRenderer: GUIRenderer) : Dragged(guiRenderer) {
        private val color = ColorElement(guiRenderer, Vec2f(16.0f, 16.0f))

        init {
            size = Vec2f(16.0f, 16.0f)
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = color.render(offset, consumer, options)

        override fun forceSilentApply() = Unit
    }

    private fun runOnRenderThread(context: RenderContext, action: () -> Unit) {
        val latch = SimpleLatch(1)
        var error: Throwable? = null
        context.queue += {
            try {
                action()
            } catch (exception: Throwable) {
                error = exception
            } finally {
                latch.dec()
            }
        }
        latch.await()
        error?.let { throw it }
    }
}
