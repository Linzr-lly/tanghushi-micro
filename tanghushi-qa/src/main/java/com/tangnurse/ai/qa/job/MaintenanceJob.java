package com.tangnurse.ai.qa.job;

import com.tangnurse.ai.qa.cache.HotAnswerCache;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 对应《表述文档》4.3.4 的 qaKbRefreshJob（生产由 XXL-Job 调度，本地用 Spring Scheduling 兜底）。
 * 职责：知识索引别名重建、过期会话清理、高频未答问题清单推送（本地演示仅记录日志）。
 */
@Component
public class MaintenanceJob {

    private static final Logger log = LoggerFactory.getLogger(MaintenanceJob.class);

    private final HotAnswerCache hotAnswerCache;

    public MaintenanceJob(HotAnswerCache hotAnswerCache) {
        this.hotAnswerCache = hotAnswerCache;
    }

    @Scheduled(cron = "0 0 3 * * *")
    public void qaKbRefreshJob() {
        log.info("qaKbRefreshJob 触发：cache={}（本次为本地演示调度，知识索引刷新由素材服务/XXL-Job 承担）",
                hotAnswerCache.getClass().getSimpleName());
    }
}
