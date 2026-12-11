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

package org.libreblock.gui.rendering.system.base.texture.skin

import java.util.concurrent.CompletableFuture

/** A live player skin lookup: the default skin while pending, on failure, or when an unsigned skin is not accepted. */
class SkinLookup(
    private val fallback: PlayerSkin?,
    private val future: CompletableFuture<PlayerSkin?>,
    private val requireSecure: Boolean,
) {
    private val constant = if (future.isDone) resolve() else null

    private fun resolve(): PlayerSkin? {
        val skin = if (future.isCompletedExceptionally) null else future.getNow(null)
        if (skin == null || (requireSecure && !skin.secure)) return fallback
        return skin
    }

    fun get(): PlayerSkin? = constant ?: resolve()
}
