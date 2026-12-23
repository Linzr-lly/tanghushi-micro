package com.tangnurse.ai.qa.gateway;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.config.GatewayProperties;
import org.springframework.cloud.gateway.config.HttpClientProperties;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C-4b 网关冒烟：不依赖真实 Nacos，验证路由定义、health 与 SSE 超时属性装配。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.gateway.server.webflux.httpclient.response-timeout=300s"
        })
class GatewayApplicationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private GatewayProperties gatewayProperties;

    @Autowired
    private HttpClientProperties httpClientProperties;

    private WebTestClient webTestClient;

    @BeforeEach
    void setUp() {
        this.webTestClient = WebTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void healthEndpointMatchesLegacyNginxContract() {
        webTestClient.get().uri("/health")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.status").isEqualTo("UP")
                .jsonPath("$.gateway").isEqualTo("spring-cloud-gateway");
    }

    @Test
    void routesUseServiceNamesAndPreservePrefix() {
        List<RouteDefinition> routes = gatewayProperties.getRoutes();
        assertThat(routes).hasSize(3);

        Map<String, RouteDefinition> byId = routes.stream()
                .collect(Collectors.toMap(RouteDefinition::getId, r -> r));

        assertThat(byId.get("auth-service").getUri().toString()).isEqualTo("lb://auth-service");
        assertThat(byId.get("qa-service").getUri().toString()).isEqualTo("lb://qa-service");
        assertThat(byId.get("meal-service").getUri().toString()).isEqualTo("lb://meal-service");

        // 下游 controller 自带 /api/v1/** 前缀，网关不做 StripPrefix
        String qaPath = byId.get("qa-service").getPredicates().get(0).getArgs().values().iterator().next();
        assertThat(qaPath).contains("/api/v1/ai/qa/**");
        assertThat(byId.get("qa-service").getFilters()).isEmpty();
    }

    @Test
    void responseTimeoutIs300sForSse() {
        assertThat(httpClientProperties.getResponseTimeout()).isEqualTo(Duration.ofSeconds(300));
        assertThat(httpClientProperties.getConnectTimeout()).isEqualTo(5000);
    }

    @Test
    void localEndpointsAlsoCarryTraceId() {
        // WebFilter 覆盖网关本地端点（GlobalFilter 只覆盖 lb:// 路由请求）
        webTestClient.get().uri("/health")
                .header("X-Trace-Id", "local-endpoint-42")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Trace-Id", "local-endpoint-42");
    }
}
