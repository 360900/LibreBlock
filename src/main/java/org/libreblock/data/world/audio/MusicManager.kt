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

package org.libreblock.data.world.audio

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.environment.BackgroundMusic
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.MusicTrack
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.abs

enum class MusicFrequencies(val maximum: Int) {
    DEFAULT(24000),
    FREQUENT(12000),
    CONSTANT(0),
    ;

    companion object : ValuesEnum<MusicFrequencies> {
        override val VALUES = values()
        override val NAME_MAP = EnumUtil.getEnumValues(VALUES)
    }
}

/** Situational music, its fading and the waits between tracks (world/ambient, rules 69 to 76). */
class MusicManager(
    private val audio: () -> AbstractAudioPlayer?,
    private val situational: () -> MusicTrack?,
    private val volume: () -> Float,
    private val random: Random = Random(),
    frequency: MusicFrequencies = MusicFrequencies.DEFAULT,
) {
    var frequency = frequency
        private set
    var track: MusicTrack? = null
        private set
    var instance: SoundInstance? = null
        private set
    var gain = 1.0f
        internal set
    var delay = 100
    var toastShown = false
        private set
    var levelLoading: () -> Boolean = { false }
    var toast: (MusicTrack?) -> Unit = {}

    /** Whether the credits screen is open: it adds a manager tick and plays the credits music. */
    var credits = false
        set(value) {
            if (field && !value && track?.sound == CREDITS.sound) stopTrack()
            field = value
        }

    constructor(session: PlaySession) : this({ session.world.audio }, { situational(session) }, { volume(session.world.music.credits, session.world.environment[EnvironmentAttributes.MUSIC_VOLUME, 1.0f]) })

    /** Changing the frequency option redraws the wait without the stop's extra 100 ticks (rule 73). */
    fun changeFrequency(frequency: MusicFrequencies) {
        if (frequency == this.frequency) return
        this.frequency = frequency
        delay = nextDelay(situational())
    }

    /** One client tick: the credits screen's extra manager tick and unpaused [engine] tick, then the regular ones. */
    fun clientTick(paused: Boolean, engine: (paused: Boolean) -> Unit) {
        if (credits) {
            tick()
            engine(false)
        }
        tick()
        engine(paused)
    }

    @Synchronized
    fun tick() {
        val v = volume()
        val instance = instance
        if (instance != null && gain != v) {
            if (gain < v) {
                gain = minOf(gain + gain.coerceIn(0.0005f, 0.005f), v)
            } else {
                gain = 0.03f * v + 0.97f * gain
                if (abs(gain - v) < 0.0001f || gain < v) gain = v
            }
            gain = gain.coerceIn(0.0f, 1.0f)
            if (gain <= 0.0001f) {
                stopTrack()
                return
            }
            audio()?.setCategoryGain(SoundCategories.MUSIC, gain)
        }
        val music = situational()
        if (music == null) {
            delay = maxOf(delay, 100)
            return
        }
        val track = track
        if (instance != null && track != null) {
            if (music.replaceCurrentMusic && music.sound != track.sound) {
                audio()?.stop(instance)
                delay = if (music.minDelay / 2 == 0) 0 else random.nextInt(music.minDelay / 2 + 1)
            }
            if (audio()?.isActive(instance) != true) {
                clear()
                delay = minOf(delay, nextDelay(music))
            }
        }
        delay = minOf(delay, music.maxDelay)
        if (this.instance == null && !levelLoading()) {
            delay--
            if (delay <= 0) {
                play(music)
                delay = Int.MAX_VALUE
            }
        }
    }

    private fun play(music: MusicTrack) {
        val instance = SoundInstance.music(music.sound)
        when (audio()?.start(instance) ?: SoundStartResult.NOT_STARTED) {
            SoundStartResult.STARTED -> {
                this.track = music
                this.instance = instance
                toast(music)
                toastShown = true
            }

            SoundStartResult.STARTED_SILENTLY -> {
                this.track = music
                this.instance = instance
                toastShown = false
            }

            SoundStartResult.NOT_STARTED -> {
                clear()
                toast(null)
            }
        }
    }

    private fun clear() {
        track = null
        instance = null
    }

    /** Stops the current track and waits for [music], the situational music by default. */
    fun stopTrack(music: MusicTrack? = situational()) {
        instance?.let { audio()?.stop(it) }
        clear()
        toast(null)
        delay = nextDelay(music) + 100
    }

    /** The master or music volume option changed (rule 74). */
    fun volumeChanged(combined: Float) {
        if (combined <= 0.0f || toastShown) return
        toast(track)
        toastShown = true
    }

    fun nextDelay(music: MusicTrack?): Int {
        val maximum = frequency.maximum
        if (music == null) return maximum
        if (frequency == MusicFrequencies.CONSTANT) return 100
        val lower = minOf(music.minDelay, maximum)
        val upper = minOf(music.maxDelay, maximum)
        if (lower >= upper) return lower
        return lower + random.nextInt(upper - lower + 1)
    }

    companion object {
        val MENU = MusicTrack(minecraft("music.menu"), 20, 600, true)
        val CREDITS = MusicTrack(minecraft("music.credits"), 0, 0, true)
        val DRAGON = MusicTrack(minecraft("music.dragon"), 0, 0, true)

        /** The now-playing toast's translation key for the chosen variant file (sound/music-jukebox rule 13). */
        fun toastKey(variant: ResourceLocation): String {
            val key = if (variant.namespace == Namespaces.MINECRAFT) variant.path else "${variant.namespace}.${variant.path}"
            return key.replace('/', '.')
        }

        /** The situational music (rule 69). */
        fun select(screen: MusicTrack?, player: Boolean, end: Boolean, dragon: Boolean, background: BackgroundMusic, underwater: Boolean, creative: Boolean): MusicTrack? = when {
            screen != null -> screen
            !player -> MENU
            end && dragon -> DRAGON
            else -> background.select(underwater, creative)
        }

        /** Situational music while no level is loaded: the credits screen's music, else menu music (rule 1). */
        fun menu(credits: Boolean) = select(if (credits) CREDITS else null, false, false, false, BackgroundMusic.EMPTY, false, false)

        /** Menu music without a loaded [level], else the level's own situational music, which may be none (rule 69). */
        fun <T : Any> client(level: T?, credits: Boolean, situational: (T) -> MusicTrack?) = if (level == null) menu(credits) else situational(level)

        /** Target music volume: 1 while the credits screen plays its own music (rule 3). */
        fun volume(credits: Boolean, attribute: Float) = if (credits) 1.0f else attribute

        /** Creative music needs both instant build and may fly, so not spectators (rule 1). */
        fun creative(abilities: Abilities) = abilities.infiniteMaterials && abilities.allowFly

        /** The situational music of [session], with [background] read from the camera's attribute probe by default. */
        fun situational(session: PlaySession, background: BackgroundMusic = session.world.environment[EnvironmentAttributes.BACKGROUND_MUSIC, 1.0f]): MusicTrack? {
            val player = session.player
            val world = session.world
            return select(
                if (world.music.credits) CREDITS else null, true, world.name == DimensionEnvironment.END, session.bossbarManager.bossbars.values.any { it.flags.dragonBar },
                background, player.underWater, creative(player.abilities),
            )
        }
    }
}
