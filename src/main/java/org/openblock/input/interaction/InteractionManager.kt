/*
 * OpenBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.input.interaction

import de.bixilon.kutil.rate.RateLimiter
import de.bixilon.kutil.time.TimeUtil
import de.bixilon.kutil.time.TimeUtil.now
import org.openblock.camera.SessionCamera
import org.openblock.camera.target.targets.BlockTarget
import org.openblock.camera.target.targets.EntityTarget
import org.openblock.data.Tickable
import org.openblock.data.entities.entities.player.Hands
import org.openblock.data.registries.item.items.Item
import org.openblock.input.interaction.InteractionUtil.canInteract
import org.openblock.input.interaction.breaking.BreakHandler
import org.openblock.input.interaction.use.UseHandler
import org.openblock.protocol.network.session.play.tick.TickUtil
import org.openblock.protocol.packets.c2s.play.entity.player.LegacySwingArmC2SP
import org.openblock.protocol.packets.c2s.play.entity.player.SwingArmC2SP
import org.openblock.protocol.protocol.ProtocolVersions

class InteractionManager(val camera: SessionCamera) : Tickable {
    val session = camera.session
    val hotbar = HotbarHandler(this)
    val pick = ItemPickHandler(this)
    val attack = AttackHandler(this)
    val breaking = BreakHandler(this)
    val use = UseHandler(this)
    val drop = DropHandler(this)
    val spectate = SpectateHandler(this)

    private var lastTick = TimeUtil.NULL

    private val swingArmRateLimiter = RateLimiter()


    fun init() {
        spectate.init()
    }

    @Deprecated("align with ticks and instant shots")
    fun draw() {
        tryTick()

        hotbar.draw()
        pick.draw()
        drop.draw()
        spectate.draw()

        swingArmRateLimiter.work()
    }

    private fun tryTick() {
        val time = now()
        if (time - lastTick < TickUtil.INTERVAL) {
            return
        }
        tick()
        lastTick = time
    }

    override fun tick() {
        attack.tick()
    }

    fun swingHand(hand: Hands) {
        swingArmRateLimiter += {
            if (session.version <= ProtocolVersions.V_14W03B) {
                session.connection.send(LegacySwingArmC2SP(session.player.id))
            } else {
                session.connection.send(SwingArmC2SP(hand))
            }
            session.player.swingHand(hand)
        }
    }

    fun isCoolingDown(item: Item): Boolean {
        val cooldown = session.player.items.cooldown[item] ?: return false
        if (cooldown.ended) {
            session.player.items.cooldown -= item
            return false
        }
        return true
    }

    fun tryAttack(pressed: Boolean) {
        if (!pressed || use.long.isUsing || !session.player.canInteract()) {
            breaking.release()
            return
        }
        when (val target = camera.target.target) {
            is EntityTarget -> {
                breaking.release()
                attack.tryAttack(target)
            }

            is BlockTarget -> breaking.press()
            else -> swingHand(Hands.MAIN)
        }
    }
}
