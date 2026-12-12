/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.gui.rendering.gui.gui.screen.container.recipe

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.recipes.book.RecipeToast
import org.libreblock.recipes.book.SlotDisplayResolver

/** The recipe toast (ui/recipe-book rule 31), drawn after screens in the toast slots of ui/screens statements 65 and 66. */
class RecipeToastLayer(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement {
    override val layoutOffset: Vec2f get() = Vec2f.EMPTY
    private var toast: Shown? = null
    private var resolver: SlotDisplayResolver? = null

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    private fun drain() {
        val session = context.session ?: return
        val player = (session.player as LocalPlayerEntity?) ?: return
        val queue = player.recipeBook.toasts
        if (queue.isEmpty()) return
        val resolver = resolver?.takeIf { it.session === session } ?: SlotDisplayResolver(session).also { resolver = it }
        while (true) {
            val entry = queue.poll() ?: break
            val station = resolver.first(entry.display.craftingStation)
            val result = resolver.first(entry.display.result)
            val toast = this.toast
            if (toast == null) this.toast = Shown(RecipeToast(station, result)) else toast.toast.add(station, result)
        }
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        drain()
        val shown = toast ?: return
        val now = System.currentTimeMillis()
        val multiplier = guiRenderer.environment.profiles.gui.hud.notificationDisplayTime.toDouble()
        if (shown.update(now, multiplier)) {
            toast = null
            return
        }
        if (!ToastSpec.drawn(guiRenderer.hud?.enabled != false)) return
        val canvas = RecipeBookCanvas(guiRenderer, offset, consumer, options)
        val x = (size.x - WIDTH * shown.portion(now)).toInt()
        val y = 0
        canvas.sprite("toast/recipe", x, y, WIDTH, 32)
        val language = context.session?.language
        canvas.text(language?.forceTranslate(TITLE) ?: return, x + 30, y + 7, 0xFF500050.toInt(), false)
        canvas.text(language.forceTranslate(DESCRIPTION), x + 30, y + 18, 0xFF000000.toInt(), false)
        val (station, result) = shown.toast.pair(shown.visible(now), multiplier)
        canvas.item(station, x + 3 * 0.6f, y + 3 * 0.6f, 0.6f)
        canvas.item(result, x + 8, y + 8)
    }

    override fun tick() {
        if (toast != null || (context.session?.player as LocalPlayerEntity?)?.recipeBook?.toasts?.isNotEmpty() == true) cacheUpToDate = false
    }

    /** Slide and visibility of a shown toast (ui/screens statement 66), in real milliseconds. */
    private inner class Shown(val toast: RecipeToast) {
        private var start = -1L
        private var visibleStart = 0L
        private var showing = true

        fun portion(now: Long): Float {
            val progress = ((now - start) / 600.0f).coerceIn(0.0f, 1.0f)
            return if (showing) progress * progress else 1.0f - progress * progress
        }

        fun visible(now: Long) = now - visibleStart

        /** True when finished. */
        fun update(now: Long, multiplier: Double): Boolean {
            if (start < 0) {
                start = now
                visibleStart = now
                sound(IN)
            }
            if (showing && now - start < 600) visibleStart = now
            val wanted = toast.update(visible(now), multiplier)
            if (wanted != showing) {
                start = now - ((1.0f - portion(now)) * 600).toLong()
                showing = wanted
                sound(if (wanted) IN else OUT)
            }
            return !showing && now - start >= 600
        }

        private fun sound(sound: ResourceLocation) {
            context.session?.world?.audio?.play2D(sound)
        }
    }

    companion object {
        const val WIDTH = 160
        private val TITLE = minecraft("recipe.toast.title")
        private val DESCRIPTION = minecraft("recipe.toast.description")
        private val IN = minecraft("ui.toast.in")
        private val OUT = minecraft("ui.toast.out")
    }

    /** Draws the layer after screens. */
    class Manager(val guiRenderer: GUIRenderer) : AsyncDrawable, Drawable {
        private val element = LayoutedGUIElement(RecipeToastLayer(guiRenderer))

        override fun drawAsync() {
            element.element.tick()
            element.prepareAsync()
        }

        override fun draw() {
            element.postPrepare()
            guiRenderer.setup()
            element.mesh?.draw()
        }

        fun unload() = element.unload()
    }
}
