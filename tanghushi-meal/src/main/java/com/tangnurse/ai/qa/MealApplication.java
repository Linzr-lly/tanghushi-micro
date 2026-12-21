package com.tangnurse.ai.qa;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 餐食服务入口：菜谱目录、七天计划、采购清单、库存，按 userId 隔离。
 * JWT 校验链来自 common，与 auth / qa 共享 JWT_SECRET。
 */
@SpringBootApplication
@EnableDiscoveryClient
public class MealApplication {

    public static void main(String[] args) {
        SpringApplication.run(MealApplication.class, args);
    }
}
