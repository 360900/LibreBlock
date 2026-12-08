/*
 * OpenBlock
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

package org.openblock.gui.rendering.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.openblock.config.profile.profiles.entity.EntityProfile
import org.openblock.data.accounts.types.test.TestAccount
import org.openblock.data.entities.EntityRotation
import org.openblock.data.entities.data.EntityData
import org.openblock.data.entities.entities.Entity
import org.openblock.data.entities.entities.animal.Pig
import org.openblock.data.entities.entities.player.RemotePlayerEntity
import org.openblock.data.entities.entities.player.additional.PlayerAdditional
import org.openblock.data.entities.entities.player.local.LocalPlayerEntity
import org.openblock.data.entities.entities.player.local.SignatureKeyManagement
import org.openblock.data.entities.entities.player.tab.TabList
import org.openblock.data.registries.entities.EntityFactory
import org.openblock.data.registries.entities.EntityType
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.scoreboard.ScoreboardManager
import org.openblock.gui.rendering.RenderContext
import org.openblock.gui.rendering.camera.Camera
import org.openblock.gui.rendering.entities.factory.DefaultEntityModels
import org.openblock.gui.rendering.entities.feature.register.EntityRenderFeatures
import org.openblock.gui.rendering.entities.renderer.EntityRenderer
import org.openblock.gui.rendering.light.RenderLight
import org.openblock.gui.rendering.models.loader.ModelLoader
import org.openblock.gui.rendering.shader.ShaderManager
import org.openblock.gui.rendering.skeletal.SkeletalManager
import org.openblock.gui.rendering.system.dummy.DummyRenderSystem
import org.openblock.protocol.network.session.play.SessionTestUtil
import org.openblock.test.ITUtil.allocate
import org.openblock.util.KUtil.startInit
import java.util.*

object EntityRendererTestUtil {
    val PIG = EntityType(Pig.identifier, openblock("key"), 1.0f, 1.0f, mapOf(), Pig, null)

    fun createContext(): RenderContext {
        val session = SessionTestUtil.createSession()
        session::scoreboard.forceSet(ScoreboardManager(session))
        session::tabList.forceSet(TabList())
        val context = RenderContext::class.java.allocate()
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(context.system.createTextureManager())
        context::shaders.forceSet(ShaderManager(context))
        context::session.forceSet(session)
        context.session::player.forceSet(LocalPlayerEntity(TestAccount, session, SignatureKeyManagement(session, session.account)))
        context::camera.forceSet(Camera(context))
        context::light.forceSet(RenderLight(context))
        context::skeletal.forceSet(SkeletalManager(context))
        context::models.forceSet(ModelLoader(context))


        return context
    }

    fun create(): EntitiesRenderer {
        val context = createContext()
        val renderer = EntitiesRenderer::class.java.allocate()
        renderer::context.forceSet(context)
        renderer::queue.forceSet(Queue())
        renderer::session.forceSet(context.session)
        renderer::profile.forceSet(EntityProfile())
        renderer::features.forceSet(EntityRenderFeatures(renderer))
        renderer::renderers.forceSet(EntityRendererManager(renderer))
        return renderer
    }

    fun <E : Entity> EntitiesRenderer.createEntity(factory: EntityFactory<E>): E {
        val uuid = UUID(1L, 1L)
        if (factory == RemotePlayerEntity) {
            session.tabList.uuid[uuid] = PlayerAdditional("John")
        }
        val renderer = DefaultEntityModels[factory.identifier]
        val type = PIG.copy(identifier = factory.identifier, modelFactory = renderer)
        val entity = factory.build(session, type, EntityData(session), Vec3d(1, 1, 1), EntityRotation.EMPTY, uuid)!!
        entity.startInit()

        return entity
    }

    fun <E : Entity> EntitiesRenderer.create(factory: EntityFactory<E>): EntityRenderer<E> {
        val entity = createEntity(factory)
        this.renderers.add(entity)
        this.queue.work()
        return entity.renderer!!.unsafeCast()
    }


    fun Entity.setInvisible(invisible: Boolean) {
        var flags = data.get(Entity.FLAGS_DATA, 0x00)
        flags = flags and 0x20.inv()
        if (invisible) {
            flags = flags or 0x20
        }
        data[Entity.FLAGS_DATA] = flags
    }
}
