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

package org.libreblock.gui.rendering.entities.feature.hitbox

import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.register.FeatureRegister
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.input.key.DebugKeyBindings.debugFeedback
import org.libreblock.gui.rendering.shader.generic.LineShader

class HitboxManager(private val renderer: EntitiesRenderer) : FeatureRegister, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    val profile = renderer.profile.features.hitbox
    val shader = renderer.context.system.shader.create(libreblock("generic/line"), ::LineShader)

    val enabled get() = profile.enabled && renderer.context.debug.isEnabled(DebugEntries.ENTITY_HITBOXES)


    override fun init() {
        registerKeybinding()
    }

    override fun postInit() {
        shader.load()
    }

    private fun registerKeybinding() {
        renderer.context.input.bindings.register(TOGGLE, KeyBinding(
            KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3),
            KeyActions.PRESS to setOf(KeyCodes.KEY_B),
        ), debugAction = { !renderer.context.reducedDebugInfo }) {
            if (renderer.context.debugShortcuts?.crashSuppressing() == true) return@register
            if (renderer.context.reducedDebugInfo) return@register
            renderer.session.debugFeedback(if (renderer.context.debug.toggle(DebugEntries.ENTITY_HITBOXES)) "debug.show_hitboxes.on" else "debug.show_hitboxes.off")
        }
    }

    companion object {
        val TOGGLE = libreblock("toggle_hitboxes")
    }
}
