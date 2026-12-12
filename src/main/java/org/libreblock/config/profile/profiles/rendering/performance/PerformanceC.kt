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

package org.libreblock.config.profile.profiles.rendering.performance

import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.profiles.rendering.RenderingProfile

class PerformanceC(profile: RenderingProfile) {

    /**
     * Limits the time per frame spent on releasing replaced and dropped chunk meshes from the gpu.
     * Uploads are never limited: every finished build is uploaded in its frame (world/client-chunks 6.6.4)
     */
    var limitChunkTransferTime by BooleanDelegate(profile, true)

    /**
     * Which dirty sections are rebuilt at once instead of being queued: 0 none, 1 player affected, 2 nearby
     */
    var chunkUpdatePriority by IntDelegate(profile, 0)

    /**
     * Skips sections hidden behind other sections when walking from the camera
     */
    var smartCulling by BooleanDelegate(profile, true)
}
