package io.github.dxkbroom.satteri.internal

/** Native Satteri arena operation; binary payload, deterministic owned result. */
internal expect fun arenaOp(op: Int, handle: Int, input: ByteArray): ByteArray
