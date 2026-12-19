package com.tangnurse.ai.qa.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** 用户表访问：认证服务独占 tb_app_user。 */
@Repository
public class AppUserRepository {

    private static final RowMapper<AppUser> MAPPER = (rs, rowNum) -> new AppUser(
            rs.getLong("id"),
            rs.getString("username"),
            rs.getString("password_hash"),
            rs.getString("display_name"),
            rs.getInt("status"));

    private final JdbcTemplate jdbc;

    public AppUserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<AppUser> findByUsername(String username) {
        return jdbc.query("SELECT id, username, password_hash, display_name, status "
                        + "FROM tb_app_user WHERE username = ?", MAPPER, username)
                .stream().findFirst();
    }

    public boolean existsByUsername(String username) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM tb_app_user WHERE username = ?", Long.class, username);
        return count != null && count > 0;
    }

    public void insert(AppUser user) {
        jdbc.update("INSERT INTO tb_app_user (id, username, password_hash, display_name, status) "
                        + "VALUES (?, ?, ?, ?, ?)",
                user.id(), user.username(), user.passwordHash(), user.displayName(), user.status());
    }
}
