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

package org.libreblock.gui.rendering.skeletal.baked

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.skeletal.model.animations.SkeletalAnimation
import org.libreblock.gui.rendering.util.mesh.Mesh

data class BakedSkeletalModel(
    val mesh: Mesh,
    val transform: BakedSkeletalTransform,
    val transformCount: Int,
    val animations: Map<String, SkeletalAnimation>,
) {
    private var state = SkeletalModelStates.PREPARING


    fun load() {
        if (state != SkeletalModelStates.PREPARING) throw IllegalStateException("Can not load model!")
        mesh.load()
        state = SkeletalModelStates.LOADED
    }

    /** A model baked but never uploaded (its preparation stopped) drops its mesh data. */
    fun unload() {
        when (state) {
            SkeletalModelStates.LOADED -> mesh.unload()
            SkeletalModelStates.PREPARING -> mesh.drop()
            else -> throw IllegalStateException("Can not unload model!")
        }
        state = SkeletalModelStates.UNLOADED
    }


    fun createInstance(context: RenderContext): SkeletalInstance {
        val transforms = this.transform.instance()

        return SkeletalInstance(context, this, transforms)
    }
}
