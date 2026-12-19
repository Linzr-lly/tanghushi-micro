package com.tangnurse.ai.qa.config;

import com.tangnurse.ai.qa.persistence.AppUser;
import com.tangnurse.ai.qa.persistence.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 首次启动幂等写入个人项目内置体验账号（用户名/密码走环境变量，密码 BCrypt 落库）。
 * 生产可设 tangnurse.security.demo.bootstrap=false 关闭内置账号，改由注册/管理端维护用户。
 */
@Component
public class DemoUserInitializer implements ApplicationRunner {

    private final AppUserRepository repository;
    private final PasswordEncoder encoder;
    private final String username;
    private final String password;
    private final boolean bootstrap;

    public DemoUserInitializer(AppUserRepository repository,
                               PasswordEncoder encoder,
                               @Value("${tangnurse.security.demo.username}") String username,
                               @Value("${tangnurse.security.demo.password}") String password,
                               @Value("${tangnurse.security.demo.bootstrap:true}") boolean bootstrap) {
        this.repository = repository;
        this.encoder = encoder;
        this.username = username;
        this.password = password;
        this.bootstrap = bootstrap;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!bootstrap || repository.existsByUsername(username)) {
            return;
        }
        repository.insert(new AppUser(1001L, username, encoder.encode(password), "体验用户", 1));
    }
}
