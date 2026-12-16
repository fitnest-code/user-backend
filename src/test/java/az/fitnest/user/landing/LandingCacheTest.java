package az.fitnest.user.landing;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LandingCacheTest {

    private final LandingCache cache = new LandingCache();

    @Test
    void loadsOnceUntilSomethingChanges() {
        AtomicInteger loads = new AtomicInteger();
        assertEquals(1, cache.get("a", loads::incrementAndGet));
        assertEquals(1, cache.get("a", loads::incrementAndGet));
        cache.clear();
        assertEquals(2, cache.get("a", loads::incrementAndGet));
    }

    @Test
    void aSaveDuringTheLoadIsNotMissed() {
        cache.get("a", () -> {
            cache.clear();
            return "read before the save";
        });
        assertEquals("new", cache.get("a", () -> "new"));
    }

    @Test
    void aFailedRefreshKeepsTheOldAnswer() {
        cache.get("a", () -> "old");
        cache.clear();
        assertEquals("old", cache.get("a", () -> {
            throw new IllegalStateException("database down");
        }));
        assertEquals("old", cache.get("a", () -> "not asked again at once"));
    }

    @Test
    void aFirstLoadThatFailsIsTriedAgain() {
        assertThrows(IllegalStateException.class, () -> cache.get("a", () -> {
            throw new IllegalStateException("database down");
        }));
        assertEquals("ok", cache.get("a", () -> "ok"));
    }

    @Test
    void othersGetTheOldAnswerWhileOneVisitorRebuildsIt() throws Exception {
        cache.get("a", () -> "old");
        cache.clear();
        CountDownLatch loading = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        CompletableFuture<String> rebuilding = CompletableFuture.supplyAsync(() -> cache.get("a", () -> {
            loading.countDown();
            try {
                finish.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "new";
        }));
        loading.await(5, TimeUnit.SECONDS);
        assertEquals("old", cache.get("a", () -> "second load"));
        finish.countDown();
        assertEquals("new", rebuilding.get(5, TimeUnit.SECONDS));
    }
}
