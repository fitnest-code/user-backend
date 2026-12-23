package az.fitnest.user.client;

import az.fitnest.user.grpc.UserResponse;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A failed identity call must not be remembered; a real answer, also one without a phone, must be. */
class CachedIdentityGrpcClientTest {

    @Test
    void onlyRealAnswersAreCached() {
        try (var context = new AnnotationConfigApplicationContext(Config.class)) {
            var grpc = context.getBean(IdentityGrpcClient.class);
            var client = context.getBean(CachedIdentityGrpcClient.class);
            when(grpc.getUserById(1L))
                    .thenThrow(new IllegalStateException("identity is down"))
                    .thenReturn(UserResponse.newBuilder().setUserId(1).setHasSocialLogin(true).build());

            assertNull(client.getUserById(1L).hasSocialLogin());
            assertEquals(true, client.getUserById(1L).hasSocialLogin());
            assertEquals(true, client.getUserById(1L).hasSocialLogin());
            verify(grpc, times(2)).getUserById(1L);
        }
    }

    @EnableCaching(proxyTargetClass = true)
    static class Config {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }

        @Bean
        IdentityGrpcClient identityGrpcClient() {
            return mock(IdentityGrpcClient.class);
        }

        @Bean
        CachedIdentityGrpcClient cachedIdentityGrpcClient(IdentityGrpcClient client) {
            return new CachedIdentityGrpcClient(client);
        }
    }
}
