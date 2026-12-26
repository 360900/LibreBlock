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

package org.libreblock.gui.rendering.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.profile.profiles.entity.EntityProfile
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.local.SignatureKeyManagement
import org.libreblock.data.entities.entities.player.tab.TabList
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.scoreboard.ScoreboardManager
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.CameraTicker
import org.libreblock.gui.rendering.entities.factory.DefaultEntityModels
import org.libreblock.gui.rendering.entities.feature.mesh.BuildQueue
import org.libreblock.gui.rendering.entities.feature.mesh.SharedMeshes
import org.libreblock.gui.rendering.entities.feature.register.EntityRenderFeatures
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.particle.ParticleDefinitions
import org.libreblock.gui.rendering.shader.ShaderManager
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit
import java.util.*
import kotlin.time.Duration.Companion.milliseconds

object EntityRendererTestUtil {
    val PIG = EntityType(Pig.identifier, libreblock("key"), 1.0f, 1.0f, mapOf(), Pig, null)

    fun createContext() = createContext(SessionTestUtil.createSession())

    fun createContext(session: PlaySession): RenderContext {
        session::scoreboard.forceSet(ScoreboardManager(session))
        session::tabList.forceSet(TabList())
        val context = RenderContext::class.java.allocate()
        context::thread.forceSet(Thread.currentThread())
        context::events.forceSet(EventMaster())
        context::particles.forceSet(ParticleDefinitions())
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(context.system.createTextureManager())
        context::shaders.forceSet(ShaderManager(context))
        context::session.forceSet(session)
        context.requireSession()::player.forceSet(LocalPlayerEntity(TestAccount, session, SignatureKeyManagement(session, session.account)))
        context::input.forceSet(InputManager(context))
        context::cameraTicker.forceSet(CameraTicker())
        context::camera.forceSet(Camera(context))
        context::light.forceSet(RenderLight(context))
        context::skeletal.forceSet(SkeletalManager(context))
        context::models.forceSet(ModelLoader(context))
        context::debug.forceSet(DebugEntryOptions().apply { this[DebugEntries.ENTITY_HITBOXES] = DebugEntryStatus.ALWAYS_ON })
        // allocate() skips the constructor: no reload is outstanding on a fresh context
        context::reloadDone.forceSet(true)


        return context
    }

    fun create(): EntitiesRenderer = create(SessionTestUtil.createSession())

    fun create(session: PlaySession): EntitiesRenderer {
        val context = createContext(session)
        val renderer = EntitiesRenderer::class.java.allocate()
        renderer::context.forceSet(context)
        renderer::queue.forceSet(Queue())
        renderer::session.forceSet(context.requireSession())
        renderer::profile.forceSet(EntityProfile())
        renderer::meshes.forceSet(SharedMeshes(renderer))
        renderer::texts.forceSet(BuildQueue(10.milliseconds))
        renderer::features.forceSet(EntityRenderFeatures(renderer))
        renderer::renderers.forceSet(EntityRendererManager(renderer))
        return renderer
    }

    fun <E : Entity> EntitiesRenderer.createEntity(factory: EntityFactory<E>, width: Float = PIG.width, height: Float = PIG.height): E {
        val uuid = UUID(1L, 1L)
        if (factory == RemotePlayerEntity) {
            session.tabList.uuid[uuid] = PlayerAdditional("John")
        }
        val renderer = DefaultEntityModels[factory.identifier]
        val type = PIG.copy(identifier = factory.identifier, width = width, height = height, modelFactory = renderer)
        val entity = factory.build(session, type, EntityData(session), Vec3d(1, 1, 1), EntityRotation.EMPTY, uuid)!!
        entity.startInit()

        return entity
    }

    fun <E : Entity> EntitiesRenderer.create(factory: EntityFactory<E>, width: Float = PIG.width, height: Float = PIG.height): EntityRenderer<E> {
        val entity = createEntity(factory, width, height)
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
