package com.tangnurse.ai.qa.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.cloud.context.config.annotation.RefreshScope;

/**
 * C-4c：可由 Nacos Config 热更新的运行期开关。
 * 与 QaRuntimeProperties 分开：后者是启动期静态配置，本类仅放需要运行时刷新的少量开关。
 * 加 @RefreshScope 后，POST /actuator/refresh 会重建 bean 并重新绑定配置值。
 */
@RefreshScope
@ConfigurationProperties(prefix = "tangnurse.ai.qa.dynamic")
public class DynamicQaProperties {

    /** 置信度闸门阈值，Nacos 可在不重启情况下调高/调低 */
    private double confidenceThreshold = 0.45;

    /** 是否启用回答引用强校验 */
    private boolean citationStrict = true;

    public double getConfidenceThreshold() {
        return confidenceThreshold;
    }

    public void setConfidenceThreshold(double confidenceThreshold) {
        this.confidenceThreshold = confidenceThreshold;
    }

    public boolean isCitationStrict() {
        return citationStrict;
    }

    public void setCitationStrict(boolean citationStrict) {
        this.citationStrict = citationStrict;
    }
}
