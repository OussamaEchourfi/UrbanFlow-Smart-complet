package com.urbanflow.trafficforecast.config;

import java.time.Duration;
import org.slf4j.MDC;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
@ConfigurationProperties(prefix = "urbanflow.clients")
public class ResilienceConfig {

    public static class EndpointConfig {
        private String baseUrl;
        private int connectTimeoutMs = 2000;
        private int readTimeoutMs = 5000;

        public String getBaseUrl() {
            return baseUrl;
        }

        public void setBaseUrl(String baseUrl) {
            this.baseUrl = baseUrl;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }
    }

    private EndpointConfig roadNetwork = createDefault("http://localhost:8081", 2000, 5000);
    private EndpointConfig trafficData = createDefault("http://localhost:8082", 2000, 5000);
    private EndpointConfig aiInference = createDefault("http://localhost:8000", 2000, 10000);

    private static EndpointConfig createDefault(String url, int connectMs, int readMs) {
        EndpointConfig cfg = new EndpointConfig();
        cfg.setBaseUrl(url);
        cfg.setConnectTimeoutMs(connectMs);
        cfg.setReadTimeoutMs(readMs);
        return cfg;
    }

    public EndpointConfig getRoadNetwork() {
        return roadNetwork;
    }

    public void setRoadNetwork(EndpointConfig roadNetwork) {
        this.roadNetwork = roadNetwork;
    }

    public EndpointConfig getTrafficData() {
        return trafficData;
    }

    public void setTrafficData(EndpointConfig trafficData) {
        this.trafficData = trafficData;
    }

    public EndpointConfig getAiInference() {
        return aiInference;
    }

    public void setAiInference(EndpointConfig aiInference) {
        this.aiInference = aiInference;
    }

    @Bean("roadNetworkRestClient")
    public RestClient roadNetworkRestClient() {
        return buildRestClient(roadNetwork);
    }

    @Bean("trafficDataRestClient")
    public RestClient trafficDataRestClient() {
        return buildRestClient(trafficData);
    }

    @Bean("aiInferenceRestClient")
    public RestClient aiInferenceRestClient() {
        return buildRestClient(aiInference);
    }

    public static RestClient buildRestClient(EndpointConfig cfg) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(cfg.getConnectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(cfg.getReadTimeoutMs()));

        ClientHttpRequestInterceptor traceInterceptor = (request, body, execution) -> {
            String traceId = MDC.get(TraceIdFilter.MDC_TRACE_ID_KEY);
            if (traceId != null && !traceId.isBlank()) {
                request.getHeaders().set(TraceIdFilter.TRACE_ID_HEADER, traceId);
            }
            return execution.execute(request, body);
        };

        return RestClient.builder()
                .baseUrl(cfg.getBaseUrl())
                .requestFactory(factory)
                .requestInterceptor(traceInterceptor)
                .build();
    }
}
