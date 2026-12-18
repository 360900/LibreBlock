/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.StonecutterMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.StonecutterScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.abs

/** Scroll lists clip their content to the list area (spec inventory/containers, Scroll lists). */
@Test(groups = ["container"])
class ContainerListClipTest {
    private companion object {
        const val E = 0.001f
    }

    @Test
    fun `clipped container canvas cuts drawing to the list rectangle`() {
        val gui = GuiRenderTestUtil.create(Vec2f(427.0f, 240.0f))
        val cache = GuiMeshCache(gui.context, gui.halfSize)
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, cache, null))
        canvas.clipped(10, 20, 30, 40).hud.fill(0, 0, 100, 100, 0xFFFFFFFF.toInt())
        val data = cache.data.toArray()
        val stride = GuiMeshBuilder.GUIMeshStruct.floats
        val vertices = (data.indices step stride).map { Vec2f((data[it] + 1.0f) * gui.halfSize.x, (1.0f - data[it + 1]) * gui.halfSize.y) }
        assertTrue(vertices.isNotEmpty())
        assertTrue(vertices.all { it.x in 10.0f - E..40.0f + E && it.y in 20.0f - E..60.0f + E }, vertices.toString())
        assertTrue(vertices.any { abs(it.x - 10.0f) < E && abs(it.y - 20.0f) < E })
        assertTrue(vertices.any { abs(it.x - 40.0f) < E && abs(it.y - 60.0f) < E })
    }

    @Test
    fun `nested clips intersect inside a list area`() {
        val gui = GuiRenderTestUtil.create(Vec2f(427.0f, 240.0f))
        val cache = GuiMeshCache(gui.context, gui.halfSize)
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, cache, null))
        val list = canvas.clipped(10, 20, 30, 40)
        list.clipped(25, 30, 50, 50).hud.fill(0, 0, 100, 100, 0xFFFFFFFF.toInt())
        val data = cache.data.toArray()
        val stride = GuiMeshBuilder.GUIMeshStruct.floats
        val vertices = (data.indices step stride).map { Vec2f((data[it] + 1.0f) * gui.halfSize.x, (1.0f - data[it + 1]) * gui.halfSize.y) }
        assertTrue(vertices.isNotEmpty())
        assertTrue(vertices.all { it.x in 25.0f - E..40.0f + E && it.y in 30.0f - E..60.0f + E }, vertices.toString())
        assertEquals(vertices.size, 4)
    }

    @Test
    fun `stonecutter recipe items are clipped to the list rectangle`() {
        val session = createSession()
        val result = session.registries.item[minecraft("diamond")]!!
        var rendered = 0
        result.model = object : ItemRender {
            override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
                rendered++
                consumer.addQuad(Vec2f(-1000.0f, -1000.0f), Vec2f(1000.0f, 1000.0f), RGBAColor(255, 255, 255), options)
            }

            override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Unit
        }
        val stone = session.registries.item[minecraft("stone")]!!
        val stoneId = session.registries.item.getId(stone)
        val resultId = session.registries.item.getId(result)
        session.player.items.recipes.stonecutter = List(4) {
            RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(stoneId)), ItemSlotDisplay(resultId))
        }
        val gui = GuiRenderTestUtil.create(session)
        val menu = StonecutterMenu(session, ContainerTestUtil.menuType("stonecutter"), null, 5)
        session.player.items.containers[5] = menu
        menu.setItem(0, ItemStack(stone))
        val screen = StonecutterScreen(gui, menu).apply { onOpen() }
        val cache = GuiMeshCache(gui.context, gui.halfSize)
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, cache, null))
        val drawBackground = StonecutterScreen::class.java.getDeclaredMethod("drawBackground", ContainerSprites.Canvas::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        drawBackground.isAccessible = true
        drawBackground.invoke(screen, canvas, 0, 0)

        assertTrue(rendered > 0)
        val data = cache.data.toArray()
        val stride = GuiMeshBuilder.GUIMeshStruct.floats
        val vertices = (data.indices step stride).map { Vec2f((data[it] + 1.0f) * gui.halfSize.x, (1.0f - data[it + 1]) * gui.halfSize.y) }
        val x0 = screen.left + 52.0f
        val y0 = screen.top + 15.0f
        val x1 = screen.left + 116.0f
        val y1 = screen.top + 69.0f
        assertTrue(vertices.isNotEmpty())
        assertTrue(vertices.all { it.x in x0 - E..x1 + E && it.y in y0 - E..y1 + E }, "item drawn outside the stonecutter list: $vertices")
        assertTrue(vertices.any { abs(it.x - x0) < E && abs(it.y - y0) < E })
        assertTrue(vertices.any { abs(it.x - x1) < E && abs(it.y - y1) < E })
    }
}
