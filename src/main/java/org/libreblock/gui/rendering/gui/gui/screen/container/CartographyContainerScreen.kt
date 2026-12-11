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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CartographyContainer
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.map.MapRecord
import org.libreblock.data.world.map.WorldMaps
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.map.GuiMapDrawer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.tags.MinecraftTagTypes
import kotlin.reflect.KClass

class CartographyContainerScreen(
    guiRenderer: GUIRenderer,
    container: CartographyContainer,
) : LabeledContainerScreen<CartographyContainer>(guiRenderer, container, guiRenderer.atlas[ATLAS]?.get("container")) {

    init {
        container.items::slots.observeMap(this) { forceApply() }
    }

    override fun forceRenderContainerScreen(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val session = context.requireSession()
        val mapStack = container.items[CartographyContainer.MAP_SLOT]
        val additionStack = container.items[CartographyContainer.ADDITION_SLOT]
        val isExtendable = mapStack != null && isExtendableMap(session, mapStack)
        val preview = computePreview(mapStack, additionStack, session.world.maps, isExtendable)

        renderPreview(offset, consumer, options, preview)
        super.forceRenderContainerScreen(offset, consumer, options)
    }

    private fun renderPreview(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, preview: PreviewState) {
        val textures = context.textures.static
        fun drawSprite(texture: Texture?, x: Float, y: Float, w: Float, h: Float) {
            if (texture == null) return
            consumer.addQuad(offset.x + x, offset.y + y, offset.x + x + w, offset.y + y + h, texture, 0.0f, 0.0f, 1.0f, 1.0f, ChatColors.WHITE, options)
        }
        fun drawMapAt(x: Float, y: Float, scale: Float) {
            val id = preview.mapId ?: return
            val record = preview.record ?: return
            GuiMapDrawer.draw(context, consumer, options, offset.x + x, offset.y + y, scale, id, record)
        }

        when (preview.mode) {
            PreviewMode.SCALING -> {
                drawSprite(textures[SPRITE_SCALED_MAP], 67f, 13f, 66f, 66f)
                drawMapAt(85f, 31f, 0.226f)
            }
            PreviewMode.DUPLICATING -> {
                drawSprite(textures[SPRITE_DUPLICATED_MAP], 83f, 13f, 50f, 66f)
                drawMapAt(86f, 16f, 0.34f)
                drawSprite(textures[SPRITE_DUPLICATED_MAP], 67f, 29f, 50f, 66f)
                drawMapAt(70f, 32f, 0.34f)
            }
            PreviewMode.LOCKING -> {
                drawSprite(textures[SPRITE_MAP], 67f, 13f, 66f, 66f)
                drawMapAt(71f, 17f, 0.45f)
                drawSprite(textures[SPRITE_LOCKED], 118f, 60f, 10f, 14f)
            }
            PreviewMode.PLAIN -> {
                drawSprite(textures[SPRITE_MAP], 67f, 13f, 66f, 66f)
                drawMapAt(71f, 17f, 0.45f)
            }
        }
        if (preview.showError) {
            drawSprite(textures[SPRITE_ERROR], 35f, 31f, 28f, 21f)
        }
    }

    enum class PreviewMode {
        PLAIN,
        SCALING,
        DUPLICATING,
        LOCKING,
    }

    data class PreviewState(
        val mode: PreviewMode,
        val showError: Boolean,
        val mapId: Int?,
        val record: MapRecord?,
    )

    companion object : ContainerGUIFactory<CartographyContainerScreen, CartographyContainer> {
        private val ATLAS = minecraft("container/cartography_table")
        private val SPRITE_MAP = minecraft("gui/sprites/container/cartography_table/map").texture()
        private val SPRITE_SCALED_MAP = minecraft("gui/sprites/container/cartography_table/scaled_map").texture()
        private val SPRITE_DUPLICATED_MAP = minecraft("gui/sprites/container/cartography_table/duplicated_map").texture()
        private val SPRITE_LOCKED = minecraft("gui/sprites/container/cartography_table/locked").texture()
        private val SPRITE_ERROR = minecraft("gui/sprites/container/cartography_table/error").texture()
        private val EXTENDABLE_MAPS = minecraft("extendable_maps")
        private val FILLED_MAP = minecraft("filled_map")

        override val clazz: KClass<CartographyContainer> = CartographyContainer::class

        override fun register(gui: GUIRenderer) {
            gui.atlas.load(ATLAS)
            val static = gui.context.textures.static
            static.create(SPRITE_MAP, mipmaps = false)
            static.create(SPRITE_SCALED_MAP, mipmaps = false)
            static.create(SPRITE_DUPLICATED_MAP, mipmaps = false)
            static.create(SPRITE_LOCKED, mipmaps = false)
            static.create(SPRITE_ERROR, mipmaps = false)
        }

        override fun build(gui: GUIRenderer, container: CartographyContainer): CartographyContainerScreen {
            return CartographyContainerScreen(gui, container)
        }

        fun isExtendableMap(session: org.libreblock.protocol.network.session.play.PlaySession, stack: ItemStack): Boolean {
            val tag = session.tags[MinecraftTagTypes.ITEM]?.get(EXTENDABLE_MAPS)
            if (tag != null) return stack.item in tag
            return stack.item.identifier == FILLED_MAP
        }

        fun computePreview(
            mapStack: ItemStack?,
            additionStack: ItemStack?,
            maps: WorldMaps,
            isExtendable: Boolean,
        ): PreviewState {
            val mapId = mapStack?.components?.mapId
            val record = mapId?.let { maps[it] }
            val addId = additionStack?.item?.identifier
            val isPaper = addId == CartographyContainer.PAPER
            val isMap = addId == CartographyContainer.EMPTY_MAP
            val isGlassPane = addId == CartographyContainer.GLASS_PANE

            val locked = record != null && record.locked
            val paperBlocked = record != null && isPaper && (!isExtendable || record.scale >= 4)
            val checkFailed = locked || paperBlocked

            val mode = when {
                isPaper && !checkFailed -> PreviewMode.SCALING
                isMap -> PreviewMode.DUPLICATING
                isGlassPane -> PreviewMode.LOCKING
                else -> PreviewMode.PLAIN
            }
            val showError = record != null && ((record.locked && (isPaper || isGlassPane)) || paperBlocked)
            return PreviewState(mode, showError, if (record != null) mapId else null, record)
        }
    }
}
