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

package org.libreblock.gui.rendering.system.base.texture.animator

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

class SpriteAnimator(val context: RenderContext) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val animations: MutableList<TextureAnimation> = ArrayList()
    private var enabled = true
    val size get() = animations.size

    fun init() {
        context.profile.animations::sprites.observe(this, true) { enabled = it }
    }

    fun add(animation: TextureAnimation) = synchronized(this) { animations += animation }

    fun remove(textures: Set<Texture>) = synchronized(this) { animations.removeAll { it.texture in textures } }

    /** One step for every animated sprite in a main-loop iteration with [ticks] client ticks due, while there is no level or it runs normally. */
    fun tick(ticks: Int) {
        val world = context.session?.world
        if (!steps(ticks, world?.loaded == true, world?.runsNormally != false) || !enabled) return
        var redrawn = 0
        val atlases = context.textures.atlases?.atlases?.values ?: emptyList()
        for (atlas in atlases) redrawn += atlas.stepAnimations()
        context.textures.gui?.takeIf { it !in atlases }?.let { redrawn += it.stepAnimations() }
        if (redrawn == 0) return
        val static = context.textures.static
        synchronized(this) {
            for (animation in animations) {
                if (!animation.sync()) continue
                if (animation.texture.uploaded) static.update(animation.texture)
            }
        }
    }

    companion object {
        fun steps(ticks: Int, loaded: Boolean, running: Boolean) = ticks > 0 && (!loaded || running)
    }
}
