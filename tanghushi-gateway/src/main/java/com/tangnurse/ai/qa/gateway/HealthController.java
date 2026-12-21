package com.tangnurse.ai.qa.gateway;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.Map;

/**
 * 与 C-2 Nginx 的 location = /health 对齐，保证验证脚本零改动。
 */
@RestController
public class HealthController {

    @GetMapping("/health")
    public Mono<Map<String, String>> health() {
        return Mono.just(Map.of("status", "UP", "gateway", "spring-cloud-gateway"));
    }
}
