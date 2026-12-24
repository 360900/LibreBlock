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

package org.libreblock.gui.rendering.entities.model.code

/** Sine and cosine of the model animations: both read 0 for not-a-number, so a limb with a broken swing position hangs still. */
fun sin(value: Float) = if (value.isNaN()) 0.0f else kotlin.math.sin(value)

/** See [sin]. */
fun cos(value: Float) = if (value.isNaN()) 0.0f else kotlin.math.cos(value)
