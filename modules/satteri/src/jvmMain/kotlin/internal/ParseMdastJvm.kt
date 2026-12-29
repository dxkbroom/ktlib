package io.github.dxkbroom.satteri.internal

internal actual fun arenaOp(op: Int, handle: Int, input: ByteArray): ByteArray =
    NativeSatteri.arenaOp(op, handle, input)
