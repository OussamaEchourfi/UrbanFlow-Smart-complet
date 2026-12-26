package com.urbanflow.gateway.ratelimit;

import java.time.Clock;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class InMemoryRateLimiter {

    public static final long WINDOW_MILLIS = 60_000L;
    private static final int PURGE_OP_THRESHOLD = 256;

    public record Decision(boolean allowed, long retryAfterSeconds) {
    }

    private record WindowBucket(long windowStartMillis, int count) {
    }

    private final int maxRequestsPerMinute;
    private final Clock clock;
    private final ConcurrentHashMap<String, WindowBucket> buckets = new ConcurrentHashMap<>();
    private final AtomicLong lastPurgeMillis;
    private final AtomicInteger opsSincePurge = new AtomicInteger(0);

    public InMemoryRateLimiter(int maxRequestsPerMinute) {
        this(maxRequestsPerMinute, Clock.systemUTC());
    }

    public InMemoryRateLimiter(int maxRequestsPerMinute, Clock clock) {
        this.maxRequestsPerMinute = maxRequestsPerMinute;
        this.clock = clock;
        this.lastPurgeMillis = new AtomicLong(clock.millis());
    }

    public boolean isEnabled() {
        return maxRequestsPerMinute > 0;
    }

    public Decision tryAcquire(String key) {
        if (maxRequestsPerMinute <= 0) {
            return new Decision(true, 0L);
        }

        long now = clock.millis();
        maybePurge(now);

        Decision[] holder = new Decision[1];
        buckets.compute(key, (k, existing) -> {
            if (existing == null || now - existing.windowStartMillis() >= WINDOW_MILLIS) {
                holder[0] = new Decision(true, 0L);
                return new WindowBucket(now, 1);
            }
            if (existing.count() < maxRequestsPerMinute) {
                holder[0] = new Decision(true, 0L);
                return new WindowBucket(existing.windowStartMillis(), existing.count() + 1);
            }
            long remainingMs = WINDOW_MILLIS - (now - existing.windowStartMillis());
            long retryAfterSec = Math.max(1L, (remainingMs + 999L) / 1000L);
            holder[0] = new Decision(false, retryAfterSec);
            return existing;
        });

        return holder[0];
    }

    public int purgeExpired() {
        return purgeExpired(clock.millis());
    }

    public int activeKeyCount() {
        return buckets.size();
    }

    private void maybePurge(long now) {
        int ops = opsSincePurge.incrementAndGet();
        long last = lastPurgeMillis.get();
        if (ops >= PURGE_OP_THRESHOLD || now - last >= WINDOW_MILLIS) {
            if (lastPurgeMillis.compareAndSet(last, now)) {
                opsSincePurge.set(0);
                purgeExpired(now);
            }
        }
    }

    private int purgeExpired(long now) {
        AtomicInteger removed = new AtomicInteger(0);
        buckets.entrySet().removeIf(entry -> {
            boolean expired = now - entry.getValue().windowStartMillis() >= WINDOW_MILLIS;
            if (expired) {
                removed.incrementAndGet();
            }
            return expired;
        });
        return removed.get();
    }
}
