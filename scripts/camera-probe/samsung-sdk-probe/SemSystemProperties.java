package android.os;
// Process-local, read-only API adapter; delegates to actual Android properties.
public final class SemSystemProperties {
    private SemSystemProperties() {}
    private static Object read(String method, Class<?>[] types, Object... args) {
        try { return Class.forName("android.os.SystemProperties").getMethod(method, types).invoke(null, args); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException("Property read failed", error); }
    }
    public static String get(String key) { return (String)read("get", new Class<?>[]{String.class}, key); }
    public static String get(String key, String fallback) { return (String)read("get", new Class<?>[]{String.class, String.class}, key, fallback); }
    public static int getInt(String key, int fallback) { return (Integer)read("getInt", new Class<?>[]{String.class, int.class}, key, fallback); }
    public static long getLong(String key, long fallback) { return (Long)read("getLong", new Class<?>[]{String.class, long.class}, key, fallback); }
    public static boolean getBoolean(String key, boolean fallback) { return (Boolean)read("getBoolean", new Class<?>[]{String.class, boolean.class}, key, fallback); }
}
