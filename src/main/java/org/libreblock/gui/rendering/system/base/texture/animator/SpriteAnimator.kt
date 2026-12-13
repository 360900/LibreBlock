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
import de.bixilon.kutil.time.TimeUtil
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.AnimationStepGate
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite

class SpriteAnimator(val context: RenderContext) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val animations: MutableList<TextureAnimation> = ArrayList()
    private val gate = AnimationStepGate()
    private var enabled = true
    private var previous = TimeUtil.NULL
    val size get() = animations.size

    fun init() {
        context.profile.animations::sprites.observe(this, true) { enabled = it }
    }

    fun truncate(size: Int) {
        synchronized(this) {
            while (animations.size > size) {
                animations.removeAt(animations.lastIndex)
            }
        }
    }

    /** Rule 35: one step for every animated sprite in a rendered frame with a client tick due, while the level runs game elements. */
    fun draw() {
        val now = now()
        val delta = if (previous == TimeUtil.NULL) 0L else (now - previous).inWholeNanoseconds
        previous = now
        val session = context.session
        if (!gate.onFrame(delta, session == null || session.world.runsNormally) || !enabled) return
        val static = context.textures.static
        synchronized(this) {
            for (animation in animations) {
                if (animation.step() && animation.texture.uploaded) static.update(animation.texture)
            }
        }
    }

    /** Puts [next] in the place of [previous], dropping the copy [next] was appended as */
    fun replace(previous: TextureAnimation, next: TextureAnimation) = synchronized(this) {
        val index = animations.indexOf(previous)
        if (index < 0) return@synchronized
        animations.remove(next)
        animations[index] = next
    }

    fun remove(animation: TextureAnimation) = synchronized(this) { animations.remove(animation) }

    fun create(texture: Texture, sprite: AtlasSprite, levels: Array<TextureBuffer>): TextureAnimation {
        val animation = TextureAnimation(texture, sprite, levels)
        synchronized(this) {
            this.animations += animation
        }
        return animation
    }
}
