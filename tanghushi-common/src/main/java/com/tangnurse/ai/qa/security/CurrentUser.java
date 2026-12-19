package com.tangnurse.ai.qa.security;

import com.tangnurse.ai.qa.error.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** 当前登录用户抽象：Web 层只依赖此接口，与 SecurityContext 解耦，便于单测。 */
@FunctionalInterface
public interface CurrentUser {

    long userId();

    default String username() {
        return "";
    }

    class FromSecurityContext implements CurrentUser {

        private static Authentication authentication() {
            return SecurityContextHolder.getContext().getAuthentication();
        }

        @Override
        public long userId() {
            Authentication auth = authentication();
            if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUser user)) {
                throw ApiException.forbidden("未认证");
            }
            return user.userId();
        }

        @Override
        public String username() {
            Authentication auth = authentication();
            return auth != null && auth.getPrincipal() instanceof AuthenticatedUser user ? user.username() : "";
        }
    }
}
