package com.cloudops.platform.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class RestClientConfig {

    @Bean("workerRestClient")
    public RestClient workerRestClient(CloudOpsProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.worker().connectTimeoutMs());
        factory.setReadTimeout(properties.worker().readTimeoutMs());
        return RestClient.builder()
                .baseUrl(properties.worker().baseUrl())
                .requestFactory(factory)
                .build();
    }

    @Bean("githubRestClient")
    public RestClient githubRestClient(CloudOpsProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(4000);
        factory.setReadTimeout(8000);
        return RestClient.builder()
                .baseUrl(properties.github().apiBaseUrl())
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("User-Agent", "CloudOps-Platform/1.0")
                .requestFactory(factory)
                .build();
    }

    @Bean("prometheusRestClient")
    public RestClient prometheusRestClient(CloudOpsProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(4000);
        return RestClient.builder()
                .baseUrl(properties.monitoring().prometheusUrl())
                .requestFactory(factory)
                .build();
    }
}
