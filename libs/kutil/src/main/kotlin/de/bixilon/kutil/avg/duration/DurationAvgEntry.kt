package de.bixilon.kutil.avg.duration

import de.bixilon.kutil.avg.AvgEntry
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

data class DurationAvgEntry(
    override val time: ValueTimeMark,
    val value: Duration,
) : AvgEntry
