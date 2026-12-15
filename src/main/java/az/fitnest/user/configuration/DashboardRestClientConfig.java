package az.fitnest.user.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class DashboardRestClientConfig {

    @Bean
    RestClient paymentDashboardRestClient(
            @Value("${fitnest.services.payment-base-url:http://payment-backend:8080}") String baseUrl) {
        return restClient(baseUrl);
    }

    @Bean
    RestClient catalogDashboardRestClient(
            @Value("${fitnest.services.catalog-base-url:http://catalog-backend:8080}") String baseUrl) {
        return restClient(baseUrl);
    }

    @Bean
    RestClient orderDashboardRestClient(
            @Value("${fitnest.services.order-base-url:http://order-backend:8080}") String baseUrl) {
        return restClient(baseUrl);
    }

    /** A slow service costs its own block of the dashboard, not the whole page. */
    private static RestClient restClient(String baseUrl) {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(Duration.ofSeconds(2)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(8));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }
}
