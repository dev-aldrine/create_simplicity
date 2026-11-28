package dev.sablehinges.hinge;

public final class HingeAssemblyMoveContext {
    private static final ThreadLocal<Boolean> ACTIVE = ThreadLocal.withInitial(() -> false);

    private HingeAssemblyMoveContext() {
    }

    public static boolean isActive() {
        return ACTIVE.get();
    }

    public static void begin() {
        ACTIVE.set(true);
    }

    public static void end() {
        ACTIVE.remove();
    }
}

