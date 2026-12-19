package az.fitnest.user.landing;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Ready answers for the website, kept in memory. {@link #clear()} after a save makes the next visitor get fresh data.
 * One visitor rebuilds an old answer while the others still get it, and a failed rebuild keeps it, so the website
 * stays up when the database is slow or down.
 * shortcut: clear() reaches this pod only, other pods follow within MAX_AGE; send a Redis message when a minute is too long.
 */
@Slf4j
@Component
public class LandingCache {

    private static final long MAX_AGE_NANOS = 60_000_000_000L;
    private static final long RETRY_NANOS = 5_000_000_000L;

    private final AtomicLong changes = new AtomicLong();
    private final Map<String, Slot> slots = new ConcurrentHashMap<>();

    private static final class Slot {
        private final ReentrantLock lock = new ReentrantLock();
        private volatile Entry entry;
    }

    private record Entry(Object value, long change, long expiresAt) {
    }

    /** Keys must come from a fixed set (a language, a document type), never from free visitor text. */
    @SuppressWarnings("unchecked")
    public <T> T get(String key, Supplier<T> loader) {
        Slot slot = slots.computeIfAbsent(key, ignored -> new Slot());
        Entry entry = slot.entry;
        if (isFresh(entry)) {
            return (T) entry.value();
        }
        if (entry == null) {
            slot.lock.lock();
        } else if (!slot.lock.tryLock()) {
            return (T) entry.value();
        }
        try {
            if (!isFresh(slot.entry)) {
                slot.entry = load(key, slot.entry, loader);
            }
            return (T) slot.entry.value();
        } finally {
            slot.lock.unlock();
        }
    }

    public void clear() {
        changes.incrementAndGet();
    }

    private Entry load(String key, Entry old, Supplier<?> loader) {
        // Read before loading: a save that lands while we load makes this answer old again.
        long change = changes.get();
        try {
            return new Entry(loader.get(), change, System.nanoTime() + MAX_AGE_NANOS);
        } catch (RuntimeException e) {
            if (old == null) {
                throw e;
            }
            log.warn("Could not refresh landing data {}, keeping the previous answer", key, e);
            return new Entry(old.value(), change, System.nanoTime() + RETRY_NANOS);
        }
    }

    private boolean isFresh(Entry entry) {
        return entry != null && entry.change() == changes.get() && System.nanoTime() - entry.expiresAt() < 0;
    }
}
