package com.portfolio.devportal.config;

import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties({
        AppConfig.SecurityProperties.class,
        AppConfig.RateLimitProperties.class,
        AppConfig.WebhookProperties.class
})
public class AppConfig {

    @ConfigurationProperties(prefix = "app.security")
    public record SecurityProperties(String adminKey) {}

    @ConfigurationProperties(prefix = "app.rate-limit")
    public record RateLimitProperties(String backend, int windowSeconds) {}

    @ConfigurationProperties(prefix = "app.webhooks")
    public record WebhookProperties(boolean dispatcherEnabled, long pollIntervalMs, int maxAttempts,
                                    int timeoutMs, boolean allowLoopbackTargets) {}

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public RestClient webhookRestClient(WebhookProperties props) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(java.net.HttpURLConnection connection, String httpMethod) throws java.io.IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setInstanceFollowRedirects(false);
            }
        };
        rf.setConnectTimeout(props.timeoutMs());
        rf.setReadTimeout(props.timeoutMs());
        return RestClient.builder().requestFactory(rf).build();
    }

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer strictJacksonCustomizer() {
        return builder -> builder.postConfigurer(om -> {
            om.coercionConfigFor(LogicalType.Integer)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
            om.coercionConfigFor(LogicalType.Textual)
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail);
            om.coercionConfigFor(LogicalType.Boolean)
                    .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                    .setCoercion(CoercionInputShape.String, CoercionAction.Fail);
        });
    }
}
