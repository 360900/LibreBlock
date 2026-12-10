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

package org.libreblock.gui.rendering.gui.hud.elements.bossbar

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.array.ArrayUtil.cast
import org.libreblock.data.bossbar.Bossbar
import org.libreblock.data.bossbar.BossbarColors
import org.libreblock.data.bossbar.BossbarNotches
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments.Companion.getOffset
import org.libreblock.gui.rendering.gui.elements.Pollable
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

class BossbarElement(
    guiRenderer: GUIRenderer,
    val bossbar: Bossbar,
    val atlas: BossbarAtlas?,
) : Element(guiRenderer), Pollable {
    private var color: BossbarColors = bossbar.color
    private var notches: BossbarNotches = bossbar.notches
    private val smoothing = HudSpec.BossLerp()
    private var value: Float = bossbar.progress

    private val titleElement = TextElement(guiRenderer, text = bossbar.title, background = null, parent = this)
    private lateinit var progress: BossbarProgressElement

    init {
        forceSilentApply()
        setStyle()
        smoothing.reset(bossbar.progress)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val size = size
        val titleSize = titleElement.size
        titleElement.render(offset + Vec2f(HorizontalAlignments.CENTER.getOffset(size.x, titleSize.x), 0f), consumer, options)
        progress.render(offset + Vec2f(HorizontalAlignments.CENTER.getOffset(size.x, progress.size.x), titleSize.y), consumer, options)
    }

    override fun poll(): Boolean {
        var changes = 0

        val title = bossbar.title
        if (titleElement.chatComponent != title) {
            titleElement.text = title
            changes++
        }

        val changesBeforeStyle = changes
        val color = bossbar.color
        if (this.color != color) {
            this.color = color
            changes++
        }

        val notches = bossbar.notches
        if (this.notches != notches) {
            this.notches = notches
            changes++
        }

        if (changes < changesBeforeStyle) {
            setStyle()
        }

        val value = bossbar.progress
        if (this.value != value) {
            this.value = value
            smoothing.set(value, System.currentTimeMillis())
            changes++
        }
        val shown = smoothing.value(System.currentTimeMillis())
        if (progress.progress != shown) {
            progress.progress = shown
            changes++
        }

        return changes > 0
    }

    private fun setStyle() {
        // ToDo: Cache progress
        val notches = if (notches == BossbarNotches.NO_NOTCHES) null else atlas?.get(notches)
        progress = BossbarProgressElement(guiRenderer, atlas?.get(color)!!.cast(), notches?.cast(), 0.0f)
    }

    override fun forceSilentApply() {
        val size = MVec2f(BAR_SIZE)
        size.x = maxOf(size.x, titleElement.size.x)
        size.y += titleElement.size.y
        _size = size.unsafe

        cacheUpToDate = false
    }

    override fun onChildChange(child: Element) = Unit


    companion object {
        private val BAR_SIZE = Vec2i(182, 5)
    }
}
