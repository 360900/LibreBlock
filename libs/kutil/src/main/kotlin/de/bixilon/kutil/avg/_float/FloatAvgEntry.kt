package de.bixilon.kutil.avg._float

import de.bixilon.kutil.avg.AvgEntry
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

data class FloatAvgEntry(
    override val time: ValueTimeMark,
    val value: Float,
) : AvgEntry
