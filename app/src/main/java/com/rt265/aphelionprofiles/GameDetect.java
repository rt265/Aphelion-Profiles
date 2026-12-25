package com.rt265.aphelionprofiles;

/** Reads the ROM's sys.oneuiport.game_front property (set by oneuiport_perf.sh). */
final class GameDetect {
    private static final boolean NATIVE;
    private static volatile boolean gameFront;

    static {
        boolean ok = false;
        try {
            System.loadLibrary("kpwatch");
            ok = true;
        } catch (Throwable ignored) {
        }
        NATIVE = ok;
    }

    private GameDetect() {
    }

    private static native String nativeGet(String key, String def);

    static boolean hasNative() {
        return NATIVE;
    }

    static String readRaw(String key, String def) {
        if (NATIVE) {
            try {
                String v = nativeGet(key, def);
                if (v != null) {
                    return v;
                }
            } catch (Throwable ignored) {
            }
        }
        return Shell.getProp(key);
    }

    static String readGameFront() {
        return readRaw("sys.oneuiport.game_front", "0");
    }

    /** True when the ROM exposes its own game detector property. */
    static boolean hasRomGameProperty() {
        return !readRaw("sys.oneuiport.game_front", "").isEmpty();
    }

    static boolean isGameFront() {
        return gameFront;
    }

    static void setGameFront(boolean value) {
        gameFront = value;
    }
}
