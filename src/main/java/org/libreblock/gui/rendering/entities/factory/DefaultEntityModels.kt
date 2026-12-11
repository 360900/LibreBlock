/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.factory

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.gui.rendering.entities.renderer.decoration.ItemFrameRenderer
import org.libreblock.gui.rendering.entities.renderer.item.FallingBlockEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.ItemEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.PrimedTNTEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.animal.CowRenderer
import org.libreblock.gui.rendering.entities.renderer.living.animal.PigRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object DefaultEntityModels : DefaultFactory<RegisteredEntityModelFactory<*>>(
    PlayerRenderer,
    PigRenderer, CowRenderer,
    PrimedTNTEntityRenderer, FallingBlockEntityRenderer, ItemEntityRenderer,
    ItemFrameRenderer, ItemFrameRenderer.GlowFactory,
) {

    fun load(loader: ModelLoader, latch: AbstractLatch?) {
        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loading entity models..." }

        for (type in loader.context.requireSession().registries.entityType) {
            val factory = this[type.identifier] ?: continue
            factory.register(loader)
            type.modelFactory = factory
        }
    }
}
