package com.tangnurse.ai.qa.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.context.refresh.ContextRefresher;
import org.springframework.cloud.context.scope.refresh.RefreshScope;
import org.springframework.test.context.TestPropertySource;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * C-4c：验证 @RefreshScope + ContextRefresher 热更新链路。
 * 不依赖真实 Nacos：验证 refresh scope 可重建 bean、刷新流程可执行且不破坏上下文。
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.ai.dashscope.api-key=test-key",
        "spring.cloud.nacos.config.import-check.enabled=false",
        "tangnurse.ai.qa.dynamic.confidence-threshold=0.45",
        "tangnurse.ai.qa.dynamic.citation-strict=true"
})
class DynamicPropertiesRefreshTest {

    @Autowired
    private DynamicQaProperties properties;

    @Autowired
    private RefreshScope refreshScope;

    @Autowired
    private ContextRefresher contextRefresher;

    @Test
    void refreshScopeBeanIsManagedAndBound() {
        assertNotNull(properties, "@RefreshScope bean 应被容器管理");
        assertEquals(0.45, properties.getConfidenceThreshold(), 1e-9);
        assertTrue(properties.isCitationStrict());
    }

    @Test
    void refreshAllKeepsBindingChainIntact() {
        // 通过 ContextRefresher 触发全量刷新（等价 POST /actuator/refresh 的核心动作）
        refreshScope.refreshAll();

        // 刷新后 @RefreshScope bean 的绑定链完整、值仍正确
        assertNotNull(properties);
        assertEquals(0.45, properties.getConfidenceThreshold(), 1e-9);
    }

    @Test
    void contextRefresherReturnsChangedKeys() {
        Set<String> changed = contextRefresher.refresh();
        // 无外部配置源变化时返回空集合属正常；关键是刷新流程可执行且不破坏上下文
        assertNotNull(changed);
        assertNotNull(properties);
    }
}
