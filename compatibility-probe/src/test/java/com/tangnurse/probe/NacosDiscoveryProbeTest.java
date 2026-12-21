package com.tangnurse.probe;

import com.alibaba.cloud.nacos.NacosDiscoveryProperties;
import com.alibaba.cloud.nacos.discovery.NacosDiscoveryClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * 只验证 Nacos 客户端 Bean 能在 Boot 4.1.3 + Cloud 2025.1.6 + SCA 2025.1.0.0 下装配；
 * 不要求本机有 Nacos Server，失败连接只打日志、不影响上下文启动。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.cloud.nacos.discovery.enabled=true",
        "spring.cloud.nacos.server-addr=127.0.0.1:8848",
        "spring.cloud.nacos.discovery.fail-fast=false"
})
class NacosDiscoveryProbeTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private NacosDiscoveryProperties discoveryProperties;

    @Test
    void nacosDiscoveryClientShouldBeCreated() {
        assertNotNull(discoveryProperties);
        assertEquals("127.0.0.1:8848", discoveryProperties.getServerAddr());
        assertFalse(applicationContext.getBeansOfType(NacosDiscoveryClient.class).isEmpty(),
                "NacosDiscoveryClient 未被自动装配");
    }
}
