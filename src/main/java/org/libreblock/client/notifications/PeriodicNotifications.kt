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

package org.libreblock.client.notifications

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.Locale
import java.util.MissingResourceException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Regional periodic notifications (spec other/gaps-9 Part 3); times are in minutes. */
class PeriodicNotifications(
    private val toast: (title: String, message: String, argument: Long) -> Unit,
    private val executor: () -> ScheduledExecutorService = { Executors.newSingleThreadScheduledExecutor { Thread(it, "Periodic notifications").apply { isDaemon = true } } },
    private val unit: TimeUnit = TimeUnit.MINUTES,
) {
    data class Notification(val delay: Long, val period: Long, val title: String, val message: String)

    private var timer: ScheduledExecutorService? = null
    private var task: ScheduledFuture<*>? = null
    private var notifications: List<Notification> = emptyList()
    private var step = 0L

    val running: Boolean @Synchronized get() = task != null

    /** The minute counter, null until a schedule first ran. */
    @Volatile var counter: Long? = null
        private set

    /** Statement 23: replaces the schedule with [list], or stops it. */
    @Synchronized
    fun reload(list: List<Notification>) {
        task?.cancel(false)
        task = null
        if (list.isEmpty() || list.any { it.period == 0L }) return stopTimer()
        val (delay, period) = schedule(list)
        notifications = list
        step = period
        if (counter == null) counter = delay
        val timer = timer ?: executor().also { timer = it }
        task = timer.scheduleAtFixedRate(::check, delay, period, unit)
    }

    /** Statement 24: at most one toast per check. */
    @Synchronized
    fun check() {
        val k = counter ?: return
        counter = k + step
        check(notifications, k, step)?.let { (notification, argument) -> toast(notification.title, notification.message, argument) }
    }

    private fun stopTimer() {
        timer?.shutdownNow()
        timer = null
    }

    @Synchronized
    fun stop() {
        task?.cancel(false)
        task = null
        stopTimer()
    }

    companion object {
        val RESOURCE = minecraft("regional_compliancies.json")
        private val STRICT = ObjectMapper().apply {
            configure(JsonParser.Feature.STRICT_DUPLICATE_DETECTION, true)
            configure(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, true)
        }

        /** D and P of statement 23.2. */
        fun schedule(list: List<Notification>): Pair<Long, Long> {
            val delay = list.minOf { it.delay }
            val period = list.fold(0L) { gcd, it -> gcd(gcd, gcd(it.delay - delay, it.period)) }
            return delay to period
        }

        fun check(list: List<Notification>, counter: Long, step: Long): Pair<Notification, Long>? {
            for (notification in list) {
                if (counter < notification.delay) continue
                val current = Math.floorDiv(counter, notification.period)
                if (current != Math.floorDiv(counter + step, notification.period)) return notification to current
            }
            return null
        }

        private fun gcd(a: Long, b: Long): Long {
            var x = Math.abs(a)
            var y = Math.abs(b)
            while (y != 0L) {
                val next = x % y
                x = y
                y = next
            }
            return x
        }

        private fun integer(node: JsonNode?): Long {
            require(node != null && node.isNumber) { "Not a number: $node" }
            val value = if (node.isIntegralNumber) node.longValue() else node.doubleValue().toLong()
            require(value >= 0) { "Negative value: $value" }
            return value
        }

        private fun text(node: JsonNode?): String {
            require(node != null && node.isTextual) { "Not a string: $node" }
            return node.textValue()
        }

        /** Statement 21: any error gives the empty map; negative times count as a bad entry. */
        fun parse(text: String): Map<String, List<Notification>> = try {
            val root = STRICT.readTree(text)
            require(root.isObject) { "Not an object" }
            root.properties().associate { (region, list) ->
                require(list.isArray) { "Not a list: $region" }
                region to list.map { entry ->
                    require(entry.isObject) { "Not an object: $entry" }
                    Notification(entry["delay"]?.let { integer(it) } ?: 0L, integer(entry["period"]), text(entry["title"]), text(entry["message"]))
                }
            }
        } catch (error: Exception) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Can not read $RESOURCE: $error" }
            emptyMap()
        }

        fun load(assets: AssetsManager): Map<String, List<Notification>> {
            val stream = assets.getOrNull(RESOURCE) ?: return emptyMap()
            return parse(stream.use { it.readBytes().decodeToString() })
        }

        /** Statement 22: the default locale's ISO 3166 alpha-3 country, null when there is none. */
        fun region(locale: Locale = Locale.getDefault()): String? = try {
            locale.isO3Country
        } catch (error: MissingResourceException) {
            null
        }

        fun list(map: Map<String, List<Notification>>, region: String? = region()) = region?.let { map[it] } ?: emptyList()
    }
}
