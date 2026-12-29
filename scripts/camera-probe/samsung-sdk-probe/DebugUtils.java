package com.samsung.android.camera.core2.util;
// Process-local compatibility for the SDK's logging flag; no framework replacement.
public final class DebugUtils {
    private DebugUtils() {}
    public static boolean isShipMode() { return "user".equals(android.os.Build.TYPE); }
}
