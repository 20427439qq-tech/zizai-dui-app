package android.os;

/** JVM-only shim for Compose's OS tracing; no UI or loading behavior is mocked. */
public final class Trace {
    public static void beginSection(String name) {}
    public static void endSection() {}
    public static boolean isEnabled() { return false; }
}
