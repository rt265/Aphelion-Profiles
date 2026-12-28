package com.rt265.aphelionprofiles

/** Reads the ROM's sys.oneuiport.game_front property (set by oneuiport_perf.sh). */
internal object GameDetect {
    private val NATIVE: Boolean

    @Volatile
    private var gameFront: Boolean = false

    init {
        var ok = false
        try {
            System.loadLibrary("kpwatch")
            ok = true
        } catch (_: Throwable) {
        }
        NATIVE = ok
    }

    private external fun nativeGet(
        key: String,
        def: String,
    ): String?

    fun hasNative(): Boolean = NATIVE

    fun readRaw(
        key: String,
        def: String,
    ): String {
        if (NATIVE) {
            try {
                val v = nativeGet(key, def)
                if (v != null) {
                    return v
                }
            } catch (_: Throwable) {
            }
        }
        return Shell.getProp(key)
    }

    fun readGameFront(): String = readRaw("sys.oneuiport.game_front", "0")

    /** True when the ROM exposes its own game detector property. */
    fun hasRomGameProperty(): Boolean = readRaw("sys.oneuiport.game_front", "").isNotEmpty()

    fun isGameFront(): Boolean = gameFront

    fun setGameFront(value: Boolean) {
        gameFront = value
    }
}
