/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.effects

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.registries.effects.properties.categories.CategorizedEffect
import org.libreblock.data.registries.effects.properties.categories.StatusEffectCategories
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureListener
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.textures.TextureUtil.texture

/** Status effect icons in the top right corner (spec ui/hud statements 42 to 44). */
class EffectsElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable, DynamicTextureListener {
    private val player = context.requireSession().player
    private val icons: MutableMap<ResourceLocation, DynamicTexture> = HashMap()

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun drawAsync() {
        cacheUpToDate = false
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val top = guiRenderer.gui.elementOrder.firstOrNull()
        if (top is LayoutedGUIElement<*> && (top.layout as? ContainerScreen<*>)?.hidesHudEffects() == true) return
        val effects = player.effects.values().sortedWith(compareBy(HudSpec.EFFECT_ORDER) { key(it) }).reversed().filter { it.showIcon }
        if (effects.isEmpty()) return
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val slots = HudSpec.effectSlots(canvas.width, false, effects.map { (it.type as? CategorizedEffect)?.category == StatusEffectCategories.BENEFICIAL })
        for ((effect, slot) in effects.zip(slots)) {
            canvas.sprite(if (effect.ambient) "hud/effect_background_ambient" else "hud/effect_background", slot.x, slot.y, 24, 24)
            val remaining = effect.remaining.ticks
            val alpha = if (!effect.ambient && !effect.infinite && remaining <= 200) HudSpec.effectIconAlpha(remaining) else 1.0f
            val icon = icon((effect.type as? Identified)?.identifier ?: continue)
            if (icon.state == DynamicTextureState.LOADED) canvas.texture(icon, slot.x + 3, slot.y + 3, ICON, ICON, ICON / RESOLUTION, ICON / RESOLUTION, HudCanvas.alpha((alpha * 255.0f).toInt()))
        }
    }

    private fun icon(effect: ResourceLocation) = icons.getOrPut(effect) {
        val texture = ResourceLocation(effect.namespace, "mob_effect/${effect.path}").texture()
        context.textures.dynamic.pushRaw("mob_effect:$effect") { context.environment.assets[texture].readAllBytes() }.apply { addListener(this@EffectsElement) }
    }

    override fun onDynamicTextureChange(texture: DynamicTexture): Boolean {
        cacheUpToDate = false
        return false
    }

    private fun key(effect: StatusEffectInstance) = HudSpec.EffectKey(effect.ambient, effect.infinite, if (effect.infinite) -1 else effect.remaining.ticks, (effect.type as? Colored)?.color?.rgb ?: 0)

    companion object : HUDBuilder<LayoutedGUIElement<EffectsElement>> {
        override val identifier = libreblock("effects")
        private const val ICON = 18
        private const val RESOLUTION = 64.0f

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<EffectsElement> {
            return LayoutedGUIElement(EffectsElement(guiRenderer))
        }
    }
}
