package com.vrpano.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

@Slf4j
@Service
public class DirectoryService {

    @Value("${file.vrimage.base-path:./VRimage}")
    private String vrimageBasePath;

    @Value("${file.vrvideo.base-path:./VRvideo}")
    private String vrvideoBasePath;

    @Value("${file.media-types:image,video,audio,document}")
    private String configuredMediaTypes;

    @Value("${file.create-default-subfolder:true}")
    private boolean createDefaultSubfolder;
    
    @Value("${file.image.subfolder-name:panorama}")
    private String imageSubfolderName;
    
    @Value("${file.video.subfolder-name:immersive}")
    private String videoSubfolderName;

    private final Map<String, MediaTypeConfig> mediaTypeConfigs = new LinkedHashMap<>();
    
    private final ConcurrentHashMap<String, Object> userDirectoryLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> globalLocks = new ConcurrentHashMap<>();
    
    private static final Set<Character> ILLEGAL_CHARS = Set.of(
            '/', '\\', ':', '*', '?', '"', '<', '>', '|', '\0'
    );
    
    private static final Set<String> WINDOWS_RESERVED_NAMES = Set.of(
            "CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    );

    @PostConstruct
    public void init() {
        registerMediaType("image", vrimageBasePath, "VRimage", imageSubfolderName);
        registerMediaType("video", vrvideoBasePath, "VRvideo", videoSubfolderName);

        for (String type : configuredMediaTypes.split(",")) {
            String trimmed = type.trim().toLowerCase();
            if (!mediaTypeConfigs.containsKey(trimmed) && !trimmed.isEmpty()) {
                String basePath = "./VR" + trimmed;
                registerMediaType(trimmed, basePath, "VR" + trimmed);
            }
        }

        ensureRootDirectories();

        log.info("DirectoryService 初始化完成，已注册媒体类型: {}", mediaTypeConfigs.keySet());
        log.info("三级目录命名规则 - 图片: {}, 视频: {}", imageSubfolderName, videoSubfolderName);
    }

    private void registerMediaType(String typeName, String basePath, String rootFolderName) {
        MediaTypeConfig config = new MediaTypeConfig(typeName, basePath, rootFolderName);
        mediaTypeConfigs.put(typeName, config);
        log.debug("注册媒体类型: {} -> {}", typeName, basePath);
    }
    
    private void registerMediaType(String typeName, String basePath, String rootFolderName, String subfolderName) {
        MediaTypeConfig config = new MediaTypeConfig(typeName, basePath, rootFolderName, subfolderName);
        mediaTypeConfigs.put(typeName, config);
        log.debug("注册媒体类型: {} -> {}, 三级目录: {}", typeName, basePath, subfolderName);
    }

    public void registerMediaType(String typeName, String basePath) {
        String trimmed = typeName.trim().toLowerCase();
        if (mediaTypeConfigs.containsKey(trimmed)) {
            log.warn("媒体类型已存在，将被覆盖: {}", trimmed);
        }
        registerMediaType(trimmed, basePath, "VR" + trimmed);
    }

    private void ensureRootDirectories() {
        for (MediaTypeConfig config : mediaTypeConfigs.values()) {
            try {
                Path rootPath = Paths.get(config.getBasePath()).toAbsolutePath().normalize();
                if (!Files.exists(rootPath)) {
                    Files.createDirectories(rootPath);
                    setDirectoryPermissions(rootPath, "根目录 " + config.getRootFolderName());
                    log.info("创建媒体类型根目录成功: {} -> {}", config.getTypeName(), rootPath);
                }
            } catch (IOException e) {
                log.error("创建媒体类型根目录失败: {}", config.getRootFolderName(), e);
            }
        }
    }

    public Set<String> getSupportedMediaTypes() {
        return Collections.unmodifiableSet(mediaTypeConfigs.keySet());
    }

    public static class MediaTypeConfig {
        private final String typeName;
        private final String basePath;
        private final String rootFolderName;
        private final String subfolderName;

        public MediaTypeConfig(String typeName, String basePath, String rootFolderName) {
            this.typeName = typeName;
            this.basePath = basePath;
            this.rootFolderName = rootFolderName;
            this.subfolderName = getDefaultSubfolderName(typeName);
        }
        
        public MediaTypeConfig(String typeName, String basePath, String rootFolderName, String subfolderName) {
            this.typeName = typeName;
            this.basePath = basePath;
            this.rootFolderName = rootFolderName;
            this.subfolderName = subfolderName != null ? subfolderName : getDefaultSubfolderName(typeName);
        }

        public String getTypeName() {
            return typeName;
        }

        public String getBasePath() {
            return basePath;
        }

        public String getRootFolderName() {
            return rootFolderName;
        }
        
        public String getSubfolderName() {
            return subfolderName;
        }
        
        private String getDefaultSubfolderName(String typeName) {
            return switch (typeName.toLowerCase()) {
                case "image" -> "panorama";
                case "video" -> "immersive";
                case "audio" -> "audio";
                case "document" -> "documents";
                default -> typeName;
            };
        }
    }

    public static class DirectoryCreationResult {
        private final boolean success;
        private final String message;
        private final List<Path> createdPaths;
        private final String errorType;
        private final String failedPath;

        private DirectoryCreationResult(boolean success, String message, List<Path> createdPaths,
                                       String errorType, String failedPath) {
            this.success = success;
            this.message = message;
            this.createdPaths = createdPaths != null ? createdPaths : new ArrayList<>();
            this.errorType = errorType;
            this.failedPath = failedPath;
        }

        public static DirectoryCreationResult success(List<Path> createdPaths) {
            return new DirectoryCreationResult(true, "目录创建成功", createdPaths, null, null);
        }

        public static DirectoryCreationResult success(List<Path> createdPaths, String message) {
            return new DirectoryCreationResult(true, message, createdPaths, null, null);
        }

        public static DirectoryCreationResult failure(String message, String errorType,
                                                     List<Path> createdPaths, String failedPath) {
            return new DirectoryCreationResult(false, message, createdPaths, errorType, failedPath);
        }

        public boolean isSuccess() {
            return success;
        }

        public String getMessage() {
            return message;
        }

        public List<Path> getCreatedPaths() {
            return createdPaths;
        }

        public String getErrorType() {
            return errorType;
        }

        public String getFailedPath() {
            return failedPath;
        }

        public Map<String, Object> toResponseMap() {
            Map<String, Object> map = new HashMap<>();
            map.put("success", success);
            map.put("message", message);
            map.put("errorType", errorType);
            map.put("failedPath", failedPath);
            List<String> pathStrings = new ArrayList<>();
            for (Path p : createdPaths) {
                pathStrings.add(p.toString());
            }
            map.put("createdPaths", pathStrings);
            return map;
        }
    }

    public String sanitizeDirectoryName(String name) {
        if (name == null || name.trim().isEmpty()) {
            log.warn("目录名为空，使用默认名称 'unnamed'");
            return "unnamed";
        }

        String sanitized = name.trim();

        for (char c : ILLEGAL_CHARS) {
            sanitized = sanitized.replace(String.valueOf(c), "_");
        }

        sanitized = sanitized.replaceAll("\\.+$", "");
        sanitized = sanitized.replaceAll("^\\.+", "_");

        sanitized = sanitized.replaceAll("\\s+", "_");

        sanitized = sanitized.replaceAll("_+", "_");

        sanitized = sanitized.replaceAll("^_|_$", "");

        if (sanitized.length() > 200) {
            log.warn("目录名过长（{}字符），截断为200字符", sanitized.length());
            sanitized = sanitized.substring(0, 200);
        }

        if (sanitized.isEmpty()) {
            log.warn("目录名处理后为空，使用默认名称 'unnamed'");
            sanitized = "unnamed";
        }

        String upperName = sanitized.toUpperCase();
        if (WINDOWS_RESERVED_NAMES.contains(upperName)) {
            log.warn("目录名 '{}' 是Windows保留名称，添加后缀 '_dir'", sanitized);
            sanitized = sanitized + "_dir";
        }

        log.debug("目录名转换完成 - 原始: '{}', 转换后: '{}'", name, sanitized);
        return sanitized;
    }

    public boolean isValidDirectoryName(String name) {
        if (name == null || name.trim().isEmpty()) {
            return false;
        }

        if (name.contains("/") || name.contains("\\") || name.contains("..")) {
            log.warn("名称包含路径遍历字符: {}", name);
            return false;
        }

        if (name.matches(".*[<>:\"/\\\\|?*].*")) {
            log.warn("名称包含非法文件系统字符: {}", name);
            return false;
        }

        if (name.length() > 200) {
            log.warn("名称过长（超过200字符）: {}", name);
            return false;
        }

        return true;
    }

    public Path getUserDirectory(String username, String mediaType) {
        MediaTypeConfig config = mediaTypeConfigs.get(mediaType.toLowerCase());
        if (config == null) {
            throw new IllegalArgumentException("不支持的媒体类型: " + mediaType);
        }
        String safeUsername = sanitizeDirectoryName(username);
        return Paths.get(config.getBasePath(), safeUsername).toAbsolutePath().normalize();
    }

    public Path getUserDefaultDirectory(String username, String mediaType) {
        Path userDir = getUserDirectory(username, mediaType);
        return userDir.resolve(sanitizeDirectoryName(username));
    }

    public boolean verifyUserDirectoryAccess(String username, String mediaType, String folderPath) {
        if (username == null || folderPath == null) {
            return false;
        }

        try {
            if (!mediaTypeConfigs.containsKey(mediaType.toLowerCase())) {
                return false;
            }
            Path userBaseDir = getUserDirectory(username, mediaType);
            Path normalizedPath = Paths.get(folderPath).toAbsolutePath().normalize();
            return normalizedPath.startsWith(userBaseDir);
        } catch (Exception e) {
            log.warn("验证目录访问权限失败 - username: {}, path: {}", username, folderPath, e);
            return false;
        }
    }

    public boolean verifyUserDirectoryAccess(String username, String mediaType, Path folderPath) {
        if (username == null || folderPath == null) {
            return false;
        }

        try {
            if (!mediaTypeConfigs.containsKey(mediaType.toLowerCase())) {
                return false;
            }
            Path userBaseDir = getUserDirectory(username, mediaType);
            Path normalizedPath = folderPath.toAbsolutePath().normalize();
            return normalizedPath.startsWith(userBaseDir);
        } catch (Exception e) {
            log.warn("验证目录访问权限失败 - username: {}, path: {}", username, folderPath, e);
            return false;
        }
    }

    public DirectoryCreationResult createUserDirectories(String username) {
        long startTime = System.currentTimeMillis();
        List<Path> createdPaths = new ArrayList<>();
        String safeUsername = sanitizeDirectoryName(username);
        String lockKey = "user_" + safeUsername;

        log.info("=== 开始创建用户目录 ===");
        log.info("用户名: {}, 安全目录名: {}", username, safeUsername);

        if (!isValidDirectoryName(safeUsername)) {
            log.error("用户名包含非法字符，无法创建目录 - username: {}", username);
            return DirectoryCreationResult.failure(
                    "用户名包含非法字符，无法创建目录",
                    "INVALID_USERNAME",
                    createdPaths,
                    null);
        }

        synchronized (getUserDirectoryLock(lockKey)) {
            try {
                checkDiskSpace(Paths.get("."));

                for (MediaTypeConfig config : mediaTypeConfigs.values()) {
                    Path userDir = Paths.get(config.getBasePath(), safeUsername).toAbsolutePath().normalize();

                    createDirectoryWithPermissions(userDir,
                            config.getRootFolderName() + " 用户目录 [" + config.getTypeName() + "]",
                            createdPaths);
                }

                boolean allDirsValid = validateCreatedDirectories(createdPaths);
                if (!allDirsValid) {
                    log.error("目录验证失败，回滚已创建的目录");
                    rollbackCreatedDirectories(createdPaths);
                    return DirectoryCreationResult.failure(
                            "目录创建后验证失败，请检查文件系统",
                            "VALIDATION_FAILED",
                            createdPaths,
                            null);
                }

                long duration = System.currentTimeMillis() - startTime;
                log.info("=== 用户目录创建完成 ===");
                log.info("用户名: {}, 创建目录数: {}, 耗时: {}ms", username, createdPaths.size(), duration);
                for (Path path : createdPaths) {
                    log.info("已创建目录: {}", path);
                }

                return DirectoryCreationResult.success(createdPaths,
                        String.format("用户目录创建成功，共创建 %d 个目录", createdPaths.size()));

            } catch (AccessDeniedException e) {
                long duration = System.currentTimeMillis() - startTime;
                log.error("=== 用户目录创建失败：权限不足 ===");
                log.error("用户名: {}, 耗时: {}ms, 错误: {}", username, duration, e.getMessage());
                rollbackCreatedDirectories(createdPaths);
                return DirectoryCreationResult.failure(
                        "权限不足，无法创建用户目录。请检查应用程序对存储路径的写入权限。",
                        "ACCESS_DENIED",
                        createdPaths,
                        e.getMessage());
            } catch (IOException e) {
                long duration = System.currentTimeMillis() - startTime;
                log.error("=== 用户目录创建失败：IO异常 ===");
                log.error("用户名: {}, 耗时: {}ms", username, duration, e);
                rollbackCreatedDirectories(createdPaths);
                return DirectoryCreationResult.failure(
                        "创建用户目录失败：" + getErrorMessage(e),
                        getErrorType(e),
                        createdPaths,
                        null);
            } catch (Exception e) {
                long duration = System.currentTimeMillis() - startTime;
                log.error("=== 用户目录创建失败：未知异常 ===");
                log.error("用户名: {}, 耗时: {}ms", username, duration, e);
                rollbackCreatedDirectories(createdPaths);
                return DirectoryCreationResult.failure(
                        "创建用户目录失败：" + e.getMessage(),
                        "UNKNOWN_ERROR",
                        createdPaths,
                        null);
            }
        }
    }
    
    public boolean validateCreatedDirectories(List<Path> paths) {
        if (paths == null || paths.isEmpty()) {
            return true;
        }
        
        boolean allValid = true;
        for (Path path : paths) {
            try {
                if (!Files.exists(path)) {
                    log.error("目录不存在: {}", path);
                    allValid = false;
                } else if (!Files.isDirectory(path)) {
                    log.error("路径不是目录: {}", path);
                    allValid = false;
                } else if (!Files.isWritable(path)) {
                    log.error("目录不可写: {}", path);
                    allValid = false;
                } else if (!Files.isReadable(path)) {
                    log.error("目录不可读: {}", path);
                    allValid = false;
                }
            } catch (Exception e) {
                log.error("验证目录失败: {}, 错误: {}", path, e.getMessage());
                allValid = false;
            }
        }
        
        return allValid;
    }

    public DirectoryCreationResult createSubDirectory(String username, String mediaType, String folderName) {
        List<Path> createdPaths = new ArrayList<>();

        if (!mediaTypeConfigs.containsKey(mediaType.toLowerCase())) {
            return DirectoryCreationResult.failure(
                    "不支持的媒体类型: " + mediaType,
                    "UNSUPPORTED_MEDIA_TYPE",
                    createdPaths,
                    null);
        }

        if (!isValidDirectoryName(folderName)) {
            return DirectoryCreationResult.failure("文件夹名称包含非法字符", "INVALID_NAME", createdPaths, null);
        }

        try {
            Path userDir = getUserDirectory(username, mediaType);
            Path subDir = userDir.resolve(sanitizeDirectoryName(folderName));

            if (!verifyUserDirectoryAccess(username, mediaType, subDir)) {
                log.warn("目录访问验证失败，可能存在路径遍历攻击 - username: {}, folder: {}", username, folderName);
                return DirectoryCreationResult.failure("非法的文件夹路径", "SECURITY_VIOLATION", createdPaths, null);
            }

            createDirectoryWithPermissions(subDir, "用户上传目录 [" + mediaType + "]", createdPaths);

            log.info("用户子目录创建成功 - username: {}, mediaType: {}, folder: {}", username, mediaType, folderName);
            return DirectoryCreationResult.success(createdPaths);

        } catch (AccessDeniedException e) {
            log.error("权限不足，创建子目录失败 - username: {}, folder: {}", username, folderName, e);
            rollbackCreatedDirectories(createdPaths);
            return DirectoryCreationResult.failure("权限不足，无法创建文件夹", "ACCESS_DENIED", createdPaths, e.getMessage());
        } catch (FileAlreadyExistsException e) {
            log.warn("文件夹已存在 - username: {}, folder: {}", username, folderName);
            return DirectoryCreationResult.failure("文件夹已存在", "ALREADY_EXISTS", createdPaths, subDirSafe(username, mediaType, folderName));
        } catch (IOException e) {
            log.error("创建子目录失败 - username: {}, folder: {}", username, folderName, e);
            rollbackCreatedDirectories(createdPaths);
            return DirectoryCreationResult.failure("创建文件夹失败：" + getErrorMessage(e), getErrorType(e), createdPaths, null);
        }
    }
    
    public Path createUploadDirectory(String username, String mediaType) throws IOException {
        long startTime = System.currentTimeMillis();
        String safeUsername = sanitizeDirectoryName(username);
        
        MediaTypeConfig config = mediaTypeConfigs.get(mediaType.toLowerCase());
        if (config == null) {
            throw new IllegalArgumentException("不支持的媒体类型: " + mediaType);
        }
        
        String typePrefix = getTypePrefix(mediaType);
        String timestamp = java.time.LocalDateTime.now().format(
                java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String sequence = generateSequenceNumber(username, mediaType);
        
        String subfolderName = typePrefix + "_" + timestamp + "_" + sequence;
        
        Path userDir = Paths.get(config.getBasePath(), safeUsername).toAbsolutePath().normalize();
        
        if (!Files.exists(userDir)) {
            log.warn("用户二级目录不存在，自动创建 - username: {}, path: {}", username, userDir);
            Files.createDirectories(userDir);
            setDirectoryPermissions(userDir, "用户目录 [" + config.getTypeName() + "]");
        }
        
        Path uploadDir = userDir.resolve(subfolderName);
        
        if (!verifyUserDirectoryAccess(username, mediaType, uploadDir)) {
            throw new SecurityException("非法的上传路径，可能存在路径遍历攻击 - username: " + username + ", path: " + uploadDir);
        }
        
        String lockKey = "upload_" + safeUsername + "_" + mediaType;
        synchronized (getUserDirectoryLock(lockKey)) {
            if (!Files.exists(uploadDir)) {
                log.info("=== 创建三级上传目录 ===");
                log.info("用户名: {}, 媒体类型: {}, 目录名: {}", username, mediaType, subfolderName);
                try {
                    Files.createDirectories(uploadDir);
                    setDirectoryPermissions(uploadDir, "三级上传目录 [" + mediaType + "]");
                    
                    long duration = System.currentTimeMillis() - startTime;
                    log.info("三级上传目录创建成功 - path: {}, 耗时: {}ms", uploadDir, duration);
                    
                    logDirectoryCreationAudit(username, mediaType, uploadDir.toString(), subfolderName);
                } catch (IOException e) {
                    log.error("创建三级上传目录失败 - path: {}", uploadDir, e);
                    throw e;
                }
            } else {
                log.debug("三级上传目录已存在，跳过创建 - path: {}", uploadDir);
            }
        }
        
        return uploadDir;
    }
    
    private String getTypePrefix(String mediaType) {
        return switch (mediaType.toLowerCase()) {
            case "image" -> "vrimg";
            case "video" -> "vrvideo";
            case "audio" -> "vraudio";
            case "document" -> "vrdoc";
            default -> mediaType.toLowerCase();
        };
    }
    
    private final ConcurrentHashMap<String, Integer> sequenceCounters = new ConcurrentHashMap<>();
    
    private String generateSequenceNumber(String username, String mediaType) {
        String key = username + "_" + mediaType;
        int sequence = sequenceCounters.compute(key, (k, v) -> v == null ? 1 : v + 1);
        return String.format("%03d", sequence);
    }
    
    private void logDirectoryCreationAudit(String username, String mediaType, String path, String directoryName) {
        log.info("=== 目录创建审计日志 ===");
        log.info("创建人: {}", username);
        log.info("创建时间: {}", java.time.LocalDateTime.now());
        log.info("媒体类型: {}", mediaType);
        log.info("目录路径: {}", path);
        log.info("目录名称: {}", directoryName);
        log.info("==========================");
    }
    
    private Object getUserDirectoryLock(String lockKey) {
        return userDirectoryLocks.computeIfAbsent(lockKey, k -> new Object());
    }
    
    private Object getGlobalLock(String lockKey) {
        return globalLocks.computeIfAbsent(lockKey, k -> new Object());
    }
    
    public boolean verifyDirectoryExists(Path path) {
        return path != null && Files.exists(path) && Files.isDirectory(path);
    }

    private String subDirSafe(String username, String mediaType, String folderName) {
        try {
            return getUserDirectory(username, mediaType).resolve(sanitizeDirectoryName(folderName)).toString();
        } catch (Exception e) {
            return null;
        }
    }

    private void createDirectoryWithPermissions(Path path, String description, List<Path> createdPaths) throws IOException {
        Path absolutePath = path.toAbsolutePath().normalize();

        if (Files.exists(absolutePath)) {
            if (Files.isDirectory(absolutePath)) {
                log.debug("{} 已存在: {}", description, absolutePath);
                return;
            } else {
                throw new FileAlreadyExistsException("路径已存在但不是目录: " + absolutePath);
            }
        }

        Path parent = absolutePath.getParent();
        if (parent != null && !Files.exists(parent)) {
            createDirectoryWithPermissions(parent, description + " 的父目录", createdPaths);
        }

        try {
            Files.createDirectory(absolutePath);
            createdPaths.add(absolutePath);
            log.info("创建 {} 成功: {}", description, absolutePath);

            setDirectoryPermissions(absolutePath, description);

        } catch (AccessDeniedException e) {
            log.error("权限不足，无法创建 {}: {}", description, absolutePath, e);
            throw e;
        } catch (IOException e) {
            log.error("创建 {} 失败: {}", description, absolutePath, e);
            throw e;
        }
    }

    private void setDirectoryPermissions(Path path, String description) {
        try {
            if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
                Set<PosixFilePermission> permissions = new HashSet<>();
                permissions.add(PosixFilePermission.OWNER_READ);
                permissions.add(PosixFilePermission.OWNER_WRITE);
                permissions.add(PosixFilePermission.OWNER_EXECUTE);
                permissions.add(PosixFilePermission.GROUP_READ);
                permissions.add(PosixFilePermission.GROUP_EXECUTE);

                Files.setPosixFilePermissions(path, permissions);
                log.debug("设置 {} 权限成功（仅所有者和组可读写）: {}", description, permissions);
            } else {
                log.debug("当前系统不支持 POSIX 权限设置，使用系统默认权限: {}", description);
            }
        } catch (UnsupportedOperationException e) {
            log.debug("设置 {} 权限失败（不支持的操作）: {}", description, e.getMessage());
        } catch (IOException e) {
            log.warn("设置 {} 权限失败: {}", description, e.getMessage());
        }
    }

    public void rollbackCreatedDirectories(List<Path> createdPaths) {
        if (createdPaths == null || createdPaths.isEmpty()) {
            return;
        }

        log.info("开始回滚已创建的目录，共 {} 个", createdPaths.size());

        for (int i = createdPaths.size() - 1; i >= 0; i--) {
            Path dir = createdPaths.get(i);
            try {
                if (Files.exists(dir)) {
                    deleteDirectoryRecursively(dir);
                    log.info("回滚成功，已删除目录: {}", dir);
                }
            } catch (IOException e) {
                log.error("回滚失败，无法删除目录: {}", dir, e);
            }
        }
    }

    private void deleteDirectoryRecursively(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }

        try (Stream<Path> paths = Files.walk(path)) {
            paths.sorted(Comparator.reverseOrder())
                    .forEach(p -> {
                        try {
                            Files.delete(p);
                        } catch (DirectoryNotEmptyException e) {
                            log.warn("目录不为空，无法删除: {}", p);
                        } catch (IOException e) {
                            log.warn("删除失败: {}", p, e);
                        }
                    });
        }
    }

    private void checkDiskSpace(Path path) throws IOException {
        try {
            long usableSpace = Files.getFileStore(path).getUsableSpace();
            long totalSpace = Files.getFileStore(path).getTotalSpace();

            log.debug("磁盘空间检查 - 总空间: {} MB, 可用空间: {} MB",
                    totalSpace / (1024 * 1024), usableSpace / (1024 * 1024));

            long minRequiredSpace = 10 * 1024 * 1024;
            if (usableSpace < minRequiredSpace) {
                throw new IOException("磁盘空间不足，可用空间: " + (usableSpace / (1024 * 1024))
                        + " MB，至少需要 " + (minRequiredSpace / (1024 * 1024)) + " MB");
            }

        } catch (IOException e) {
            log.warn("无法检查磁盘空间: {}", e.getMessage());
            throw e;
        }
    }

    private String getErrorMessage(Exception e) {
        if (e instanceof AccessDeniedException) {
            return "权限不足，请检查目录写入权限";
        } else if (e instanceof FileAlreadyExistsException) {
            return "目录已存在";
        } else if (e.getMessage() != null && !e.getMessage().isEmpty()) {
            return e.getMessage();
        } else {
            return "未知错误";
        }
    }

    private String getErrorType(Exception e) {
        if (e instanceof AccessDeniedException) {
            return "ACCESS_DENIED";
        } else if (e instanceof FileAlreadyExistsException) {
            return "ALREADY_EXISTS";
        } else {
            return "UNKNOWN_ERROR";
        }
    }

    public boolean directoryExists(String username, String mediaType, String folderName) {
        try {
            Path dir = getUserDirectory(username, mediaType).resolve(sanitizeDirectoryName(folderName));
            return Files.exists(dir) && Files.isDirectory(dir);
        } catch (Exception e) {
            log.warn("检查目录存在性失败 - username: {}, folder: {}", username, folderName, e);
            return false;
        }
    }

    public long getDirectorySize(Path path) throws IOException {
        if (!Files.exists(path) || !Files.isDirectory(path)) {
            return 0;
        }

        try (Stream<Path> paths = Files.walk(path)) {
            return paths.filter(Files::isRegularFile)
                    .mapToLong(p -> {
                        try {
                            return Files.size(p);
                        } catch (IOException e) {
                            return 0;
                        }
                    })
                    .sum();
        }
    }
}
