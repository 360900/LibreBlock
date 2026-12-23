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

package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.Overlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture

/** Equippable camera overlays, including the carved pumpkin of its option. */
class EquippableOverlay(private val context: RenderContext) : Overlay {
    private val config = context.environment.profiles.rendering.overlay
    private val session = context.requireSession()
    private val player get() = session.player // a respawn replaces it
    private val pumpkinOverlay = session.registries.item[MinecraftBlocks.CARVED_PUMPKIN]?.let { ItemData.equippable(ItemStack(it))?.cameraOverlay }
    private val overlays = HashMap<ResourceLocation, SimpleOverlay>()
    private var framePaths: List<ResourceLocation> = emptyList()

    override fun init() {
        for (item in session.registries.item) {
            val equippable = item.defaults["minecraft:equippable"] as? Map<*, *> ?: continue
            val overlay = equippable["camera_overlay"] as? String ?: continue
            context.textures.static.create(ResourceLocation.of(overlay).texture())
        }
        context.queue += {
            // Session preparation loads and uploads the textures registered here itself.
            if (context.preparing == null) {
                context.textures.static.load(null)
                context.textures.static.upload(null)
            }
        }
    }

    private fun paths(): List<ResourceLocation> {
        if (!context.camera.view.view.renderOverlays || SpyglassOverlay.scoping(context, player)) return emptyList()
        val result = ArrayList<ResourceLocation>(1)
        for (slot in EquipmentSlots.VALUES) {
            val equippable = player.equipment[slot]?.let(ItemData::equippable) ?: continue
            if (equippable.slot != slot) continue
            val path = equippable.cameraOverlay ?: continue
            if (!config.pumpkin && path == pumpkinOverlay) continue
            result += path
        }
        return result
    }

    override fun update() {
        framePaths = paths()
    }

    override val render: Boolean get() = framePaths.isNotEmpty()

    override fun draw() {
        for (path in framePaths) {
            val overlay = overlays.getOrPut(path) { EquippedOverlay(path) }
            overlay.draw()
        }
    }

    override fun unload() {
        for (overlay in overlays.values) overlay.unload()
        overlays.clear()
    }

    private inner class EquippedOverlay(path: ResourceLocation) : SimpleOverlay(context) {
        override val render get() = true
        override val texture: Texture = context.textures.static.create(path.texture())
    }

    companion object : OverlayFactory<EquippableOverlay> {
        override fun build(context: RenderContext): EquippableOverlay {
            return EquippableOverlay(context)
        }
    }
}
