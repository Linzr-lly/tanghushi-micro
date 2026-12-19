package com.tangnurse.ai.qa.controller;

import com.tangnurse.ai.qa.error.GlobalExceptionHandler;
import com.tangnurse.ai.qa.persistence.AppUser;
import com.tangnurse.ai.qa.persistence.AppUserRepository;
import com.tangnurse.ai.qa.security.CurrentUser;
import com.tangnurse.ai.qa.security.JwtService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * 认证入口（auth-service 独占）：查 tb_app_user + BCrypt 校验，签发 JWT。
 * /me 返回当前令牌主体，供 Nginx auth_request 或前端恢复登录态使用。
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {
    }

    public record LoginResponse(String token, long userId, String username, long expiresIn) {
    }

    public record MeResponse(long userId, String username) {
    }

    private final JwtService jwtService;
    private final CurrentUser currentUser;
    private final PasswordEncoder passwordEncoder;
    private final AppUserRepository userRepository;

    public AuthController(JwtService jwtService,
                          CurrentUser currentUser,
                          PasswordEncoder passwordEncoder,
                          AppUserRepository userRepository) {
        this.jwtService = jwtService;
        this.currentUser = currentUser;
        this.passwordEncoder = passwordEncoder;
        this.userRepository = userRepository;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
        Optional<AppUser> found = userRepository.findByUsername(request.username());
        if (found.isEmpty() || !found.get().enabled()
                || !passwordEncoder.matches(request.password(), found.get().passwordHash())) {
            return ResponseEntity.status(401)
                    .body(new GlobalExceptionHandler.ApiError(401, "用户名或密码错误"));
        }
        AppUser user = found.get();
        return ResponseEntity.ok(new LoginResponse(
                jwtService.issue(user.id(), user.username()), user.id(), user.username(), jwtService.ttlSeconds()));
    }

    @GetMapping("/me")
    public MeResponse me() {
        return new MeResponse(currentUser.userId(), currentUser.username());
    }
}
