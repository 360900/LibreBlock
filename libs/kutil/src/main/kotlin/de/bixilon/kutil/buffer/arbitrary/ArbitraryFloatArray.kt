package de.bixilon.kutil.buffer.arbitrary

class ArbitraryFloatArray(
    val offset: Int,
    val size: Int,
    val array: FloatArray,
) : Cloneable {

    constructor(data: FloatArray) : this(0, data.size, data)

    public override fun clone() = ArbitraryFloatArray(offset, size, array.clone())

    inline operator fun get(index: Int) = array[index]
}
