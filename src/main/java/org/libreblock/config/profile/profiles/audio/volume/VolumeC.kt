/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.audio.volume

import org.libreblock.config.options.OptionsSpec
import org.libreblock.config.profile.delegate.primitive.FloatDelegate
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.data.SoundCategories

class VolumeC(profile: AudioProfile) {
    var master by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var music by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var record by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var weather by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var block by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var hostile by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var neutral by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var player by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var ambient by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var voice by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))
    var ui by FloatDelegate(profile, 1.0f, arrayOf(0.0f..1.0f))

    operator fun get(category: SoundCategories): Float = when (category) {
        SoundCategories.MASTER -> master
        SoundCategories.MUSIC -> music
        SoundCategories.RECORD -> record
        SoundCategories.WEATHER -> weather
        SoundCategories.BLOCK -> block
        SoundCategories.HOSTILE -> hostile
        SoundCategories.NEUTRAL -> neutral
        SoundCategories.PLAYER -> player
        SoundCategories.AMBIENT -> ambient
        SoundCategories.VOICE -> voice
        SoundCategories.UI -> ui
    }

    operator fun set(category: SoundCategories, value: Float) {
        when (category) {
            SoundCategories.MASTER -> master = value
            SoundCategories.MUSIC -> music = value
            SoundCategories.RECORD -> record = value
            SoundCategories.WEATHER -> weather = value
            SoundCategories.BLOCK -> block = value
            SoundCategories.HOSTILE -> hostile = value
            SoundCategories.NEUTRAL -> neutral = value
            SoundCategories.PLAYER -> player = value
            SoundCategories.AMBIENT -> ambient = value
            SoundCategories.VOICE -> voice = value
            SoundCategories.UI -> ui = value
        }
    }

    fun property(category: SoundCategories) = when (category) {
        SoundCategories.MASTER -> this::master
        SoundCategories.MUSIC -> this::music
        SoundCategories.RECORD -> this::record
        SoundCategories.WEATHER -> this::weather
        SoundCategories.BLOCK -> this::block
        SoundCategories.HOSTILE -> this::hostile
        SoundCategories.NEUTRAL -> this::neutral
        SoundCategories.PLAYER -> this::player
        SoundCategories.AMBIENT -> this::ambient
        SoundCategories.VOICE -> this::voice
        SoundCategories.UI -> this::ui
    }

    fun gain(category: SoundCategories): Float = OptionsSpec.volume(get(category), master, category == SoundCategories.MASTER)
}
