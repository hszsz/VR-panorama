package com.vrpano.service;

import com.vrpano.model.User;
import com.vrpano.model.UserDirMapping;
import com.vrpano.model.UserDirMapping.MediaType;
import com.vrpano.repository.UserDirMappingRepository;
import com.vrpano.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final UserDirMappingRepository dirMappingRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final DirectoryService directoryService;

    @Value("${file.upload.path:./uploads/}")
    private String uploadPath;

    @Transactional(rollbackFor = Exception.class)
    public User register(String username, String password, String email, String phone) {
        log.info("=== AuthService.register() 开始 ===");
        log.info("参数 - username: {}, email: {}, phone: {}", username, email, phone);

        try {
            validateUsername(username);

            log.debug("检查用户名是否已存在: {}", username);
            boolean exists = userRepository.existsByUsername(username);
            log.debug("用户名存在检查结果: {}", exists);

            if (exists) {
                log.warn("用户名已存在: {}", username);
                throw new RuntimeException("用户名已存在");
            }

            User user = new User();
            user.setUsername(username);

            String encodedPassword = passwordEncoder.encode(password);
            user.setPassword(encodedPassword);

            user.setEmail(email);
            user.setPhone(phone);
            user.setNickname(username);
            user.setRole("USER");
            user.setEnabled(true);

            log.info("准备保存用户到数据库");
            User savedUser = userRepository.save(user);
            log.info("用户保存成功 - ID: {}, Username: {}", savedUser.getId(), savedUser.getUsername());

            DirectoryService.DirectoryCreationResult dirResult = directoryService.createUserDirectories(username);

            if (!dirResult.isSuccess()) {
                log.error("用户目录创建失败 - username: {}, errorType: {}, message: {}",
                        username, dirResult.getErrorType(), dirResult.getMessage());
                throw new RuntimeException("用户目录创建失败：" + dirResult.getMessage());
            }

            String safeUsername = directoryService.sanitizeDirectoryName(username);
            createDirMapping(savedUser, MediaType.IMAGE, safeUsername);
            createDirMapping(savedUser, MediaType.VIDEO, safeUsername);

            log.info("=== AuthService.register() 完成 ===");
            log.info("用户目录创建成功，共创建 {} 个目录", dirResult.getCreatedPaths().size());
            return savedUser;

        } catch (RuntimeException e) {
            log.error("=== AuthService.register() 失败 ===");
            log.error("RuntimeException: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("=== AuthService.register() 失败 ===");
            log.error("Exception类型: {}", e.getClass().getName());
            log.error("Exception消息: {}", e.getMessage());
            log.error("Exception堆栈:", e);
            throw new RuntimeException("注册失败：" + e.getMessage(), e);
        }
    }

    public Optional<User> login(String username, String password) {
        Optional<User> userOpt = userRepository.findByUsername(username);

        if (userOpt.isPresent()) {
            User user = userOpt.get();
            if (user.getEnabled() && passwordEncoder.matches(password, user.getPassword())) {
                return Optional.of(user);
            }
        }

        return Optional.empty();
    }

    public Optional<User> findByUsername(String username) {
        return userRepository.findByUsername(username);
    }

    public boolean existsByUsername(String username) {
        return userRepository.existsByUsername(username);
    }

    private void validateUsername(String username) {
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException("用户名不能为空");
        }

        if (username.length() > 100) {
            throw new IllegalArgumentException("用户名长度不能超过100个字符");
        }

        if (!directoryService.isValidDirectoryName(username)) {
            throw new IllegalArgumentException("用户名包含非法字符，仅允许字母、数字、中文、下划线、连字符");
        }
    }

    private void createDirMapping(User user, MediaType mediaType, String dirName) {
        if (dirMappingRepository.existsByUserIdAndMediaType(user.getId(), mediaType)) {
            log.debug("目录映射已存在 - userId: {}, mediaType: {}", user.getId(), mediaType);
            return;
        }

        UserDirMapping mapping = new UserDirMapping();
        mapping.setUserId(user.getId());
        mapping.setMediaType(mediaType);
        mapping.setOriginalDirName(dirName);
        mapping.setCurrentDirName(dirName);
        mapping.setIsRenamed(false);

        dirMappingRepository.save(mapping);
        log.info("创建目录映射成功 - userId: {}, mediaType: {}, dirName: {}", user.getId(), mediaType, dirName);
    }

    public boolean verifyUserDirectoryAccess(String username, String mediaType, String folderPath) {
        return directoryService.verifyUserDirectoryAccess(username, mediaType, folderPath);
    }
}
