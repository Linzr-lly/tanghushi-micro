package com.tangnurse.ai.qa.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * C-4b 网关：Spring Cloud Gateway 5.x（WebFlux）。
 *
 * <p>网关只做路由转发，不验 JWT —— 与 C-2 Nginx 行为一致：
 * auth / qa / meal 三个下游服务用共享密钥 JWT_SECRET 本地验签。
 * 服务名（lb://）由 Nacos 解析；NACOS_DISCOVERY_ENABLED=false 时路由定义仍在，
 * 仅不做服务发现，便于本地无 Nacos 时启动排障。
 */
@SpringBootApplication
@EnableDiscoveryClient
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
