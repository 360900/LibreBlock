package de.bixilon.kutil.enums.inline.enums

import de.bixilon.kutil.enums.inline.LongInlineSet

@JvmInline
value class LongInlineEnumSet<E : Enum<*>>(
    val set: LongInlineSet,
) {
    inline val size get() = set.size

    constructor() : this(LongInlineSet())

    inline operator fun plus(element: E) = LongInlineEnumSet<E>(this.set + element.ordinal)
    inline operator fun minus(element: E) = LongInlineEnumSet<E>(set - element.ordinal)


    inline operator fun plus(set: LongInlineEnumSet<E>) = LongInlineEnumSet<E>(this.set + set.set)
    inline operator fun minus(set: LongInlineEnumSet<E>) = LongInlineEnumSet<E>(this.set - set.set)


    inline operator fun contains(element: E) = element.ordinal in set


    companion object {

        inline operator fun <E : Enum<*>> E.plus(other: E): LongInlineEnumSet<E> {
            var set = LongInlineEnumSet<E>()
            set += this
            set += other

            return set
        }
    }
}
