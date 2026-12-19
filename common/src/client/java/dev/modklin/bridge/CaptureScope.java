package dev.modklin.bridge;

import java.util.concurrent.atomic.AtomicLong;

public final class CaptureScope {
    private static final ThreadLocal<Boolean> SUPPRESS_SLOTS = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final AtomicLong HIT_COUNT = new AtomicLong();

    private CaptureScope() { }

    public static boolean suppressSlots() {
        return Boolean.TRUE.equals(SUPPRESS_SLOTS.get());
    }

    public static void recordHit() {
        HIT_COUNT.incrementAndGet();
    }

    public static long hitCount() {
        return HIT_COUNT.get();
    }

    public static void resetHits() {
        HIT_COUNT.set(0L);
    }

    public static void runSuppressed(Runnable action) {
        boolean previous = suppressSlots();
        SUPPRESS_SLOTS.set(Boolean.TRUE);
        try {
            action.run();
        } finally {
            if (previous) SUPPRESS_SLOTS.set(Boolean.TRUE);
            else SUPPRESS_SLOTS.remove();
        }
    }
}
