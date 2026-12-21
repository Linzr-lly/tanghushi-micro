package com.tangnurse.ai.qa;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 认证服务入口：独占用户表与令牌签发。
 * JWT 校验链与 DTO 来自 common，qa / auth 共享同一份实现与密钥。
 * UserDetailsServiceAutoConfiguration 由 application.yml 的 spring.autoconfigure.exclude 关闭。
 */
@SpringBootApplication
@EnableDiscoveryClient
public class AuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
    }
}
