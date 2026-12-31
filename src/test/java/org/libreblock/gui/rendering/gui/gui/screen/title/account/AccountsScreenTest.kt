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

package org.libreblock.gui.rendering.gui.gui.screen.title.account

import de.bixilon.kmath.vec.vec2.f.UnsafeVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Test
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.entity.EntityProfile
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.widgets.WidgetInputTracker
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureManager
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccountsScreenTest {
    private fun field(target: Any, name: String): java.lang.reflect.Field {
        var type: Class<*>? = target.javaClass
        while (type != null) {
            try {
                return type.getDeclaredField(name).apply { isAccessible = true }
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        error("No field $name on ${target.javaClass.name}")
    }

    private fun <T> set(target: Any, name: String, value: T) = field(target, name).set(target, value)

    private fun gui(profile: AccountProfile): GUIRenderer {
        val environment = RenderEnvironment(
            SelectedProfiles(
                eros = ErosProfile(),
                account = profile,
                particle = ParticleProfile(),
                audio = AudioProfile(),
                entity = EntityProfile(),
                resources = ResourcesProfile(),
                rendering = RenderingProfile(),
                block = BlockProfile(),
                session = SessionProfile(),
                gui = GUIProfile(),
                controls = ControlsProfile(),
                other = OtherProfile(),
            ),
            SessionAssetsManager(AssetsManagerProperties(PackProperties(0))),
            null,
        )
        val context = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext
        set(context, "_environment", environment)
        set(context, "font", FontManager())
        set(context, "fontRevision", 0)
        val white = UnsafeUtil.UNSAFE.allocateInstance(Texture::class.java) as Texture
        val textures = UnsafeUtil.UNSAFE.allocateInstance(OpenGlTextureManager::class.java) as TextureManager
        set(textures, "whiteTexture", CodeTexturePart(white, size = Vec2i(16, 16)))
        set(context, "textures", textures)
        val gui = UnsafeUtil.UNSAFE.allocateInstance(GUIRenderer::class.java) as GUIRenderer
        set(gui, "context", context)
        set(gui, "scaledSize\$delegate", Vec2f(427.0f, 240.0f).observed())
        set(gui, "halfSize", UnsafeVec2f(213.5f, 120.0f))
        set(gui, "widgetInput", WidgetInputTracker())
        return gui
    }

    @Test
    fun `accounts added or removed while the screen is open show on the next tick`() {
        val profile = AccountProfile().apply {
            val first = OfflineAccount("First", null)
            entries[first.id] = first
            select(first)
        }
        val screen = AccountsScreen(gui(profile))
        screen.onOpen()
        val list = field(screen, "list").get(screen) as ScrollListElement
        assertEquals(1, list.items.size)

        val second = OfflineAccount("Second", null)
        profile.entries[second.id] = second
        profile.select(second)
        screen.tick()
        assertEquals(2, list.items.size)
        assertTrue((list.items[1] as AbstractButtonElement).textElement.chatComponent.plain.startsWith("» "))

        profile.entries.remove(second.id)
        screen.tick()
        assertEquals(1, list.items.size)
    }
}
