package com.vrpano.config;

import com.vrpano.model.User;
import com.vrpano.repository.UserRepository;
import com.vrpano.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/**
 * 数据初始化器
 * 在应用启动时自动创建测试账户
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final AuthService authService;

    @Override
    public void run(String... args) {
        log.info("========== 开始初始化数据 ==========");

        // 创建测试账户: otto / 12345678
        initTestUser();

        log.info("========== 数据初始化完成 ==========");
    }

    private void initTestUser() {
        String testUsername = "otto";
        String testPassword = "12345678";

        try {
            if (userRepository.existsByUsername(testUsername)) {
                log.info("测试账户 [{}] 已存在，跳过创建", testUsername);
                User user = userRepository.findByUsername(testUsername).orElse(null);
                if (user != null) {
                    log.info("账户信息 - ID: {}, Username: {}", user.getId(), user.getUsername());
                }
                return;
            }

            log.info("正在创建测试账户: {}", testUsername);
            User user = authService.register(testUsername, testPassword, 
                    testUsername + "@test.com", "13800000000");
            
            log.info("测试账户创建成功 - ID: {}, Username: {}", user.getId(), user.getUsername());
            log.info("测试账户信息:");
            log.info("  用户名: {}", user.getUsername());
            log.info("  邮箱: {}", user.getEmail());
            log.info("  角色: {}", user.getRole());
            log.info("  状态: {}", user.getEnabled() ? "已启用" : "已禁用");
            log.info("  创建时间: {}", user.getCreateTime());
            
        } catch (Exception e) {
            log.error("创建测试账户失败: {}", e.getMessage(), e);
        }
    }
}
