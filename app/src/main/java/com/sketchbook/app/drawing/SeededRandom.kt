package com.sketchbook.app.drawing

/**
 * Tiny deterministic RNG (SplitMix64) for reproducible effects and procedural
 * art: the same seed always produces the same picture / glitch pattern.
 */
class SeededRandom(seed: Long) {
    private var state: Long = seed + GOLDEN

    fun nextLong(): Long {
        state += GOLDEN
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L   // 0xBF58476D1CE4E5B9
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L   // 0x94D049BB133111EB
        return z xor (z ushr 31)
    }

    /** Uniform in [0, 1). */
    fun nextFloat(): Float = ((nextLong() ushr 40).toFloat() / (1L shl 24).toFloat())

    companion object {
        private const val GOLDEN = -0x61c8864680b583ebL  // 0x9E3779B97F4A7C15
    }
}
