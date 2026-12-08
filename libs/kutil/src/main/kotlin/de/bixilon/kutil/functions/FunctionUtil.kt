package de.bixilon.kutil.functions

object FunctionUtil {

    inline fun <I> I.letIf(enabled: Boolean, block: I.() -> I) = if (enabled) block.invoke(this) else this

    inline fun <I> I.applyIf(enabled: Boolean, block: I.() -> I): I {
        if (enabled) block.invoke(this)
        return this
    }
}
