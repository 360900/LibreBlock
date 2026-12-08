package de.bixilon.kutil.avg._double

import de.bixilon.kutil.avg.AvgEntry
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

data class DoubleAvgEntry(
    override val time: ValueTimeMark,
    val value: Double,
) : AvgEntry
