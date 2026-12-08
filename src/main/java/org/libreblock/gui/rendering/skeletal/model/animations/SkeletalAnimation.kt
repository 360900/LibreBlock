/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.skeletal.model.animations

import com.fasterxml.jackson.annotation.JsonValue
import de.bixilon.kutil.array.ArrayUtil.cast
import org.libreblock.gui.rendering.skeletal.baked.animation.keyframe.KeyframeAnimation
import org.libreblock.gui.rendering.skeletal.baked.animation.keyframe.KeyframeAnimator
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.model.animations.animators.SkeletalAnimator

class SkeletalAnimation(@JsonValue val animators: List<SkeletalAnimator>) {

    fun instance(name: String, instance: SkeletalInstance): KeyframeAnimation {
        val array: Array<KeyframeAnimator?> = arrayOfNulls(this.animators.size)

        for ((index, animator) in this.animators.withIndex()) {
            array[index] = animator.instance(instance)
        }
        return KeyframeAnimation(name, array.cast())
    }
}
