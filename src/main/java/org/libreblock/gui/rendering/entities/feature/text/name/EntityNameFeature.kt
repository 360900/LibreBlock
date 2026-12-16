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

package org.libreblock.gui.rendering.entities.feature.text.name

import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.npc.villager.Villager
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.NameTagLogic
import org.libreblock.gui.rendering.entities.feature.text.score.EntityScoreFeature
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer

class EntityNameFeature(renderer: EntityRenderer<*>) : BillboardTextFeature(renderer, null) {
    private var captured = false

    /** A pickup animation keeps both lines and the discrete flag it started with. */
    fun capture(text: ChatComponent?, discrete: Boolean, secondary: ChatComponent? = null) {
        captured = true
        this.text = text
        capturedDiscrete = discrete
        below?.let {
            it.text = secondary
            it.capturedDiscrete = discrete
        }
        offset = if (secondary == null) DEFAULT_OFFSET else NameTagLogic.STEP
    }

    /** Runs after the renderer's own update, which decides [EntityRenderer.showsName]. */
    fun extract() {
        if (captured) return
        if (enabled && renderer.showsName) return updateName()
        text = null
        (below as? EntityScoreFeature)?.extract(false)
    }

    override fun isVisible() = super.isVisible() && if (captured) !renderer.renderer.hudHidden else renderer.showsName

    private fun updateName() {
        val entity = renderer.entity
        val name = getEntityName()
        (below as? EntityScoreFeature)?.extract(name != null)
        text = when {
            name == null || !isInRenderDistance() -> null
            entity is PlayerEntity || entity is ItemFrame -> name
            else -> entity.decorate(name)
        }
    }

    private fun Entity.decorate(name: ChatComponent): ChatComponent {
        val formatting = team?.formatting
        val decorated = formatting?.decorate(name) ?: name
        val uuid = uuid ?: return decorated
        val root = TextComponent(color = formatting?.color?.rgba(), hoverEvent = EntityHoverEvent(uuid, type.identifier, name), insertion = uuid.toString())
        return BaseComponent(root, decorated)
    }

    private fun Entity.selectedName(): ChatComponent? {
        if (this is PlayerEntity) return additional.tabDisplayName
        customName?.let { return it }
        val language = session.language
        when (this) {
            is Villager -> {
                val job = villagerData?.profession?.identifier ?: minecraft("none")
                return language.forceTranslate(minecraft("entity.${job.namespace}.villager.${job.path}"))
            }
            is FallingBlockEntity -> {
                val block = blockState?.block ?: return null
                return language.forceTranslate(minecraft("entity.minecraft.falling_block_type"), data = arrayOf(language.forceTranslate(block.translationKey)))
            }
            is ItemEntity -> return ItemTooltipGenerator.baseName(stack ?: return null, ItemTooltipGenerator.TooltipContext(language, session.registries)) ?: ChatComponent.EMPTY
        }
        type.translationKey?.let { return language.forceTranslate(it) }
        val id = type.identifier
        return language.forceTranslate(minecraft("entity.${id.namespace}.${id.path.replace('/', '.')}"))
    }

    private fun ItemFrame.getName(): ChatComponent? {
        if (this@EntityNameFeature.renderer.renderer.hudHidden || !isTargeted()) return null
        return ItemTooltipGenerator.customName(item ?: return null, ItemTooltipGenerator.TooltipContext(session.language, session.registries))
    }

    /** The admission both lines share; each then applies its own distance limit. */
    private fun getEntityName(): ChatComponent? {
        val view = renderer.renderer
        val camera: Entity? = view.session.camera.entity
        if (camera == null || !view.profile.features.name.enabled) return null
        val entity = renderer.entity
        if (entity is ItemFrame) return entity.getName()
        if (entity is ArmorStand) return if (!view.hudHidden && entity.isNameVisible) entity.selectedName() else null
        if (!entity.isNameVisible && (entity.customName == null || !isTargeted())) return null
        if (entity is LivingEntity) {
            if (!livingAdmitted(entity, camera, view)) return null
        } else if (view.hudHidden) {
            return null
        }
        return entity.selectedName()
    }

    private fun livingAdmitted(entity: LivingEntity, camera: Entity, view: EntitiesRenderer): Boolean {
        val player = view.session.player
        val local = player.team
        val team = entity.team
        val dragon = entity is EnderDragon
        return EntityRenderLogic.showLivingNameTag(
            true,
            view.hudHidden,
            isCamera(entity, camera, view),
            entity.isVisibleTo(player),
            entity.attachment.passengers.isNotEmpty(),
            if (dragon) false else discrete,
            renderer.nameDistance2,
            entity === player,
            if (dragon) null else team?.visibility?.name,
            local != null,
            local != null && local.name == team?.name,
            team?.visibility?.invisibleTeam == true,
        )
    }

    /** The local player shows its own label only in a view that draws it and with the local profile option, never in its portrait. */
    private fun isCamera(entity: Entity, camera: Entity, view: EntitiesRenderer): Boolean {
        if (entity !== camera) return false
        if (entity !== view.session.player || renderer.portrait != null) return true
        return !view.context.camera.view.view.renderSelf || !view.profile.features.name.local
    }

    /** rendering/entity-models 7: below the name tag distance attribute of a living entity, 64 blocks for any other. */
    override fun isInRenderDistance(): Boolean {
        val distance = renderer.nameAttributes?.get(MinecraftAttributes.NAME_TAG_DISTANCE) ?: DISTANCE
        return NameTagLogic.within(renderer.nameDistance2, distance)
    }

    private fun isTargeted(): Boolean {
        if (renderer.display != null) return false
        val session = renderer.renderer.session
        val target = session.camera.target.target
        return target is EntityTarget && target.entity === renderer.entity && target.distance < session.player.attributes[MinecraftAttributes.ENTITY_INTERACTION_RANGE]
    }

    companion object {
        const val DISTANCE = 64.0
    }
}
