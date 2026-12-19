package com.tangnurse.ai.qa.rewrite;

import java.util.List;

/**
 * 问句改写结果。degraded=true 时 rewritten 回退为原问题，检索仍可用原问题继续。
 */
public record RewriteResult(
        String original,
        String rewritten,
        List<String> keywords,
        boolean degraded,
        String degradeReason) {

    public RewriteResult {
        original = original == null ? "" : original;
        rewritten = rewritten == null || rewritten.isBlank() ? original : rewritten;
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
    }

    /** 降级：原问题直出，不阻塞检索主链路 */
    public static RewriteResult identity(String original, String reason) {
        return new RewriteResult(original, original, List.of(), true, reason);
    }
}
