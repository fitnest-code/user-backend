package az.fitnest.user.client;

import az.fitnest.user.grpc.IdentityAnalyticsGrpcClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DevicePlatformGrpcClientTest {

    private final IdentityAnalyticsGrpcClient logins = mock(IdentityAnalyticsGrpcClient.class);
    private DevicePlatformGrpcClient client;

    @BeforeEach
    void setUp() {
        client = spy(new DevicePlatformGrpcClient(logins));
        doReturn("UNKNOWN").when(client).pushPlatform(any());
    }

    @Test
    void loginsDecideAndPushOnlyFillsTheGaps() {
        when(logins.getPlatforms(List.of(1L, 2L, 3L))).thenReturn(Map.of(1L, "IOS"));
        doReturn("ANDROID").when(client).pushPlatform(2L);

        assertThat(client.getPlatforms(Arrays.asList(1L, 2L, 3L, null, 1L)))
                .isEqualTo(Map.of(1L, "IOS", 2L, "ANDROID"));
        verify(client, never()).pushPlatform(1L);
    }

    @Test
    void aFailingServiceNeverBreaksThePage() {
        when(logins.getPlatforms(any())).thenThrow(new IllegalStateException("identity down"));
        doReturn("IOS").when(client).pushPlatform(1L);
        doThrow(new IllegalStateException("notifications down")).when(client).pushPlatform(2L);

        assertThat(client.getPlatforms(List.of(1L, 2L))).isEqualTo(Map.of(1L, "IOS"));
        assertThat(client.getUserPlatform(2L)).isEqualTo("UNKNOWN");
    }
}
