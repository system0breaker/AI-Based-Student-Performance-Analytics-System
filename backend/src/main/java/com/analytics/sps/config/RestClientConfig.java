package com.analytics.sps.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

@Configuration
public class RestClientConfig {

    /**
     * Client for the Python ML service. The timeout matters: if Flask hangs we
     * want to give up quickly and use the rule-based fallback, not leave the
     * faculty member staring at a spinner.
     */
    @Bean
    public RestTemplate mlRestTemplate(RestTemplateBuilder builder,
                                       @Value("${ml.service.url}") String baseUrl,
                                       @Value("${ml.service.timeout-ms}") long timeoutMs) {
        return builder
                .rootUri(baseUrl)
                .setConnectTimeout(Duration.ofMillis(timeoutMs))
                .setReadTimeout(Duration.ofMillis(timeoutMs))
                .build();
    }
}
