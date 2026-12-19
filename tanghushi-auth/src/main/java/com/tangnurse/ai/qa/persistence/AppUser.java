package com.tangnurse.ai.qa.persistence;

/** tb_app_user 行映射：认证服务独占的用户档案。 */
public record AppUser(long id, String username, String passwordHash, String displayName, int status) {

    public boolean enabled() {
        return status == 1;
    }
}
