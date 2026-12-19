package com.tangnurse.ai.qa.security;

/** 认证主体，替代前端自报的 X-User-Id。 */
public record AuthenticatedUser(long userId, String username) {
}
