package az.fitnest.user.configuration;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** A @Cacheable/@CacheEvict name missing from CacheConfig is a 500 at runtime (SimpleCacheManager is fixed). */
class CacheConfigTest {

    private static final Pattern ANNOTATION = Pattern.compile("@(?:[\\w.]+\\.)?(?:Cacheable|CacheEvict|CachePut)\\(([^)]*)\\)");
    private static final Pattern NAME = Pattern.compile("\"([a-zA-Z0-9_-]+)\"");

    @Test
    void everyCacheUsedInCodeIsRegistered() throws Exception {
        Set<String> used = new TreeSet<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher a = ANNOTATION.matcher(Files.readString(f));
                while (a.find()) {
                    String args = a.group(1).replaceAll("key *= *\"[^\"]*\"|condition *= *\"[^\"]*\"|unless *= *\"[^\"]*\"", "");
                    Matcher n = NAME.matcher(args);
                    while (n.find()) used.add(n.group(1));
                }
            }
        }
        var manager = (org.springframework.cache.support.SimpleCacheManager) new CacheConfig().cacheManager();
        manager.afterPropertiesSet();
        Set<String> registered = new TreeSet<>(manager.getCacheNames());
        assertThat(used).isNotEmpty();
        assertThat(registered).containsAll(used);
    }
}
