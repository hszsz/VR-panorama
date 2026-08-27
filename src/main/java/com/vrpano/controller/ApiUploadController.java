package com.vrpano.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vrpano.model.User;
import com.vrpano.model.UserDirMapping;
import com.vrpano.model.UserDirMapping.MediaType;
import com.vrpano.model.UploadLog;
import com.vrpano.model.UploadLog.UploadStatus;
import com.vrpano.repository.UserDirMappingRepository;
import com.vrpano.repository.UploadLogRepository;
import com.vrpano.service.AuthService;
import com.vrpano.service.DirectoryService;
import com.vrpano.service.MediaCompressionService;
import com.vrpano.service.ProgressTrackingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.*;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@RestController
@RequestMapping("/api/upload")
@RequiredArgsConstructor
public class ApiUploadController {

    private final AuthService authService;
    private final UserDirMappingRepository dirMappingRepository;
    private final UploadLogRepository uploadLogRepository;
    private final MediaCompressionService mediaCompressionService;
    private final DirectoryService directoryService;
    private final ProgressTrackingService progressTrackingService;

    @Value("${file.upload.path:./uploads/}")
    private String uploadPath;

    @Value("${file.vrimage.base-path:./VRimage}")
    private String vrimageBasePath;

    @Value("${file.vrvideo.base-path:./VRvideo}")
    private String vrvideoBasePath;

    @GetMapping("/dir-status")
    public ResponseEntity<Map<String, Object>> getDirStatus(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            Long userId = extractUserId(userObj);
            if (userId == null) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Map<String, Object> status = new HashMap<>();
            UserDirMapping imageMapping = dirMappingRepository.findByUserIdAndMediaType(userId, MediaType.IMAGE).orElse(null);
            UserDirMapping videoMapping = dirMappingRepository.findByUserIdAndMediaType(userId, MediaType.VIDEO).orElse(null);

            if (imageMapping != null) {
                status.put("image", Map.of(
                    "currentDir", imageMapping.getCurrentDirName(),
                    "originalDir", imageMapping.getOriginalDirName(),
                    "isRenamed", imageMapping.getIsRenamed()
                ));
            } else {
                status.put("image", Map.of(
                    "currentDir", null,
                    "originalDir", null,
                    "isRenamed", false
                ));
            }

            if (videoMapping != null) {
                status.put("video", Map.of(
                    "currentDir", videoMapping.getCurrentDirName(),
                    "originalDir", videoMapping.getOriginalDirName(),
                    "isRenamed", videoMapping.getIsRenamed()
                ));
            } else {
                status.put("video", Map.of(
                    "currentDir", null,
                    "originalDir", null,
                    "isRenamed", false
                ));
            }

            response.put("success", true);
            response.put("data", status);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取目录状态失败", e);
            response.put("success", false);
            response.put("message", "获取目录状态失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/check-folder-exists")
    public ResponseEntity<Map<String, Object>> checkFolderExists(

            HttpServletRequest request,
            @RequestParam("mediaType") String mediaTypeStr,
            @RequestParam("folderName") String folderName) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== 检查文件夹名称是否存在 ===");
            log.info("mediaType: {}, folderName: {}", mediaTypeStr, folderName);

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                log.warn("检查文件夹名称失败 - 用户未登录");
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            Long userId = extractUserId(userObj);
            if (userId == null) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            UploadLog.MediaType mediaType;
            try {
                mediaType = UploadLog.MediaType.valueOf(mediaTypeStr.toUpperCase());
            } catch (IllegalArgumentException e) {
                log.warn("无效的媒体类型: {}", mediaTypeStr);
                response.put("success", false);
                response.put("message", "无效的媒体类型");
                return ResponseEntity.badRequest().body(response);
            }

            boolean exists = uploadLogRepository.existsByUserIdAndMediaTypeAndFolderName(userId, mediaType, folderName);
            log.info("文件夹名称检查结果 - 存在: {}", exists);

            response.put("success", true);
            response.put("exists", exists);
            response.put("message", exists ? "该文件夹名称已存在" : "该文件夹名称可用");

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("检查文件夹名称失败", e);
            response.put("success", false);
            response.put("message", "检查文件夹名称失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @PostMapping("/create-folder")
    public ResponseEntity<Map<String, Object>> createFolder(
            HttpServletRequest request,
            @RequestParam("mediaType") String mediaTypeStr,
            @RequestParam("folderName") String folderName) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== 创建文件夹开始 ===");
            log.info("mediaType: {}, folderName: {}", mediaTypeStr, folderName);

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                log.warn("创建文件夹失败 - 用户未登录");
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            UploadLog.MediaType mediaType;
            try {
                mediaType = UploadLog.MediaType.valueOf(mediaTypeStr.toUpperCase());
            } catch (IllegalArgumentException e) {
                log.warn("无效的媒体类型: {}", mediaTypeStr);
                response.put("success", false);
                response.put("message", "无效的媒体类型");
                return ResponseEntity.badRequest().body(response);
            }

            if (folderName == null || folderName.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "文件夹名称不能为空");
                return ResponseEntity.badRequest().body(response);
            }

            String sanitizedFolderName = sanitizeBatchFolderName(folderName);
            if (sanitizedFolderName.isEmpty()) {
                response.put("success", false);
                response.put("message", "文件夹名称格式不正确");
                return ResponseEntity.badRequest().body(response);
            }

            if (uploadLogRepository.existsByUserIdAndMediaTypeAndFolderName(userId, mediaType, sanitizedFolderName)) {
                response.put("success", false);
                response.put("message", "该文件夹名称已存在，请使用其他名称");
                return ResponseEntity.badRequest().body(response);
            }

            String basePath = mediaType == UploadLog.MediaType.IMAGE ? vrimageBasePath : vrvideoBasePath;
            Path targetDir = Paths.get(basePath, username, sanitizedFolderName).toAbsolutePath().normalize();

            if (Files.exists(targetDir)) {
                response.put("success", false);
                response.put("message", "文件夹已存在");
                return ResponseEntity.badRequest().body(response);
            }

            try {
                Files.createDirectories(targetDir);
                log.info("文件夹创建成功: {}", targetDir);
            } catch (IOException e) {
                log.error("创建文件夹失败: {}", targetDir, e);
                response.put("success", false);
                response.put("message", "创建文件夹失败：" + e.getMessage());
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            saveUploadLog(userId, mediaType, sanitizedFolderName, null, 0L, targetDir.toString(),
                    UploadStatus.COMPLETED, "文件夹创建成功");

            response.put("success", true);
            response.put("message", "文件夹创建成功");
            response.put("data", Map.of(
                    "folderName", sanitizedFolderName,
                    "path", targetDir.toString(),
                    "relativePath", "/" + mediaTypeStr.toLowerCase() + "/" + username + "/" + sanitizedFolderName
            ));

            log.info("=== 创建文件夹完成 ===");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("创建文件夹失败", e);
            response.put("success", false);
            response.put("message", "创建文件夹失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @PostMapping("/rename-dir")
    public ResponseEntity<Map<String, Object>> renameDir(
            HttpServletRequest request,
            @RequestParam("mediaType") String mediaTypeStr,
            @RequestParam("newDirName") String newDirName) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== 目录重命名开始 ===");
            log.info("mediaType: {}, newDirName: {}", mediaTypeStr, newDirName);

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                log.warn("目录重命名失败 - 用户未登录");
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            Long userId = extractUserId(userObj);
            String username = extractUsername(userObj, session);

            if (userId == null || username == null) {
                log.warn("目录重命名失败 - 无法获取用户信息");
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            MediaType mediaType;
            String basePath;
            try {
                mediaType = MediaType.valueOf(mediaTypeStr.toUpperCase());
                basePath = mediaType == MediaType.IMAGE ? vrimageBasePath : vrvideoBasePath;
            } catch (IllegalArgumentException e) {
                log.warn("目录重命名失败 - 无效的媒体类型: {}", mediaTypeStr);
                response.put("success", false);
                response.put("message", "无效的媒体类型");
                return ResponseEntity.badRequest().body(response);
            }

            UserDirMapping mapping = dirMappingRepository.findByUserIdAndMediaType(userId, mediaType)
                    .orElse(null);

            if (mapping == null) {
                log.warn("目录重命名失败 - 未找到目录映射记录");
                response.put("success", false);
                response.put("message", "未找到目录映射记录");
                return ResponseEntity.badRequest().body(response);
            }

            if (Boolean.TRUE.equals(mapping.getIsRenamed())) {
                log.warn("目录重命名失败 - 该目录已重命名过，无法再次修改");
                response.put("success", false);
                response.put("message", "该目录已重命名过，无法再次修改");
                return ResponseEntity.badRequest().body(response);
            }

            String sanitizedNewName = sanitizeDirName(newDirName);
            if (sanitizedNewName.isEmpty()) {
                log.warn("目录重命名失败 - 目录名无效");
                response.put("success", false);
                response.put("message", "目录名不能为空");
                return ResponseEntity.badRequest().body(response);
            }

            if (sanitizedNewName.equals(mapping.getCurrentDirName())) {
                log.warn("目录重命名失败 - 新目录名与原目录名相同");
                response.put("success", false);
                response.put("message", "新目录名与原目录名相同");
                return ResponseEntity.badRequest().body(response);
            }

            Path oldPath = Paths.get(basePath, username, mapping.getCurrentDirName()).toAbsolutePath().normalize();
            Path newPath = Paths.get(basePath, username, sanitizedNewName).toAbsolutePath().normalize();

            if (!Files.exists(oldPath)) {
                log.warn("目录重命名失败 - 原目录不存在: {}", toRelativePath(oldPath));
                response.put("success", false);
                response.put("message", "原目录不存在");
                return ResponseEntity.badRequest().body(response);
            }

            if (Files.exists(newPath)) {
                log.warn("目录重命名失败 - 目标目录已存在: {}", toRelativePath(newPath));
                response.put("success", false);
                response.put("message", "目标目录已存在");
                return ResponseEntity.badRequest().body(response);
            }

            try {
                // 使用健壮的重命名方法（支持重试+降级复制，Windows下大目录更稳定）
                moveDirectoryRobust(oldPath, newPath);
                log.info("目录重命名成功 - 从: {} 到: {}", toRelativePath(oldPath), toRelativePath(newPath));
            } catch (IOException e) {
                log.error("目录重命名失败 - 文件系统操作失败: {}", e.getMessage(), e);
                // 对外错误信息使用相对路径
                response.put("success", false);
                response.put("message", "目录重命名失败："
                        + toRelativePath(oldPath) + " -> " + toRelativePath(newPath)
                        + "，原因: " + e.getMessage());
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            mapping.setCurrentDirName(sanitizedNewName);
            mapping.setIsRenamed(true);
            mapping.setRenameTime(LocalDateTime.now());
            dirMappingRepository.save(mapping);

            log.info("目录映射更新成功 - userId: {}, mediaType: {}, newDirName: {}", userId, mediaType, sanitizedNewName);

            response.put("success", true);
            response.put("message", "目录重命名成功");
            response.put("data", Map.of(
                "originalDir", mapping.getOriginalDirName(),
                "newDir", sanitizedNewName
            ));

            log.info("=== 目录重命名完成 ===");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("目录重命名失败 - Exception", e);
            response.put("success", false);
            response.put("message", "目录重命名失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @PostMapping("/vr-image")
    public ResponseEntity<Map<String, Object>> uploadVrImage(
            HttpServletRequest request,
            @RequestParam("file") MultipartFile file) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== VR图片上传开始 ===");
            log.info("请求URI: {}", request.getRequestURI());
            log.info("请求方法: {}", request.getMethod());

            HttpSession session = request.getSession(false);
            log.debug("Session是否存在: {}", session != null);
            if (session != null) {
                log.debug("Session ID: {}", session.getId());
                log.debug("currentUser是否存在: {}", session.getAttribute("currentUser") != null);
            }

            if (session == null || session.getAttribute("currentUser") == null) {
                log.warn("VR图片上传失败 - 用户未登录或会话已过期");
                response.put("success", false);
                response.put("message", "未登录或登录已过期，请重新登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                log.warn("VR图片上传失败 - 无法获取用户名");
                response.put("success", false);
                response.put("message", "无法获取用户信息，请重新登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            log.info("当前登录用户: {}", username);

            if (file.isEmpty()) {
                log.warn("VR图片上传失败 - 上传文件为空");
                response.put("success", false);
                response.put("message", "请选择要上传的文件");
                return ResponseEntity.badRequest().body(response);
            }

            String originalFilename = file.getOriginalFilename();
            String contentType = file.getContentType();
            long fileSize = file.getSize();

            log.info("上传文件信息 - 原始文件名: {}, ContentType: {}, 大小: {} bytes", 
                    originalFilename, contentType, fileSize);

            if (!isValidImageFormat(originalFilename, contentType)) {
                log.warn("VR图片上传失败 - 文件格式不支持: {}", contentType);
                response.put("success", false);
                response.put("message", "仅支持 JPG、JPEG、PNG、WebP 格式");
                return ResponseEntity.badRequest().body(response);
            }

            try {
                if (!isValidImageByMagicNumber(file.getBytes())) {
                    log.warn("VR图片上传失败 - 文件头验证失败");
                    response.put("success", false);
                    response.put("message", "文件内容与格式不匹配，请确保上传的是真实的图片文件");
                    return ResponseEntity.badRequest().body(response);
                }
            } catch (IOException e) {
                log.error("VR图片上传失败 - 读取文件内容失败", e);
                response.put("success", false);
                response.put("message", "读取文件内容失败");
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            long maxSize = 100 * 1024 * 1024;
            if (fileSize > maxSize) {
                log.warn("VR图片上传失败 - 文件大小超限: {} bytes", fileSize);
                response.put("success", false);
                response.put("message", "文件大小不能超过 100MB");
                return ResponseEntity.badRequest().body(response);
            }

            Path targetDir;
            try {
                targetDir = directoryService.createUploadDirectory(username, "image");
                log.info("目标存储目录: {}", targetDir);
            } catch (SecurityException e) {
                log.error("VR图片上传失败 - 安全验证失败: {}", e.getMessage());
                response.put("success", false);
                response.put("message", "上传路径安全验证失败");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            } catch (IOException e) {
                log.error("VR图片上传失败 - 创建目录失败: {}", e.getMessage(), e);
                response.put("success", false);
                response.put("message", "创建上传目录失败：" + e.getMessage());
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            Path targetPath = targetDir.resolve(originalFilename);

            if (Files.exists(targetPath)) {
                log.warn("VR图片上传失败 - 文件已存在: {}", targetPath);
                response.put("success", false);
                response.put("message", "同名文件已存在：" + originalFilename + "，请重命名后上传或删除原文件");
                return ResponseEntity.badRequest().body(response);
            }

            log.info("目标文件路径（保留原始文件名）: {}", targetPath);

            try {
                file.transferTo(targetPath.toFile());
                log.info("文件保存成功: {}", targetPath);

                log.info("开始图片压缩: {}", targetPath);
                long startTime = System.currentTimeMillis();
                MediaCompressionService.CompressionResult compressionResult = mediaCompressionService.compressImage(targetPath);
                long compressionTime = System.currentTimeMillis() - startTime;
                log.info("图片压缩完成 - 耗时: {}ms", compressionTime);
                
                if (compressionResult.isSuccess()) {
                    log.info("图片压缩成功 - 节省: {:.2f}%, 原始: {} bytes, 压缩后: {} bytes",
                            compressionResult.getSavingsPercent(),
                            compressionResult.getOriginalSize(),
                            compressionResult.getCompressedSize());
                } else {
                    log.info("图片压缩未达到目标压缩率或失败: {}", compressionResult.getMessage());
                }

            } catch (IOException e) {
                log.error("VR图片上传失败 - 文件保存失败: {}", targetPath, e);
                if (isConnectionAborted(e)) {
                    response.put("success", false);
                    response.put("message", "上传连接已断开，请重新上传");
                    return ResponseEntity.status(HttpStatus.GONE).body(response);
                }
                response.put("success", false);
                response.put("message", "文件保存失败：" + e.getMessage());
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            } catch (Exception e) {
                log.error("VR图片上传失败 - 压缩处理异常: {}", targetPath, e);
                response.put("success", false);
                response.put("message", "文件处理失败：" + e.getMessage());
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            String encodedUsername = URLEncoder.encode(username, StandardCharsets.UTF_8.toString());
            String uploadDirName = targetDir.getFileName().toString();
            String encodedUploadDir = URLEncoder.encode(uploadDirName, StandardCharsets.UTF_8.toString());
            String encodedFilename = URLEncoder.encode(originalFilename, StandardCharsets.UTF_8.toString());
            String relativePath = "/VRimage/" + encodedUsername + "/" + encodedUploadDir + "/" + encodedFilename;

            response.put("success", true);
            response.put("message", "上传成功");
            response.put("data", buildDataMap(relativePath, targetPath.toString(), fileSize, contentType, 0, uploadDirName));
            
            log.info("VR图片上传成功 - URL: {}, 路径: {}", relativePath, targetPath);
            log.info("=== VR图片上传完成 ===");
            
            return ResponseEntity.ok(response);

        } catch (IOException e) {
            log.error("VR图片上传失败 - IOException", e);
            response.put("success", false);
            response.put("message", "文件保存失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        } catch (Exception e) {
            log.error("VR图片上传失败 - Exception", e);
            response.put("success", false);
            response.put("message", "上传失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @PostMapping("/vr-video")
    public ResponseEntity<Map<String, Object>> uploadVrVideo(
            HttpServletRequest request,
            @RequestParam("file") MultipartFile file) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== VR视频上传开始 ===");
            log.info("请求URI: {}", request.getRequestURI());
            log.info("请求方法: {}", request.getMethod());

            HttpSession session = request.getSession(false);
            log.debug("Session是否存在: {}", session != null);
            if (session != null) {
                log.debug("Session ID: {}", session.getId());
                log.debug("currentUser是否存在: {}", session.getAttribute("currentUser") != null);
            }

            if (session == null || session.getAttribute("currentUser") == null) {
                log.warn("VR视频上传失败 - 用户未登录或会话已过期");
                response.put("success", false);
                response.put("message", "未登录或登录已过期，请重新登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                log.warn("VR视频上传失败 - 无法获取用户名");
                response.put("success", false);
                response.put("message", "无法获取用户信息，请重新登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            log.info("当前登录用户: {}", username);

            if (file.isEmpty()) {
                log.warn("VR视频上传失败 - 上传文件为空");
                response.put("success", false);
                response.put("message", "请选择要上传的文件");
                return ResponseEntity.badRequest().body(response);
            }

            String originalFilename = file.getOriginalFilename();
            String contentType = file.getContentType();
            long fileSize = file.getSize();

            log.info("上传文件信息 - 原始文件名: {}, ContentType: {}, 大小: {} bytes",
                    originalFilename, contentType, fileSize);

            if (!isValidVideoFormat(originalFilename, contentType)) {
                log.warn("VR视频上传失败 - 文件格式不支持: {}", contentType);
                response.put("success", false);
                response.put("message", "仅支持 MP4、MOV、MKV、FLV 格式");
                return ResponseEntity.badRequest().body(response);
            }

            try {
                if (!isValidVideoByMagicNumber(file.getBytes())) {
                    log.warn("VR视频上传失败 - 文件头验证失败");
                    response.put("success", false);
                    response.put("message", "文件内容与格式不匹配，请确保上传的是真实的视频文件");
                    return ResponseEntity.badRequest().body(response);
                }
            } catch (IOException e) {
                log.error("VR视频上传失败 - 读取文件内容失败", e);
                response.put("success", false);
                response.put("message", "读取文件内容失败");
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            long maxSize = 2L * 1024 * 1024 * 1024;
            if (fileSize > maxSize) {
                log.warn("VR视频上传失败 - 文件大小超限: {} bytes", fileSize);
                response.put("success", false);
                response.put("message", "文件大小不能超过 2GB");
                return ResponseEntity.badRequest().body(response);
            }

            Path targetDir;
            try {
                targetDir = directoryService.createUploadDirectory(username, "video");
                log.info("目标存储目录: {}", targetDir);
            } catch (SecurityException e) {
                log.error("VR视频上传失败 - 安全验证失败: {}", e.getMessage());
                response.put("success", false);
                response.put("message", "上传路径安全验证失败");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            } catch (IOException e) {
                log.error("VR视频上传失败 - 创建目录失败: {}", e.getMessage(), e);
                response.put("success", false);
                response.put("message", "创建上传目录失败：" + e.getMessage());
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            Path targetPath = targetDir.resolve(originalFilename);

            if (Files.exists(targetPath)) {
                log.warn("VR视频上传失败 - 文件已存在: {}", targetPath);
                response.put("success", false);
                response.put("message", "同名文件已存在：" + originalFilename + "，请重命名后上传或删除原文件");
                return ResponseEntity.badRequest().body(response);
            }

            log.info("目标文件路径（保留原始文件名）: {}", targetPath);

            try {
                file.transferTo(targetPath.toFile());
                log.info("文件保存成功: {}", targetPath);

                log.info("开始视频压缩: {}", targetPath);
                MediaCompressionService.CompressionResult compressionResult = mediaCompressionService.compressVideo(targetPath);
                if (compressionResult.isSuccess()) {
                    log.info("视频压缩成功 - 节省: {:.2f}%, 原始: {} bytes, 压缩后: {} bytes",
                            compressionResult.getSavingsPercent(),
                            compressionResult.getOriginalSize(),
                            compressionResult.getCompressedSize());
                } else {
                    log.info("视频压缩未达到目标压缩率或失败: {}", compressionResult.getMessage());
                }

            } catch (IOException e) {
                log.error("VR视频上传失败 - 文件保存失败: {}", targetPath, e);
                response.put("success", false);
                response.put("message", "文件保存失败：" + e.getMessage());
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            String encodedUsername = URLEncoder.encode(username, StandardCharsets.UTF_8.toString());
            String uploadDirName = targetDir.getFileName().toString();
            String encodedUploadDir = URLEncoder.encode(uploadDirName, StandardCharsets.UTF_8.toString());
            String encodedFilename = URLEncoder.encode(originalFilename, StandardCharsets.UTF_8.toString());
            String relativePath = "/VRvideo/" + encodedUsername + "/" + encodedUploadDir + "/" + encodedFilename;

            response.put("success", true);
            response.put("message", "上传成功");
            response.put("data", buildDataMap(relativePath, targetPath.toString(), fileSize, contentType, 0, uploadDirName));

            log.info("VR视频上传成功 - URL: {}, 路径: {}", relativePath, targetPath);
            log.info("=== VR视频上传完成 ===");

            return ResponseEntity.ok(response);

        } catch (IOException e) {
            log.error("VR视频上传失败 - IOException", e);
            response.put("success", false);
            response.put("message", "文件保存失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        } catch (Exception e) {
            log.error("VR视频上传失败 - Exception", e);
            response.put("success", false);
            response.put("message", "上传失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private boolean isValidVideoFormat(String filename, String contentType) {
        if (filename != null) {
            String lowerName = filename.toLowerCase();
            if (lowerName.endsWith(".mp4") || lowerName.endsWith(".mkv") ||
                lowerName.endsWith(".mov") || lowerName.endsWith(".flv")) {
                return true;
            }
        }
        if (contentType != null) {
            String lowerType = contentType.toLowerCase();
            return lowerType.startsWith("video/");
        }
        return false;
    }

    private boolean isValidImageByMagicNumber(byte[] fileBytes) {
        if (fileBytes == null || fileBytes.length < 4) {
            log.warn("文件头验证失败 - 文件内容为空或长度不足");
            return false;
        }
        
        int firstByte = fileBytes[0] & 0xFF;
        int secondByte = fileBytes[1] & 0xFF;
        int thirdByte = fileBytes[2] & 0xFF;
        int fourthByte = fileBytes[3] & 0xFF;
        
        if (firstByte == 0xFF && secondByte == 0xD8) {
            log.debug("文件头验证通过 - JPEG格式");
            return true;
        }
        
        if (firstByte == 0x89 && secondByte == 0x50 && thirdByte == 0x4E && fourthByte == 0x47) {
            log.debug("文件头验证通过 - PNG格式");
            return true;
        }
        
        if (firstByte == 0x52 && secondByte == 0x49 && thirdByte == 0x46 && fourthByte == 0x46) {
            if (fileBytes.length >= 12) {
                int ninthByte = fileBytes[8] & 0xFF;
                int tenthByte = fileBytes[9] & 0xFF;
                int eleventhByte = fileBytes[10] & 0xFF;
                int twelfthByte = fileBytes[11] & 0xFF;
                if ((ninthByte == 0x57 && tenthByte == 0x45 && eleventhByte == 0x42 && twelfthByte == 0x50)) {
                    log.debug("文件头验证通过 - WebP格式");
                    return true;
                }
            }
        }
        
        log.warn("文件头验证失败 - 未知格式，字节: {:#02X} {:#02X} {:#02X} {:#02X}", 
                firstByte, secondByte, thirdByte, fourthByte);
        return false;
    }

    private boolean isValidVideoByMagicNumber(byte[] fileBytes) {
        if (fileBytes == null || fileBytes.length < 8) {
            return false;
        }
        
        int firstByte = fileBytes[0] & 0xFF;
        int secondByte = fileBytes[1] & 0xFF;
        int thirdByte = fileBytes[2] & 0xFF;
        int fourthByte = fileBytes[3] & 0xFF;
        
        if ((firstByte == 0x00 && secondByte == 0x00 && thirdByte == 0x00 && 
            (fourthByte == 0x14 || fourthByte == 0x18 || fourthByte == 0x20))) {
            return true;
        }
        
        if ((firstByte == 0x1A && secondByte == 0x45 && thirdByte == 0xDF && fourthByte == 0xA3)) {
            return true;
        }
        
        if ((firstByte == 0x00 && secondByte == 0x00 && thirdByte == 0x00 && fourthByte == 0x1C)) {
            return true;
        }
        
        if ((firstByte == 0x46 && secondByte == 0x4C && thirdByte == 0x56 && fourthByte == 0x01)) {
            return true;
        }
        
        return false;
    }

    private String extractUsername(Object userObj, HttpSession session) {
        if (userObj instanceof User) {
            return ((User) userObj).getUsername();
        }
        
        if (session.getAttribute("username") != null) {
            return session.getAttribute("username").toString();
        }
        
        if (userObj instanceof Map) {
            Object usernameObj = ((Map<?, ?>) userObj).get("username");
            if (usernameObj != null) {
                return usernameObj.toString();
            }
        }
        
        return null;
    }

    private Long extractUserId(Object userObj) {
        if (userObj instanceof User) {
            return ((User) userObj).getId();
        }
        
        if (userObj instanceof Map) {
            Object idObj = ((Map<?, ?>) userObj).get("id");
            if (idObj != null) {
                if (idObj instanceof Long) {
                    return (Long) idObj;
                }
                try {
                    return Long.parseLong(idObj.toString());
                } catch (NumberFormatException e) {
                    log.warn("无法解析用户ID: {}", idObj);
                }
            }
        }
        
        return null;
    }

    private static final Set<String> SUPPORTED_IMAGE_EXTENSIONS = Set.of(
            ".jpg", ".jpeg", ".png", ".webp", ".equi", ".equirectangular"
    );
    
    private static final Set<String> SUPPORTED_IMAGE_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/png", "image/jpg", "image/webp"
    );

    private boolean isValidImageFormat(String filename, String contentType) {
        if (filename != null) {
            String lowerName = filename.toLowerCase();
            for (String ext : SUPPORTED_IMAGE_EXTENSIONS) {
                if (lowerName.endsWith(ext)) {
                    return true;
                }
            }
        }
        if (contentType != null) {
            return SUPPORTED_IMAGE_CONTENT_TYPES.contains(contentType);
        }
        return false;
    }

    private String getUploadDirName(Long userId, String username, MediaType mediaType) {
        if (userId != null) {
            Optional<UserDirMapping> mappingOpt = dirMappingRepository.findByUserIdAndMediaType(userId, mediaType);
            if (mappingOpt.isPresent()) {
                String currentDir = mappingOpt.get().getCurrentDirName();
                if (currentDir != null && !currentDir.trim().isEmpty()) {
                    return currentDir.trim();
                }
            }
        }
        return username;
    }

    private String getFileExtension(String filename) {
        if (filename == null || !filename.contains(".")) {
            return "";
        }
        return filename.substring(filename.lastIndexOf("."));
    }

    private String sanitizeDirName(String dirName) {
        if (dirName == null) {
            return "";
        }
        
        dirName = dirName.trim();
        
        if (dirName.contains("..") || dirName.contains("/") || dirName.contains("\\")) {
            return "";
        }
        
        if (!dirName.matches("^[a-zA-Z0-9_-]{3,20}$")) {
            return "";
        }
        
        return dirName;
    }

    private void deleteDirectoryRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var walk = Files.walk(dir)) {
            walk.sorted((a, b) -> b.getNameCount() - a.getNameCount())
                .forEach(path -> {
                    try {
                        if (Files.isDirectory(path)) {
                            Files.deleteIfExists(path);
                        } else {
                            Files.deleteIfExists(path);
                        }
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                });
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
    }

    /**
     * 清理 krpano 在工作目录中生成的残留产物（tour.html 和 vtour 目录）
     * 当 krpano 执行失败、超时或重命名出错时调用，避免污染用户的源图片目录
     */
    private void cleanGeneratedArtifacts(Path tourHtml, Path vtourDir) {
        try {
            if (Files.exists(tourHtml)) {
                Files.deleteIfExists(tourHtml);
                log.info("已清理残留tour.html: {}", toRelativePath(tourHtml));
            }
        } catch (IOException e) {
            log.warn("清理残留tour.html失败: {}", toRelativePath(tourHtml), e);
        }
        try {
            if (Files.exists(vtourDir)) {
                deleteDirectoryRecursively(vtourDir);
                log.info("已清理残留vtour目录: {}", toRelativePath(vtourDir));
            }
        } catch (IOException e) {
            log.warn("清理残留vtour目录失败: {}", toRelativePath(vtourDir), e);
        }
    }

    /** krpano 设计皮肤模板目录 */
    private static final String KRIPANO_SKIN_TEMPLATE_DIR = "Tools/krpano/templates/xml/skin";
    private static final String[] DESIGN_SKIN_FILES = {
        // 设计皮肤 XML 文件
        "vtourskin_design_flat_light.xml",
        "vtourskin_design_glass.xml",
        "vtourskin_design_ultra_light.xml",
        "vtourskin_design_117.xml",
        "vtourskin_design_117round.xml",
        "vtourskin_design_black.xml",
        // 设计皮肤依赖的图片资源文件（vtourskin.xml 和设计皮肤 XML 引用）
        "vtourskin.png",
        "vtourskin_light.png",
        "vtourskin_hotspot.png",
        "vtourskin_mapspot.png",
        "vtourskin_mapspotactive.png",
        "rotate_device.png",
        "drag-cursors.png",
        "drag-cursors-2.png",
        "buttons.png",
        "buttons-2.png",
        "arrow.png"
    };

    /**
     * 复制 krpano 设计皮肤文件到漫游项目的 skin 目录。
     * krpano makepano 只生成 vtourskin.xml 和 vtourskin.png，
     * 设计皮肤文件需从 krpano 模板目录手动复制。
     */
    private void copyDesignSkinFiles(Path tourDir) {
        try {
            Path skinDir = tourDir.resolve("skin");
            if (!Files.exists(skinDir)) {
                Files.createDirectories(skinDir);
            }
            Path templateDir = java.nio.file.Paths.get(KRIPANO_SKIN_TEMPLATE_DIR);
            if (!Files.exists(templateDir)) {
                log.warn("krpano 皮肤模板目录不存在: {}, 跳过设计皮肤文件复制", templateDir);
                return;
            }
            int copied = 0;
            for (String fileName : DESIGN_SKIN_FILES) {
                Path target = skinDir.resolve(fileName);
                if (!Files.exists(target)) {
                    Path source = templateDir.resolve(fileName);
                    if (Files.exists(source)) {
                        Files.copy(source, target);
                        copied++;
                    }
                }
            }
            if (copied > 0) {
                log.info("已复制 {} 个设计皮肤文件到: {}", copied, toRelativePath(skinDir));
            }
        } catch (Exception e) {
            log.error("复制设计皮肤文件失败: {}", e.getMessage(), e);
        }
    }

    /**
     * 修正 tour.html 中的资源路径。
     * krpano 生成的 tour.html 引用 "vtour/tour.js" 等路径（相对于 vtour 父目录），
     * 但 vtour 目录已被重命名为作品名称，资源现在与 tour.html 同级，
     * 需移除 "vtour/" 前缀使其变为同级引用。
     */
    private void fixTourHtmlPaths(Path tourDir) {
        try {
            Path tourHtml = tourDir.resolve("tour.html");
            if (!Files.exists(tourHtml)) {
                log.warn("tour.html 不存在，跳过路径修正: {}", toRelativePath(tourHtml));
                return;
            }
            String content = new String(Files.readAllBytes(tourHtml), java.nio.charset.StandardCharsets.UTF_8);
            // 移除 vtour/ 前缀（资源现在与 tour.html 同级）
            String fixed = content.replace("vtour/tour.js", "tour.js")
                                  .replace("vtour/tour.xml", "tour.xml")
                                  .replace("vtour/tour.swf", "tour.swf");
            if (!content.equals(fixed)) {
                Files.write(tourHtml, fixed.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                log.info("已修正 tour.html 资源路径（移除 vtour/ 前缀）: {}", toRelativePath(tourHtml));
            }
        } catch (Exception e) {
            log.error("修正 tour.html 路径失败: {}", e.getMessage(), e);
        }
    }

    private String sanitizeFilename(String filename) {
        if (filename == null) {
            return "vr_image_" + System.currentTimeMillis();
        }
        
        if (filename.contains("/") || filename.contains("\\")) {
            int lastSlash = Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\'));
            filename = filename.substring(lastSlash + 1);
        }
        
        filename = filename.replaceAll("\\.\\.", "").trim();
        filename = filename.replaceAll("[\\\\/:*?\"<>|]", "_");
        
        if (filename.isEmpty() || filename.equals(".")) {
            filename = "vr_image_" + System.currentTimeMillis();
        }
        
        return filename;
    }

    /** 应用工作目录根路径（懒加载），用于绝对路径↔相对路径转换 */
    private Path appRootPath;

    /**
     * 获取应用工作目录根路径（作为相对路径的基准）。
     * 懒加载+缓存，避免重复计算。
     */
    private Path getAppRoot() {
        if (appRootPath == null) {
            try {
                appRootPath = Paths.get("").toAbsolutePath().normalize();
            } catch (Exception e) {
                // 兜底：使用 user.dir 系统属性
                appRootPath = Paths.get(System.getProperty("user.dir", ".")).toAbsolutePath().normalize();
            }
        }
        return appRootPath;
    }

    /**
     * 将绝对路径转换为相对于应用工作目录的相对路径（用于日志、返回值，提升可移植性）。
     * 若路径不在应用目录下，则返回规范化后的路径字符串（仍然返回字符串不抛异常）。
     *
     * @param absolutePath 绝对路径对象
     * @return 相对路径字符串（使用正斜杠分隔，跨平台一致）
     */
    private String toRelativePath(Path absolutePath) {
        if (absolutePath == null) return "";
        try {
            Path normalized = absolutePath.toAbsolutePath().normalize();
            Path root = getAppRoot();
            if (normalized.startsWith(root)) {
                return root.relativize(normalized).toString().replace("\\", "/");
            }
            // 不在应用根目录下时返回规范化字符串
            return normalized.toString().replace("\\", "/");
        } catch (Exception e) {
            return absolutePath.toString().replace("\\", "/");
        }
    }

    /**
     * 健壮的目录重命名/移动方法。
     * 解决Windows下 krpano 生成大目录后 Files.move(ATOMIC_MOVE) 因句柄未释放而失败的问题：
     * 1) 等待文件句柄释放（短暂 sleep + 主动 GC 提示）
     * 2) 先尝试轻量 move（不带ATOMIC_MOVE，大目录更稳定）
     * 3) 失败后重试 N 次（指数退避）
     * 4) 仍失败则降级为"逐文件复制+删除源目录"
     *
     * @param source    源目录（例如 vtour）
     * @param target    目标目录（例如 作品名称）
     * @throws IOException 所有降级方案都失败时抛出
     */
    private void moveDirectoryRobust(Path source, Path target) throws IOException {
        if (!Files.exists(source)) {
            throw new IOException("源目录不存在: " + toRelativePath(source));
        }
        if (!Files.isDirectory(source)) {
            throw new IOException("源路径不是目录: " + toRelativePath(source));
        }

        // 0. 预清理：确保目标位置不存在（即使调用方已经检查，这里再做一次兜底）
        if (Files.exists(target)) {
            log.info("目标目录已存在，先清理: {}", toRelativePath(target));
            deleteDirectoryRecursively(target);
        }
        // 确保目标父目录存在
        Path targetParent = target.getParent();
        if (targetParent != null && !Files.exists(targetParent)) {
            Files.createDirectories(targetParent);
        }

        // 1. 先主动等待一小段时间让 krpano/OS 释放文件句柄（Windows上尤其重要）
        try {
            System.gc();
            Thread.sleep(300);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }

        // 2. 重试策略：3次重试，递增等待（300ms, 600ms, 1200ms）
        final int MAX_RETRIES = 3;
        IOException lastMoveError = null;
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                // 不使用 ATOMIC_MOVE：该选项在 Windows 上对包含大量文件的目录兼容性很差；
                // 使用 REPLACE_EXISTING 兜底（预清理已做，但这里再保险）。
                Files.move(source, target,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                log.info("目录重命名成功（尝试 {}）: {} -> {}",
                        attempt, toRelativePath(source), toRelativePath(target));
                return;
            } catch (IOException e) {
                lastMoveError = e;
                log.warn("目录重命名第 {} 次尝试失败: {}", attempt, e.getMessage());
                if (attempt < MAX_RETRIES) {
                    try {
                        long sleepMs = 300L * (1L << (attempt - 1)); // 300, 600, 1200
                        Thread.sleep(sleepMs);
                        // 每次重试前确保目标目录真的不存在
                        if (Files.exists(target)) {
                            deleteDirectoryRecursively(target);
                        }
                        System.gc();
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
        }

        // 3. 降级：逐文件/子目录复制 + 最后删除源目录
        log.warn("Files.move全部重试失败，降级为复制+删除方式重命名目录: {} -> {}",
                toRelativePath(source), toRelativePath(target));
        try {
            copyDirectoryRecursively(source, target);
            deleteDirectoryRecursively(source);
            log.info("降级重命名成功: {} -> {}", toRelativePath(source), toRelativePath(target));
        } catch (IOException copyError) {
            // 合并异常信息，便于排查
            IOException wrapper = new IOException(
                    "目录重命名彻底失败（move失败" + MAX_RETRIES + "次，降级复制也失败）。 " +
                            "move最后错误: [" + lastMoveError.getMessage() + "], " +
                            "复制错误: [" + copyError.getMessage() + "]",
                    copyError);
            // 清理可能复制了一半的目标目录（避免半拉子状态）
            try {
                if (Files.exists(target)) {
                    deleteDirectoryRecursively(target);
                }
            } catch (IOException ignored) {
            }
            throw wrapper;
        }
    }

    /**
     * 递归复制目录（moveDirectoryRobust 的降级辅助方法）。
     */
    private void copyDirectoryRecursively(Path source, Path target) throws IOException {
        Files.walk(source).forEach(src -> {
            try {
                Path dest = target.resolve(source.relativize(src));
                if (Files.isDirectory(src)) {
                    if (!Files.exists(dest)) {
                        Files.createDirectories(dest);
                    }
                } else {
                    // 确保父目录存在（极端情况 walk 顺序问题）
                    Path destParent = dest.getParent();
                    if (destParent != null && !Files.exists(destParent)) {
                        Files.createDirectories(destParent);
                    }
                    Files.copy(src, dest,
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.StandardCopyOption.COPY_ATTRIBUTES);
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private Map<String, Object> buildDataMap(String url, String path, long size, String contentType,
                                             int sequence, String folderName) {
        Map<String, Object> data = new HashMap<>();
        data.put("url", url);
        data.put("path", path);
        data.put("size", size);
        data.put("contentType", contentType);
        data.put("sequence", sequence);
        data.put("folderName", folderName);
        return data;
    }

    @PostMapping("/vr-image-batch")
    public ResponseEntity<Map<String, Object>> uploadVrImageBatch(
            HttpServletRequest request,
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "folderName", required = false) String folderName) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== VR图片批量上传开始 ===");

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            if (folderName == null || folderName.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "请先创建文件夹，然后再上传文件");
                return ResponseEntity.badRequest().body(response);
            }

            String sanitizedFolderName = sanitizeBatchFolderName(folderName);
            if (sanitizedFolderName.isEmpty()) {
                response.put("success", false);
                response.put("message", "文件夹名称格式不正确");
                return ResponseEntity.badRequest().body(response);
            }

            Path targetDir = Paths.get(vrimageBasePath, username, sanitizedFolderName).toAbsolutePath().normalize();

            if (!Files.exists(targetDir)) {
                response.put("success", false);
                response.put("message", "文件夹不存在，请先创建文件夹");
                return ResponseEntity.badRequest().body(response);
            }

            List<Map<String, Object>> results = new ArrayList<>();
            int successCount = 0;
            int failCount = 0;
            long totalSize = 0;

            log.info("开始处理 {} 个文件", files.size());

            for (int i = 0; i < files.size(); i++) {
                MultipartFile file = files.get(i);
                Map<String, Object> fileResult = new HashMap<>();
                fileResult.put("index", i);
                fileResult.put("filename", file.getOriginalFilename());
                fileResult.put("size", file.getSize());

                log.info("处理文件 [{}/{}]: {}, 大小: {} bytes, 类型: {}",
                        i + 1, files.size(), file.getOriginalFilename(),
                        file.getSize(), file.getContentType());

                try {
                    if (file.isEmpty()) {
                        log.warn("文件为空: {}", file.getOriginalFilename());
                        fileResult.put("success", false);
                        fileResult.put("message", "文件为空");
                        failCount++;
                        results.add(fileResult);
                        continue;
                    }

                    totalSize += file.getSize();

                    String originalFilename = file.getOriginalFilename();
                    byte[] fileBytes = null;
                    try {
                        fileBytes = file.getBytes();
                    } catch (IOException e) {
                        log.error("读取文件内容失败: {}", originalFilename, e);
                        fileResult.put("success", false);
                        fileResult.put("message", "读取文件内容失败");
                        failCount++;
                        results.add(fileResult);
                        continue;
                    }

                    String extension = getFileExtension(originalFilename);
                    Path targetPath = targetDir.resolve(originalFilename);

                    if (Files.exists(targetPath)) {
                        log.warn("批量上传跳过 - 文件已存在: {}", targetPath);
                        log.debug("文件扩展名: {}", extension);
                        fileResult.put("success", false);
                        fileResult.put("message", "同名文件已存在：" + originalFilename);
                        failCount++;
                        results.add(fileResult);
                        saveUploadLog(userId, UploadLog.MediaType.IMAGE, sanitizedFolderName,
                                originalFilename, file.getSize(), null,
                                UploadStatus.FAILED, "同名文件已存在");
                        continue;
                    }

                    file.transferTo(targetPath.toFile());

                    String checksum = fileBytes != null ? calculateMD5(fileBytes) : null;
                    saveUploadLog(userId, UploadLog.MediaType.IMAGE, sanitizedFolderName,
                            originalFilename, file.getSize(), targetPath.toString(),
                            UploadStatus.COMPLETED, checksum);

                    String relativePath = "/VRimage/" + username + "/" + sanitizedFolderName + "/" + originalFilename;

                    fileResult.put("success", true);
                    fileResult.put("message", "上传成功");
                    fileResult.put("url", relativePath);
                    successCount++;
                    log.info("文件上传成功（保留原始文件名）: {}, 保存路径: {}", originalFilename, relativePath);

                } catch (Exception e) {
                    log.error("文件上传失败: {}", file.getOriginalFilename(), e);
                    fileResult.put("success", false);
                    fileResult.put("message", "上传失败：" + e.getMessage());
                    failCount++;
                    saveUploadLog(userId, UploadLog.MediaType.IMAGE, sanitizedFolderName,
                            file.getOriginalFilename(), file.getSize(), null,
                            UploadStatus.FAILED, e.getMessage());
                }

                results.add(fileResult);
            }

            response.put("success", true);
            response.put("message", String.format("批量上传完成：成功 %d 个，失败 %d 个", successCount, failCount));
            response.put("data", Map.of(
                    "folderName", sanitizedFolderName,
                    "totalFiles", files.size(),
                    "successCount", successCount,
                    "failCount", failCount,
                    "totalSize", totalSize,
                    "results", results
            ));

            log.info("=== VR图片批量上传完成 ===");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("VR图片批量上传失败", e);
            response.put("success", false);
            response.put("message", "批量上传失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @PostMapping("/vr-video-batch")
    public ResponseEntity<Map<String, Object>> uploadVrVideoBatch(
            HttpServletRequest request,
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "folderName", required = false) String folderName) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== VR视频批量上传开始 ===");

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            if (folderName == null || folderName.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "请先创建文件夹，然后再上传文件");
                return ResponseEntity.badRequest().body(response);
            }

            String sanitizedFolderName = sanitizeBatchFolderName(folderName);
            if (sanitizedFolderName.isEmpty()) {
                response.put("success", false);
                response.put("message", "文件夹名称格式不正确");
                return ResponseEntity.badRequest().body(response);
            }

            Path targetDir = Paths.get(vrvideoBasePath, username, sanitizedFolderName).toAbsolutePath().normalize();

            if (!Files.exists(targetDir)) {
                response.put("success", false);
                response.put("message", "文件夹不存在，请先创建文件夹");
                return ResponseEntity.badRequest().body(response);
            }

            List<Map<String, Object>> results = new ArrayList<>();
            int successCount = 0;
            int failCount = 0;
            long totalSize = 0;

            for (int i = 0; i < files.size(); i++) {
                MultipartFile file = files.get(i);
                Map<String, Object> fileResult = new HashMap<>();
                fileResult.put("index", i);
                fileResult.put("filename", file.getOriginalFilename());
                fileResult.put("size", file.getSize());

                try {
                    if (file.isEmpty()) {
                        fileResult.put("success", false);
                        fileResult.put("message", "文件为空");
                        failCount++;
                        results.add(fileResult);
                        continue;
                    }

                    totalSize += file.getSize();

                    String originalFilename = file.getOriginalFilename();
                    byte[] fileBytes = null;
                    try {
                        fileBytes = file.getBytes();
                    } catch (IOException e) {
                        fileResult.put("success", false);
                        fileResult.put("message", "读取文件内容失败");
                        failCount++;
                        results.add(fileResult);
                        continue;
                    }

                    String extension = getFileExtension(originalFilename);
                    Path targetPath = targetDir.resolve(originalFilename);

                    if (Files.exists(targetPath)) {
                        log.warn("视频批量上传跳过 - 文件已存在: {}", targetPath);
                        log.debug("视频文件扩展名: {}", extension);
                        fileResult.put("success", false);
                        fileResult.put("message", "同名文件已存在：" + originalFilename);
                        failCount++;
                        results.add(fileResult);
                        saveUploadLog(userId, UploadLog.MediaType.VIDEO, sanitizedFolderName,
                                originalFilename, file.getSize(), null,
                                UploadStatus.FAILED, "同名文件已存在");
                        continue;
                    }

                    file.transferTo(targetPath.toFile());

                    String checksum = fileBytes != null ? calculateMD5(fileBytes) : null;
                    saveUploadLog(userId, UploadLog.MediaType.VIDEO, sanitizedFolderName,
                            originalFilename, file.getSize(), targetPath.toString(),
                            UploadStatus.COMPLETED, checksum);

                    String relativePath = "/VRvideo/" + username + "/" + sanitizedFolderName + "/" + originalFilename;

                    fileResult.put("success", true);
                    fileResult.put("message", "上传成功");
                    fileResult.put("url", relativePath);
                    successCount++;
                    log.info("视频上传成功（保留原始文件名）: {}, 保存路径: {}", originalFilename, relativePath);

                } catch (Exception e) {
                    fileResult.put("success", false);
                    fileResult.put("message", "上传失败：" + e.getMessage());
                    failCount++;
                    saveUploadLog(userId, UploadLog.MediaType.VIDEO, sanitizedFolderName,
                            file.getOriginalFilename(), file.getSize(), null,
                            UploadStatus.FAILED, e.getMessage());
                }

                results.add(fileResult);
            }

            response.put("success", true);
            response.put("message", String.format("批量上传完成：成功 %d 个，失败 %d 个", successCount, failCount));
            response.put("data", Map.of(
                    "folderName", sanitizedFolderName,
                    "totalFiles", files.size(),
                    "successCount", successCount,
                    "failCount", failCount,
                    "totalSize", totalSize,
                    "results", results
            ));

            log.info("=== VR视频批量上传完成 ===");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("VR视频批量上传失败", e);
            response.put("success", false);
            response.put("message", "批量上传失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private static final long CHUNK_SIZE = 5 * 1024 * 1024;

    @PostMapping("/video-chunk")
    public ResponseEntity<Map<String, Object>> uploadVideoChunk(
            HttpServletRequest request,
            @RequestParam("file") MultipartFile file,
            @RequestParam("folderName") String folderName,
            @RequestParam("filename") String filename,
            @RequestParam("chunkIndex") int chunkIndex,
            @RequestParam("totalChunks") int totalChunks,
            @RequestParam("fileSize") long fileSize,
            @RequestParam(value = "uuidFilename", required = false) String uuidFilenameParam) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== 视频分片上传开始 ===");
            log.info("filename: {}, chunkIndex: {}, totalChunks: {}, fileSize: {}", 
                    filename, chunkIndex, totalChunks, fileSize);

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            if (file.isEmpty()) {
                response.put("success", false);
                response.put("message", "分片文件为空");
                return ResponseEntity.badRequest().body(response);
            }

            String sanitizedFolderName = sanitizeBatchFolderName(folderName);
            if (sanitizedFolderName.isEmpty()) {
                response.put("success", false);
                response.put("message", "文件夹名称格式不正确");
                return ResponseEntity.badRequest().body(response);
            }

            Path targetDir = Paths.get(vrvideoBasePath, username, sanitizedFolderName).toAbsolutePath().normalize();
            if (!Files.exists(targetDir)) {
                response.put("success", false);
                response.put("message", "文件夹不存在，请先创建文件夹");
                return ResponseEntity.badRequest().body(response);
            }

            String extension = getFileExtension(filename);
            String chunkSessionId = (uuidFilenameParam != null && !uuidFilenameParam.trim().isEmpty())
                    ? uuidFilenameParam
                    : UUID.randomUUID().toString() + extension;

            Path targetPath = targetDir.resolve(filename);

            if (Files.exists(targetPath)) {
                log.warn("视频分片上传失败 - 最终文件已存在: {}", targetPath);
                response.put("success", false);
                response.put("message", "同名文件已存在：" + filename + "，请重命名后上传或删除原文件");
                return ResponseEntity.badRequest().body(response);
            }

            Path tempDir = targetDir.resolve("chunks_" + chunkSessionId);
            Files.createDirectories(tempDir);

            Path chunkPath = tempDir.resolve("chunk_" + chunkIndex);
            file.transferTo(chunkPath.toFile());
            log.info("分片保存成功: {}", chunkPath);

            File[] chunkFiles = tempDir.toFile().listFiles((dir, name) -> name.startsWith("chunk_"));
            int uploadedChunks = chunkFiles != null ? chunkFiles.length : 0;

            boolean isComplete = uploadedChunks >= totalChunks;
            long uploadedSize = uploadedChunks * CHUNK_SIZE;
            if (isComplete && uploadedSize > fileSize) {
                uploadedSize = fileSize;
            }

            if (isComplete) {
                mergeChunks(tempDir, targetPath, totalChunks);
                Files.delete(tempDir);
                log.info("分片合并完成（保留原始文件名）: {}", targetPath);

                String checksum = calculateMD5(Files.readAllBytes(targetPath));
                saveUploadLog(userId, UploadLog.MediaType.VIDEO, sanitizedFolderName,
                        filename, fileSize, targetPath.toString(),
                        UploadStatus.COMPLETED, checksum);

                String relativePath = "/VRvideo/" + username + "/" + sanitizedFolderName + "/" + filename;
                response.put("success", true);
                response.put("message", "上传完成");
                response.put("data", Map.of(
                        "filename", filename,
                        "path", targetPath.toString(),
                        "url", relativePath,
                        "size", fileSize,
                        "checksum", checksum
                ));
            } else {
                response.put("success", true);
                response.put("message", "分片上传成功");
                response.put("data", Map.of(
                        "chunkIndex", chunkIndex,
                        "uploadedChunks", uploadedChunks,
                        "totalChunks", totalChunks,
                        "uploadedSize", uploadedSize,
                        "fileSize", fileSize,
                        "uuidFilename", chunkSessionId
                ));
            }

            log.info("=== 视频分片上传完成 ===");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("视频分片上传失败", e);
            response.put("success", false);
            response.put("message", "分片上传失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/video-chunk-status")
    public ResponseEntity<Map<String, Object>> getVideoChunkStatus(
            HttpServletRequest request,
            @RequestParam("folderName") String folderName,
            @RequestParam("filename") String filename,
            @RequestParam("fileSize") long fileSize,
            @RequestParam(value = "uuidFilename", required = false) String uuidFilenameParam) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== 查询视频分片上传状态 ===");
            log.info("filename: {}, fileSize: {}", filename, fileSize);

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String sanitizedFolderName = sanitizeBatchFolderName(folderName);
            if (sanitizedFolderName.isEmpty()) {
                response.put("success", false);
                response.put("message", "文件夹名称格式不正确");
                return ResponseEntity.badRequest().body(response);
            }

            Path targetDir = Paths.get(vrvideoBasePath, username, sanitizedFolderName).toAbsolutePath().normalize();

            String extension = getFileExtension(filename);
            String chunkSessionId = (uuidFilenameParam != null && !uuidFilenameParam.trim().isEmpty())
                    ? uuidFilenameParam
                    : UUID.randomUUID().toString() + extension;
            Path tempDir = targetDir.resolve("chunks_" + chunkSessionId);

            if (!Files.exists(tempDir)) {
                response.put("success", true);
                response.put("data", Map.of(
                        "uploadedChunks", 0,
                        "totalChunks", (int) Math.ceil((double) fileSize / CHUNK_SIZE),
                        "uploadedSize", 0,
                        "fileSize", fileSize,
                        "uuidFilename", chunkSessionId
                ));
                return ResponseEntity.ok(response);
            }

            File[] chunkFiles = tempDir.toFile().listFiles((dir, name) -> name.startsWith("chunk_"));
            int uploadedChunks = chunkFiles != null ? chunkFiles.length : 0;
            long uploadedSize = uploadedChunks * CHUNK_SIZE;
            int totalChunks = (int) Math.ceil((double) fileSize / CHUNK_SIZE);

            response.put("success", true);
            response.put("data", Map.of(
                    "uploadedChunks", uploadedChunks,
                    "totalChunks", totalChunks,
                    "uploadedSize", uploadedSize,
                    "fileSize", fileSize,
                    "uuidFilename", chunkSessionId
            ));

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("查询视频分片上传状态失败", e);
            response.put("success", false);
            response.put("message", "查询状态失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private void mergeChunks(Path tempDir, Path targetPath, int totalChunks) throws IOException {
        try (OutputStream os = new FileOutputStream(targetPath.toFile())) {
            for (int i = 0; i < totalChunks; i++) {
                Path chunkPath = tempDir.resolve("chunk_" + i);
                if (Files.exists(chunkPath)) {
                    byte[] chunkData = Files.readAllBytes(chunkPath);
                    os.write(chunkData);
                    Files.delete(chunkPath);
                }
            }
        }
    }

    @GetMapping("/upload-logs")
    public ResponseEntity<Map<String, Object>> getUploadLogs(
            HttpServletRequest request,
            @RequestParam(value = "mediaType", required = false) String mediaTypeStr) {

        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            Long userId = extractUserId(userObj);

            if (userId == null) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            List<UploadLog> logs;
            if (mediaTypeStr != null && !mediaTypeStr.isEmpty()) {
                UploadLog.MediaType mediaType = UploadLog.MediaType.valueOf(mediaTypeStr.toUpperCase());
                logs = uploadLogRepository.findByUserIdAndMediaType(userId, mediaType);
            } else {
                logs = uploadLogRepository.findByUserId(userId);
            }

            List<Map<String, Object>> logList = new ArrayList<>();
            for (UploadLog log : logs) {
                logList.add(Map.of(
                        "id", log.getId(),
                        "folderName", log.getFolderName(),
                        "fileName", log.getFileName(),
                        "fileSize", log.getFileSize(),
                        "status", log.getStatus().name(),
                        "uploadTime", log.getUploadTime().toString(),
                        "completeTime", log.getCompleteTime() != null ? log.getCompleteTime().toString() : null,
                        "errorMessage", log.getErrorMessage()
                ));
            }

            response.put("success", true);
            response.put("data", logList);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取上传日志失败", e);
            response.put("success", false);
            response.put("message", "获取上传日志失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private void saveUploadLog(Long userId, UploadLog.MediaType mediaType, String folderName,
                               String fileName, Long fileSize, String filePath,
                               UploadStatus status, String errorMessage) {
        try {
            UploadLog logEntry = new UploadLog();
            logEntry.setUserId(userId);
            logEntry.setMediaType(mediaType);
            logEntry.setFolderName(folderName);
            logEntry.setFileName(fileName);
            logEntry.setFileSize(fileSize);
            logEntry.setFilePath(filePath);
            logEntry.setStatus(status);
            logEntry.setUploadTime(LocalDateTime.now());
            if (status == UploadStatus.COMPLETED) {
                logEntry.setCompleteTime(LocalDateTime.now());
            }
            logEntry.setErrorMessage(errorMessage);
            uploadLogRepository.save(logEntry);
            log.info("上传日志已保存 - userId: {}, mediaType: {}, fileName: {}, status: {}",
                    userId, mediaType, fileName, status);
        } catch (Exception e) {
            log.error("保存上传日志失败", e);
        }
    }

    private String sanitizeBatchFolderName(String folderName) {
        if (folderName == null) {
            return "";
        }
        folderName = folderName.trim();
        if (folderName.isEmpty()) {
            return "";
        }
        if (folderName.length() < 3) {
            return "";
        }
        if (folderName.length() > 50) {
            folderName = folderName.substring(0, 50);
        }
        if (folderName.contains("..") || folderName.contains("/") || folderName.contains("\\")) {
            return "";
        }
        return folderName;
    }

    private String calculateMD5(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            log.error("MD5计算失败", e);
            return null;
        }
    }

    @GetMapping("/list-folders")
    public ResponseEntity<Map<String, Object>> listFolders(
            HttpServletRequest request,
            @RequestParam("mediaType") String mediaTypeStr) {

        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            UploadLog.MediaType mediaType;
            String basePath;
            try {
                mediaType = UploadLog.MediaType.valueOf(mediaTypeStr.toUpperCase());
                basePath = mediaType == UploadLog.MediaType.IMAGE ? vrimageBasePath : vrvideoBasePath;
            } catch (IllegalArgumentException e) {
                response.put("success", false);
                response.put("message", "无效的媒体类型");
                return ResponseEntity.badRequest().body(response);
            }

            response.put("success", true);
            response.put("data", listFoldersForUser(username, basePath, mediaTypeStr.toLowerCase()));
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取文件夹列表失败", e);
            response.put("success", false);
            response.put("message", "获取文件夹列表失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/list-all-folders")
    public ResponseEntity<Map<String, Object>> listAllFolders(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Map<String, Object> data = new HashMap<>();
            data.put("images", listFoldersForUser(username, vrimageBasePath, "image"));
            data.put("videos", listFoldersForUser(username, vrvideoBasePath, "video"));

            response.put("success", true);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取所有文件夹列表失败", e);
            response.put("success", false);
            response.put("message", "获取文件夹列表失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private List<Map<String, Object>> listFoldersForUser(String username, String basePath, String mediaType) {
        List<Map<String, Object>> folders = new ArrayList<>();

        try {
            Path userDir = Paths.get(basePath, username).toAbsolutePath().normalize();
            if (!Files.exists(userDir)) {
                return folders;
            }

            try (Stream<Path> paths = Files.list(userDir)) {
                paths.filter(Files::isDirectory)
                        .forEach(folderPath -> {
                            try {
                                String folderName = folderPath.getFileName().toString();
                                Map<String, Object> folderInfo = new HashMap<>();
                                folderInfo.put("name", folderName);
                                folderInfo.put("mediaType", mediaType);

                                List<Map<String, Object>> files = new ArrayList<>();
                                long[] totalSize = {0};

                                try (Stream<Path> filePaths = Files.list(folderPath)) {
                                    filePaths.filter(Files::isRegularFile)
                                            .forEach(filePath -> {
                                                try {
                                                    String fileName = filePath.getFileName().toString();
                                                    long fileSize = Files.size(filePath);
                                                    long lastModified = Files.getLastModifiedTime(filePath).toMillis();
                                                    totalSize[0] += fileSize;

                                                    Map<String, Object> fileInfo = new HashMap<>();
                                                    fileInfo.put("name", fileName);
                                                    fileInfo.put("size", fileSize);
                                                    fileInfo.put("lastModified", lastModified);
                                                    fileInfo.put("url", "/VR" + mediaType + "/" + username + "/" + folderName + "/" + fileName);
                                                    fileInfo.put("extension", fileName.substring(fileName.lastIndexOf(".") + 1).toLowerCase());
                                                    fileInfo.put("type", mediaType);

                                                    files.add(fileInfo);
                                                } catch (IOException e) {
                                                    log.warn("读取文件信息失败: {}", filePath, e);
                                                }
                                            });
                                }

                                folderInfo.put("files", files);
                                folderInfo.put("fileCount", files.size());
                                folderInfo.put("totalSize", totalSize[0]);

                                folders.add(folderInfo);
                            } catch (IOException e) {
                                log.warn("读取文件夹信息失败: {}", folderPath, e);
                            }
                        });
            }
        } catch (IOException e) {
            log.warn("读取用户目录失败: {}", username, e);
        }

        return folders;
    }

    @GetMapping("/media-stats")
    public ResponseEntity<Map<String, Object>> getMediaStats(
            HttpServletRequest request,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize,
            @RequestParam(value = "mediaType", defaultValue = "all") String mediaType) {
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Map<String, Object> stats = new HashMap<>();

            List<Map<String, Object>> allFiles = new ArrayList<>();
            long imageCount = 0;
            long imageTotalSize = 0;
            long videoCount = 0;
            long videoTotalSize = 0;

            if (mediaType.equals("all") || mediaType.equals("image")) {
                Map<String, Object> imageStats = collectMediaStats(username, vrimageBasePath, "image");
                imageCount = (Long) imageStats.get("count");
                imageTotalSize = (Long) imageStats.get("totalSize");
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> imageFiles = (List<Map<String, Object>>) imageStats.get("files");
                allFiles.addAll(imageFiles);
            }

            if (mediaType.equals("all") || mediaType.equals("video")) {
                Map<String, Object> videoStats = collectMediaStats(username, vrvideoBasePath, "video");
                videoCount = (Long) videoStats.get("count");
                videoTotalSize = (Long) videoStats.get("totalSize");
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> videoFiles = (List<Map<String, Object>>) videoStats.get("files");
                allFiles.addAll(videoFiles);
            }

            allFiles.sort((a, b) -> Long.compare((Long) b.get("lastModified"), (Long) a.get("lastModified")));

            int totalElements = allFiles.size();
            int totalPages = (int) Math.ceil((double) totalElements / pageSize);
            int startIndex = (page - 1) * pageSize;
            int endIndex = Math.min(startIndex + pageSize, totalElements);

            List<Map<String, Object>> pageFiles = startIndex < totalElements 
                    ? allFiles.subList(startIndex, endIndex) 
                    : new ArrayList<>();

            stats.put("images", Map.of("count", imageCount, "totalSize", imageTotalSize));
            stats.put("videos", Map.of("count", videoCount, "totalSize", videoTotalSize));
            stats.put("totalFiles", imageCount + videoCount);
            stats.put("totalSize", imageTotalSize + videoTotalSize);
            stats.put("username", username);
            stats.put("files", pageFiles);
            stats.put("page", page);
            stats.put("pageSize", pageSize);
            stats.put("totalElements", totalElements);
            stats.put("totalPages", totalPages);

            response.put("success", true);
            response.put("data", stats);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取媒体资源统计失败", e);
            response.put("success", false);
            response.put("message", "获取媒体资源统计失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private Map<String, Object> collectMediaStats(String username, String basePath, String mediaType) {
        Map<String, Object> stats = new HashMap<>();
        List<Map<String, Object>> files = Collections.synchronizedList(new ArrayList<>());
        long[] totalSize = {0};
        int[] count = {0};

        try {
            Path userDir = Paths.get(basePath, username).toAbsolutePath().normalize();
            if (Files.exists(userDir)) {
                try (Stream<Path> folderPaths = Files.list(userDir)) {
                    folderPaths.filter(Files::isDirectory).forEach(folderPath -> {
                        String folderName = folderPath.getFileName().toString();
                        try (Stream<Path> filePaths = Files.list(folderPath)) {
                            filePaths.filter(Files::isRegularFile).forEach(filePath -> {
                                try {
                                    String fileName = filePath.getFileName().toString();
                                    long fileSize = Files.size(filePath);
                                    long lastModified = Files.getLastModifiedTime(filePath).toMillis();
                                    
                                    synchronized (totalSize) {
                                        totalSize[0] += fileSize;
                                        count[0]++;
                                    }

                                    Map<String, Object> fileInfo = new HashMap<>();
                                    fileInfo.put("name", fileName);
                                    fileInfo.put("size", fileSize);
                                    fileInfo.put("lastModified", lastModified);
                                    fileInfo.put("url", "/VR" + mediaType + "/" + username + "/" + folderName + "/" + fileName);
                                    fileInfo.put("extension", fileName.substring(fileName.lastIndexOf(".") + 1).toLowerCase());
                                    fileInfo.put("folder", folderName);
                                    fileInfo.put("type", mediaType);

                                    files.add(fileInfo);
                                } catch (IOException e) {
                                    log.warn("读取文件信息失败: {}", filePath, e);
                                }
                            });
                        } catch (IOException e) {
                            log.warn("读取文件夹失败: {}", folderPath, e);
                        }
                    });
                }
            }
        } catch (IOException e) {
            log.warn("读取用户目录失败: {}", username, e);
        }

        stats.put("count", (long) count[0]);
        stats.put("totalSize", totalSize[0]);
        stats.put("files", new ArrayList<>(files));

        return stats;
    }

    private boolean isConnectionAborted(IOException e) {
        String message = e.getMessage();
        if (message == null) {
            return false;
        }
        return message.contains("中止了一个已建立的连接") 
                || message.contains("Connection aborted")
                || message.contains("Broken pipe")
                || message.contains("reset by peer")
                || e instanceof java.net.SocketException;
    }

    @GetMapping("/vrimage-folder-tree")
    public ResponseEntity<Map<String, Object>> getVrImageFolderTree(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Path userDir = Paths.get(vrimageBasePath, username).toAbsolutePath().normalize();
            
            if (!Files.exists(userDir)) {
                response.put("success", true);
                response.put("data", new ArrayList<>());
                return ResponseEntity.ok(response);
            }

            List<Map<String, Object>> folderTree = buildFolderTree(userDir, username, "");
            
            response.put("success", true);
            response.put("data", folderTree);
            
            log.info("获取VR图片文件夹树成功 - 用户: {}, 文件夹数量: {}", username, folderTree.size());
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取VR图片文件夹树失败", e);
            response.put("success", false);
            response.put("message", "获取文件夹树失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/vrvideo-folder-tree")
    public ResponseEntity<Map<String, Object>> getVrVideoFolderTree(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Path userDir = Paths.get(vrvideoBasePath, username).toAbsolutePath().normalize();
            
            if (!Files.exists(userDir)) {
                response.put("success", true);
                response.put("data", new ArrayList<>());
                return ResponseEntity.ok(response);
            }

            List<Map<String, Object>> folderTree = buildFolderTree(userDir, username, "");
            
            response.put("success", true);
            response.put("data", folderTree);
            
            log.info("获取VR视频文件夹树成功 - 用户: {}, 文件夹数量: {}", username, folderTree.size());
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取VR视频文件夹树失败", e);
            response.put("success", false);
            response.put("message", "获取文件夹树失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/vrvideo-folder-images")
    public ResponseEntity<Map<String, Object>> getVrVideoFolderImages(
            HttpServletRequest request,
            @RequestParam("folder") String folderPath) {
        
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            if (folderPath == null || folderPath.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "文件夹路径不能为空");
                return ResponseEntity.badRequest().body(response);
            }

            if (folderPath.contains("..") || folderPath.contains("/..") || folderPath.contains("\\..")) {
                response.put("success", false);
                response.put("message", "非法的文件夹路径");
                return ResponseEntity.badRequest().body(response);
            }

            Path fullPath = Paths.get(vrvideoBasePath, username, folderPath).toAbsolutePath().normalize();
            
            if (!fullPath.startsWith(Paths.get(vrvideoBasePath, username).toAbsolutePath().normalize())) {
                response.put("success", false);
                response.put("message", "无权访问该文件夹");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            if (!Files.exists(fullPath) || !Files.isDirectory(fullPath)) {
                response.put("success", true);
                response.put("data", new ArrayList<>());
                return ResponseEntity.ok(response);
            }

            List<Map<String, Object>> videos = new ArrayList<>();
            Set<String> validExtensions = Set.of("mp4", "mov", "webm", "avi", "mkv");

            try (Stream<Path> paths = Files.list(fullPath)) {
                paths.filter(Files::isRegularFile)
                        .filter(p -> {
                            String ext = p.getFileName().toString().toLowerCase();
                            return validExtensions.stream().anyMatch(ext::endsWith);
                        })
                        .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                        .forEach(filePath -> {
                            try {
                                String fileName = filePath.getFileName().toString();
                                String url = "/VRvideo/" + URLEncoder.encode(username, "UTF-8") + "/" + URLEncoder.encode(folderPath, "UTF-8") + "/" + URLEncoder.encode(fileName, "UTF-8");
                                
                                String thumbnailUrl = null;
                                
                                Path thumbDir = fullPath.resolve(".thumbnails");
                                String thumbFileName = "thumb_" + fileName.substring(0, fileName.lastIndexOf('.')) + ".jpg";
                                if (Files.exists(thumbDir.resolve(thumbFileName))) {
                                    thumbnailUrl = "/VRvideo/" + URLEncoder.encode(username, "UTF-8") + "/" + URLEncoder.encode(folderPath, "UTF-8") + "/.thumbnails/" + URLEncoder.encode(thumbFileName, "UTF-8");
                                }

                                Map<String, Object> videoInfo = new HashMap<>();
                                videoInfo.put("name", fileName);
                                videoInfo.put("url", url);
                                videoInfo.put("path", filePath.toString());
                                videoInfo.put("thumbnailUrl", thumbnailUrl);
                                videoInfo.put("size", Files.size(filePath));
                                
                                videos.add(videoInfo);
                            } catch (IOException e) {
                                log.warn("读取视频信息失败: {}", filePath, e);
                            }
                        });
            }

            response.put("success", true);
            response.put("data", videos);
            response.put("count", videos.size());

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取视频列表失败", e);
            response.put("success", false);
            response.put("message", "获取视频列表失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private List<Map<String, Object>> buildFolderTree(Path dir, String username, String parentPath) throws IOException {
        List<Map<String, Object>> folders = new ArrayList<>();

        try (Stream<Path> paths = Files.list(dir)) {
            List<Path> subDirs = paths.filter(Files::isDirectory)
                    .filter(p -> !p.getFileName().toString().startsWith("."))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .collect(Collectors.toList());

            for (Path subDir : subDirs) {
                String folderName = subDir.getFileName().toString();
                String relativePath = parentPath.isEmpty() ? folderName : parentPath + "/" + folderName;

                Map<String, Object> folderInfo = new HashMap<>();
                folderInfo.put("name", folderName);
                folderInfo.put("path", relativePath);

                List<Map<String, Object>> children = buildFolderTree(subDir, username, relativePath);
                if (!children.isEmpty()) {
                    folderInfo.put("children", children);
                }

                folders.add(folderInfo);
            }
        }

        return folders;
    }

    @GetMapping("/vr-projects")
    public ResponseEntity<Map<String, Object>> getVrProjects(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Path userDir = Paths.get(vrimageBasePath, username).toAbsolutePath().normalize();
            List<Map<String, Object>> projects = collectPanoProjects(userDir, username, "image");

            projects.sort((a, b) -> Long.compare((Long) b.get("lastModified"), (Long) a.get("lastModified")));

            response.put("success", true);
            response.put("data", projects);
            response.put("count", projects.size());

            log.info("获取VR漫游项目列表成功 - 用户: {}, 项目数量: {}", username, projects.size());
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取VR漫游项目列表失败", e);
            response.put("success", false);
            response.put("message", "获取漫游项目列表失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/vr-video-projects")
    public ResponseEntity<Map<String, Object>> getVrVideoProjects(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Path userDir = Paths.get(vrvideoBasePath, username).toAbsolutePath().normalize();
            List<Map<String, Object>> projects = collectPanoProjects(userDir, username, "video");

            projects.sort((a, b) -> Long.compare((Long) b.get("lastModified"), (Long) a.get("lastModified")));

            response.put("success", true);
            response.put("data", projects);
            response.put("count", projects.size());

            log.info("获取VR视频漫游项目列表成功 - 用户: {}, 项目数量: {}", username, projects.size());
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取VR视频漫游项目列表失败", e);
            response.put("success", false);
            response.put("message", "获取视频漫游项目列表失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 收集指定用户目录下的漫游项目（第三级目录名称，并查找tour.html）
     * 目录结构：VRimage/username/folderName/projectName/tour.html
     * 一级目录：username
     * 二级目录：folderName（用户上传时创建的目录）
     * 三级目录：projectName（漫游项目名称）
     * @param userDir 用户目录（VRimage/username 或 VRvideo/username）
     * @param username 用户名
     * @param type 类型（image/video）
     * @return 项目列表
     */
    private List<Map<String, Object>> collectPanoProjects(Path userDir, String username, String type) throws IOException {
        List<Map<String, Object>> projects = new ArrayList<>();

        if (!Files.exists(userDir)) {
            return projects;
        }

        String urlPrefix = type.equals("image") ? "/VRimage/" : "/VRvideo/";

        try (Stream<Path> level2Dirs = Files.list(userDir)) {
            level2Dirs.filter(Files::isDirectory)
                    .forEach(level2Dir -> {
                        String folderName = level2Dir.getFileName().toString();
                        Path tourHtmlAtLevel2 = level2Dir.resolve("tour.html");
                        
                        if (Files.exists(tourHtmlAtLevel2)) {
                            try {
                                String encodedUsername = URLEncoder.encode(username, StandardCharsets.UTF_8.toString());
                                String encodedFolderName = URLEncoder.encode(folderName, StandardCharsets.UTF_8.toString());
                                
                                String url = urlPrefix + encodedUsername + "/" + encodedFolderName + "/tour.html";
                                long lastModified = Files.getLastModifiedTime(tourHtmlAtLevel2).toMillis();

                                Path vtourDir = level2Dir.resolve("vtour");
                                boolean hasVtour = Files.exists(vtourDir);

                                Map<String, Object> projectInfo = new HashMap<>();
                                projectInfo.put("name", folderName);
                                projectInfo.put("url", url.replace("\\", "/"));
                                projectInfo.put("relativePath", folderName);
                                projectInfo.put("lastModified", lastModified);
                                projectInfo.put("hasVtour", hasVtour);
                                projectInfo.put("folderPath", folderName);

                                projects.add(projectInfo);
                            } catch (IOException e) {
                                log.warn("读取漫游项目信息失败: {}", level2Dir, e);
                            }
                        }

                        try (Stream<Path> level3Dirs = Files.list(level2Dir)) {
                            level3Dirs.filter(Files::isDirectory)
                                    .forEach(level3Dir -> {
                                        Path tourHtml = level3Dir.resolve("tour.html");
                                        if (Files.exists(tourHtml)) {
                                            try {
                                                String projectName = level3Dir.getFileName().toString();
                                                
                                                String encodedUsername = URLEncoder.encode(username, StandardCharsets.UTF_8.toString());
                                                String encodedFolderName = URLEncoder.encode(folderName, StandardCharsets.UTF_8.toString());
                                                String encodedProjectName = URLEncoder.encode(projectName, StandardCharsets.UTF_8.toString());
                                                
                                                String url = urlPrefix + encodedUsername + "/" + encodedFolderName + "/" + encodedProjectName + "/tour.html";
                                                long lastModified = Files.getLastModifiedTime(tourHtml).toMillis();

                                                Path vtourDir = level3Dir.resolve("vtour");
                                                boolean hasVtour = Files.exists(vtourDir);

                                                Map<String, Object> projectInfo = new HashMap<>();
                                                projectInfo.put("name", projectName);
                                                projectInfo.put("url", url.replace("\\", "/"));
                                                projectInfo.put("relativePath", folderName + "/" + projectName);
                                                projectInfo.put("lastModified", lastModified);
                                                projectInfo.put("hasVtour", hasVtour);
                                                projectInfo.put("folderPath", folderName);

                                                projects.add(projectInfo);
                                            } catch (IOException e) {
                                                log.warn("读取漫游项目信息失败: {}", level3Dir, e);
                                            }
                                        }
                                    });
                        } catch (IOException e) {
                            log.warn("遍历二级目录失败: {}", level2Dir, e);
                        }
                    });
        }

        Map<String, Map<String, Object>> latestByPath = new LinkedHashMap<>();
        for (Map<String, Object> project : projects) {
            String relativePath = (String) project.get("relativePath");
            if (!latestByPath.containsKey(relativePath) ||
                    (Long) project.get("lastModified") > (Long) latestByPath.get(relativePath).get("lastModified")) {
                latestByPath.put(relativePath, project);
            }
        }

        List<Map<String, Object>> result = new ArrayList<>(latestByPath.values());
        result.sort((a, b) -> Long.compare((Long) b.get("lastModified"), (Long) a.get("lastModified")));

        return result;
    }

    @GetMapping("/vrimage-folder-images")
    public ResponseEntity<Map<String, Object>> getVrImageFolderImages(
            HttpServletRequest request,
            @RequestParam("folder") String folderPath) {
        
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            if (folderPath == null || folderPath.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "文件夹路径不能为空");
                return ResponseEntity.badRequest().body(response);
            }

            if (folderPath.contains("..") || folderPath.contains("/..") || folderPath.contains("\\..")) {
                response.put("success", false);
                response.put("message", "非法的文件夹路径");
                return ResponseEntity.badRequest().body(response);
            }

            Path fullPath = Paths.get(vrimageBasePath, username, folderPath).toAbsolutePath().normalize();
            
            if (!fullPath.startsWith(Paths.get(vrimageBasePath, username).toAbsolutePath().normalize())) {
                response.put("success", false);
                response.put("message", "无权访问该文件夹");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            if (!Files.exists(fullPath) || !Files.isDirectory(fullPath)) {
                response.put("success", true);
                response.put("data", new ArrayList<>());
                return ResponseEntity.ok(response);
            }

            List<Map<String, Object>> images = new ArrayList<>();
            Set<String> validExtensions = Set.of("jpg", "jpeg", "png", "webp");

            try (Stream<Path> paths = Files.list(fullPath)) {
                paths.filter(Files::isRegularFile)
                        .filter(p -> {
                            String ext = p.getFileName().toString().toLowerCase();
                            return validExtensions.stream().anyMatch(ext::endsWith);
                        })
                        .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                        .forEach(filePath -> {
                            try {
                                String fileName = filePath.getFileName().toString();
                                String url = "/VRimage/" + URLEncoder.encode(username, "UTF-8") + "/" + URLEncoder.encode(folderPath, "UTF-8") + "/" + URLEncoder.encode(fileName, "UTF-8");
                                
                                Path thumbDir = fullPath.resolve(".thumbnails");
                                String thumbFileName = "thumb_" + fileName;
                                String thumbnailUrl = null;
                                
                                if (Files.exists(thumbDir.resolve(thumbFileName))) {
                                    thumbnailUrl = "/VRimage/" + URLEncoder.encode(username, "UTF-8") + "/" + URLEncoder.encode(folderPath, "UTF-8") + "/.thumbnails/" + URLEncoder.encode(thumbFileName, "UTF-8");
                                }

                                Map<String, Object> imageInfo = new HashMap<>();
                                imageInfo.put("name", fileName);
                                imageInfo.put("url", url);
                                imageInfo.put("path", filePath.toString());
                                imageInfo.put("thumbnailUrl", thumbnailUrl);
                                imageInfo.put("size", Files.size(filePath));
                                
                                images.add(imageInfo);
                            } catch (IOException e) {
                                log.warn("读取图片信息失败: {}", filePath, e);
                            }
                        });
            }

            response.put("success", true);
            response.put("data", images);
            
            log.info("获取VR图片文件夹图片成功 - 用户: {}, 文件夹: {}, 图片数量: {}", username, folderPath, images.size());
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取VR图片文件夹图片失败", e);
            response.put("success", false);
            response.put("message", "获取图片失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private String getErrorWithCode(String errorCode, String message) {
        return errorCode + ": " + message;
    }

    /**
     * 获取当前用户的所有VR漫游项目列表
     */
    @GetMapping("/list-user-tours")
    public ResponseEntity<Map<String, Object>> listUserTours(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", getErrorWithCode("VR-000", "用户未登录，请重新登录"));
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", getErrorWithCode("VR-000", "无法获取用户信息"));
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Path userDir = Paths.get(vrimageBasePath, username).toAbsolutePath().normalize();
            List<Map<String, Object>> tours = new ArrayList<>();

            if (Files.exists(userDir) && Files.isDirectory(userDir)) {
                try (Stream<Path> dirs = Files.list(userDir)) {
                    dirs.filter(Files::isDirectory)
                        .forEach(folderDir -> {
                            String folderName = folderDir.getFileName().toString();
                            try (Stream<Path> subDirs = Files.list(folderDir)) {
                                subDirs.filter(Files::isDirectory)
                                    .forEach(subDir -> {
                                        Path tourHtml = subDir.resolve("tour.html");
                                        if (Files.exists(tourHtml)) {
                                            try {
                                                Map<String, Object> tourInfo = new HashMap<>();
                                                String subFolderName = subDir.getFileName().toString();
                                                tourInfo.put("folderName", folderName);
                                                tourInfo.put("tourUrl", "/VRimage/" + username + "/" + folderName + "/" + subFolderName + "/tour.html");
                                                tourInfo.put("sourcePath", folderName + "/" + subFolderName);
                                                
                                                Path metadataPath = subDir.resolve("metadata.json");
                                                if (Files.exists(metadataPath)) {
                                                    try {
                                                        Map<String, Object> metadata = new ObjectMapper().readValue(metadataPath.toFile(), new TypeReference<Map<String, Object>>() {});
                                                        tourInfo.put("title", metadata.getOrDefault("title", subFolderName));
                                                        tourInfo.put("category", metadata.getOrDefault("category", "未分类"));
                                                        tourInfo.put("tags", metadata.getOrDefault("tags", Collections.emptyList()));
                                                        tourInfo.put("createTime", metadata.getOrDefault("createTime", ""));
                                                    } catch (Exception e) {
                                                        tourInfo.put("title", subFolderName);
                                                    }
                                                } else {
                                                    tourInfo.put("title", subFolderName);
                                                    tourInfo.put("category", "未分类");
                                                    tourInfo.put("tags", Collections.emptyList());
                                                    tourInfo.put("createTime", "");
                                                }
                                                
                                                try {
                                                    long size = Files.walk(subDir)
                                                        .filter(p -> Files.isRegularFile(p))
                                                        .mapToLong(p -> {
                                                            try { return Files.size(p); } catch (IOException e) { return 0; }
                                                        })
                                                        .sum();
                                                    tourInfo.put("sizeKB", size / 1024);
                                                } catch (Exception e) {
                                                    tourInfo.put("sizeKB", 0);
                                                }
                                                
                                                tours.add(tourInfo);
                                            } catch (Exception e) {
                                                log.warn("读取漫游项目信息失败 - 目录: {}, 错误: {}", subDir, e.getMessage());
                                            }
                                        }
                                    });
                            } catch (IOException e) {
                                log.warn("读取文件夹内容失败: {}, 错误: {}", folderDir, e.getMessage());
                            }
                        });
                }
            }

            tours.sort((a, b) -> {
                String timeA = (String) a.getOrDefault("createTime", "");
                String timeB = (String) b.getOrDefault("createTime", "");
                return timeB.compareTo(timeA);
            });

            response.put("success", true);
            response.put("data", tours);
            log.info("获取用户漫游项目列表 - 用户: {}, 数量: {}", username, tours.size());
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取用户漫游项目列表失败", e);
            response.put("success", false);
            response.put("message", getErrorWithCode("VR-999", "获取漫游项目列表失败：" + e.getMessage()));
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @PostMapping("/create-vr-image-panorama")
    public ResponseEntity<Map<String, Object>> createVrImagePanorama(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            String taskId = progressTrackingService.createTask("panorama");
            
            progressTrackingService.updateProgress(taskId, 5, "验证用户身份");
            
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                progressTrackingService.markFailed(taskId, "用户未登录");
                response.put("success", false);
                response.put("message", getErrorWithCode("VR-000", "用户未登录，请重新登录"));
                progressTrackingService.cleanupTask(taskId);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                progressTrackingService.markFailed(taskId, "无法获取用户信息");
                response.put("success", false);
                response.put("message", getErrorWithCode("VR-000", "无法获取用户信息"));
                progressTrackingService.cleanupTask(taskId);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String projectName = request.getParameter("projectName");
            String folderPath = request.getParameter("folderPath");
            if (folderPath != null && !folderPath.isEmpty()) {
                try {
                    String decoded = URLDecoder.decode(folderPath, "UTF-8");
                    log.info("folderPath解码: 原始={}, 解码后={}", folderPath, decoded);
                    folderPath = decoded;
                } catch (Exception e) {
                    log.warn("folderPath解码失败，使用原始值: {}", folderPath, e);
                }
            }
            String mode = request.getParameter("mode");
            String category = request.getParameter("category");
            String tagsJson = request.getParameter("tags");
            boolean overwrite = "true".equals(request.getParameter("overwrite"));

            progressTrackingService.updateProgress(taskId, 10, "验证项目参数");
            
            if (projectName == null || projectName.trim().isEmpty()) {
                progressTrackingService.markFailed(taskId, "项目名称不能为空");
                response.put("success", false);
                response.put("message", getErrorWithCode("VR-001", "作品标题不能为空"));
                progressTrackingService.cleanupTask(taskId);
                return ResponseEntity.badRequest().body(response);
            }

            if (projectName.length() < 1 || projectName.length() > 50) {
                progressTrackingService.markFailed(taskId, "项目名称长度需在1-50个字符之间");
                response.put("success", false);
                response.put("message", getErrorWithCode("VR-002", "作品标题长度需在1-50个字符之间"));
                progressTrackingService.cleanupTask(taskId);
                return ResponseEntity.badRequest().body(response);
            }

            if (!projectName.matches("^[a-zA-Z0-9_\\u4e00-\\u9fa5]+$")) {
                progressTrackingService.markFailed(taskId, "项目名称仅支持字母、数字、下划线及中文");
                response.put("success", false);
                response.put("message", getErrorWithCode("VR-003", "作品标题仅支持字母、数字、下划线及中文"));
                progressTrackingService.cleanupTask(taskId);
                return ResponseEntity.badRequest().body(response);
            }

            if (category == null || category.trim().isEmpty()) {
                progressTrackingService.markFailed(taskId, "作品分类不能为空");
                response.put("success", false);
                response.put("message", getErrorWithCode("VR-007", "请选择作品分类"));
                progressTrackingService.cleanupTask(taskId);
                return ResponseEntity.badRequest().body(response);
            }

            // 检查是否已存在漫游项目（同步检查，避免异步执行后才发现冲突）
            if (!overwrite) {
                try {
                    String checkProjectName = sanitizeFilename(projectName);
                    Path checkBaseDir = Paths.get(vrimageBasePath, username).toAbsolutePath().normalize();
                    Path checkSourceDir;
                    if (folderPath != null && !folderPath.trim().isEmpty()) {
                        checkSourceDir = checkBaseDir.resolve(folderPath).normalize();
                    } else {
                        checkSourceDir = checkBaseDir.resolve(checkProjectName).normalize();
                    }
                    Path checkTargetDir = checkSourceDir.resolve(checkProjectName).normalize();
                    Path checkTourHtml = checkTargetDir.resolve("tour.html");
                    if (Files.exists(checkTourHtml)) {
                        log.info("检测到已有漫游项目: {}, overwrite={}", checkTourHtml, overwrite);
                        progressTrackingService.cleanupTask(taskId);
                        response.put("success", false);
                        response.put("overwriteRequired", true);
                        response.put("existingProject", true);
                        response.put("message", getErrorWithCode("VR-008", "该文件夹已存在漫游项目，是否覆盖重新生成？"));
                        response.put("existingPath", checkTargetDir.toString());
                        return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
                    }
                } catch (Exception e) {
                    log.warn("同步重复检查失败，将继续执行: {}", e.getMessage());
                }
            }

            // 验证通过，立即返回taskId，异步执行后续处理
            response.put("taskId", taskId);
            response.put("success", true);
            response.put("message", "任务已创建，正在后台处理");
            
            // 在主线程中提取所有需要的参数，避免异步线程中访问request失败
            final String finalTaskId = taskId;
            final String finalUsername = username;
            final Long finalUserId = userId;
            final String finalProjectName = projectName;
            final String finalFolderPath = folderPath;
            final String finalMode = mode;
            final String finalCategory = category;
            final String finalTagsJson = tagsJson;
            final boolean finalOverwrite = overwrite;
            final String[] fileUrls = request.getParameterValues("fileUrls[]");
            final String[] filePaths = request.getParameterValues("filePaths[]");
            
            new Thread(() -> {
                try {
                    executePanoramaCreation(finalTaskId, finalUsername, finalUserId, 
                            finalProjectName, finalFolderPath, finalMode, 
                            finalCategory, finalTagsJson, finalOverwrite, fileUrls, filePaths);
                } catch (Exception e) {
                    log.error("异步处理VR漫游项目失败", e);
                    progressTrackingService.markFailed(finalTaskId, "创建漫游项目失败：" + e.getMessage());
                }
            }, "vr-panorama-creator-" + taskId).start();
            
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("创建VR图片漫游项目失败", e);
            if (response.containsKey("taskId")) {
                progressTrackingService.markFailed(response.get("taskId").toString(), "创建漫游项目失败：" + e.getMessage());
            }
            response.put("success", false);
            response.put("message", "创建漫游项目失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 异步执行VR漫游项目创建
     */
    private static final String VR_OUTPUT_DIR_NAME = "VR图片里";

    private void executePanoramaCreation(String taskId, String username, Long userId,
            String projectName, String folderPath, String mode,
            String category, String tagsJson, boolean overwrite, String[] fileUrls, String[] filePaths) {
        log.info("开始执行VR漫游项目创建 - taskId: {}, username: {}, projectName: {}, mode: {}, overwrite: {}, fileUrls: {}", 
                taskId, username, projectName, mode, overwrite, fileUrls != null ? fileUrls.length : 0);
        
        try {
            List<String> tags = new ArrayList<>();
            if (tagsJson != null && !tagsJson.trim().isEmpty()) {
                try {
                    ObjectMapper mapper = new ObjectMapper();
                    tags = mapper.readValue(tagsJson, new TypeReference<List<String>>() {});
                    if (tags.size() > 10) {
                        progressTrackingService.markFailed(taskId, "标签数量超过限制");
                        return;
                    }
                    for (String tag : tags) {
                        if (tag.length() > 20) {
                            progressTrackingService.markFailed(taskId, "标签长度超过限制");
                            return;
                        }
                    }
                } catch (Exception e) {
                    log.warn("解析标签失败: {}", e.getMessage());
                }
            }

            String sanitizedProjectName = sanitizeFilename(projectName);

            Path baseDir = Paths.get(vrimageBasePath, username).toAbsolutePath().normalize();
            // 注意：内部操作仍用绝对路径保证正确性，仅日志/返回值输出相对路径提升可移植性
            log.info("基础目录: {}, 项目名称: {}, 清理后项目名: {}",
                    toRelativePath(baseDir), projectName, sanitizedProjectName);

            progressTrackingService.updateProgress(taskId, 3, "验证目录路径");

            Path sourceFolderDir;

            if (folderPath != null && !folderPath.trim().isEmpty()) {
                log.info("使用文件夹路径: {}", folderPath);
                if (folderPath.contains("..") || folderPath.contains("/..") || folderPath.contains("\\..")) {
                    progressTrackingService.markFailed(taskId, "非法的文件夹路径，不允许使用路径遍历");
                    return;
                }

                sourceFolderDir = baseDir.resolve(folderPath).normalize();
                log.info("解析后的源文件夹路径: {}, 是否以基础目录开头: {}",
                        toRelativePath(sourceFolderDir), sourceFolderDir.startsWith(baseDir));
                if (!sourceFolderDir.startsWith(baseDir)) {
                    progressTrackingService.markFailed(taskId, "无权访问该文件夹");
                    return;
                }

                if (!Files.exists(sourceFolderDir) || !Files.isDirectory(sourceFolderDir)) {
                    progressTrackingService.markFailed(taskId, "源文件夹不存在：" + folderPath);
                    return;
                }
            } else {
                sourceFolderDir = baseDir.resolve(sanitizedProjectName);
                if (!Files.exists(sourceFolderDir)) {
                    Files.createDirectories(sourceFolderDir);
                    log.info("创建源文件夹: {}", toRelativePath(sourceFolderDir));
                }
            }

            Path targetDir = sourceFolderDir.resolve(sanitizedProjectName).normalize();
            log.info("三级目录结构 - 用户目录: {}, 源文件夹: {}, 作品目录: {}",
                    baseDir.getFileName(), sourceFolderDir.getFileName(), sanitizedProjectName);
            log.info("最终目标目录: {}", toRelativePath(targetDir));

            Path tourHtmlPath = targetDir.resolve("tour.html");
            if (Files.exists(tourHtmlPath)) {
                if (overwrite) {
                    log.info("覆盖模式：清理已有漫游项目 - {}", toRelativePath(targetDir));
                    progressTrackingService.updateProgress(taskId, 3, "清理已有项目文件...");
                    try {
                        deleteDirectoryRecursively(targetDir);
                        log.info("已有项目已清理");
                    } catch (Exception e) {
                        log.error("清理已有项目失败: {}", e.getMessage());
                        progressTrackingService.markFailed(taskId, "清理已有项目失败：" + e.getMessage());
                        return;
                    }
                } else {
                    progressTrackingService.markFailed(taskId, "该文件夹已存在漫游项目（VR图片里目录），请选择其他文件夹或删除已有项目");
                    return;
                }
            }

            progressTrackingService.updateProgress(taskId, 5, "目录验证通过");

            List<String> imagePaths = new ArrayList<>();

            if ("library".equals(mode)) {
                log.info("使用资源库模式，fileUrls长度: {}", fileUrls != null ? fileUrls.length : 0);
                if (fileUrls == null || fileUrls.length == 0) {
                    progressTrackingService.markFailed(taskId, "请选择至少一张全景图片");
                    return;
                }

                for (int i = 0; i < fileUrls.length; i++) {
                    String url = fileUrls[i];
                    String filePath = filePaths != null && i < filePaths.length ? filePaths[i] : null;
                    log.info("处理第 {} 个文件 - url: {}, filePath: {}", i, url, filePath);

                    if (filePath != null && !filePath.isEmpty()) {
                        Path imgPath = Paths.get(filePath).toAbsolutePath().normalize();
                        if (imgPath.startsWith(baseDir) && Files.exists(imgPath)) {
                            if (isValidImageFormat(imgPath.getFileName().toString(), null)) {
                                imagePaths.add(imgPath.toString());
                            } else {
                                log.warn("文件格式不支持: {}", imgPath);
                            }
                        } else {
                            log.warn("无效的图片路径或无访问权限: {}, startsWith: {}, exists: {}", 
                                    imgPath, imgPath.startsWith(baseDir), Files.exists(imgPath));
                        }
                    } else {
                        String decodedUrl = URLDecoder.decode(url, StandardCharsets.UTF_8);
                        log.info("解码后的URL: {}", decodedUrl);
                        String prefix = "/VRimage/" + username + "/";
                        log.info("检查前缀 - startsWith: {}, expectedPrefix: {}", decodedUrl.startsWith(prefix), prefix);
                        if (decodedUrl.startsWith("/VRimage/" + username + "/")) {
                            String relativePath = decodedUrl.substring("/VRimage/".length() + username.length() + 1);
                            Path imgPath = baseDir.resolve(relativePath).normalize();
                            log.info("解析后的图片路径: {}, exists: {}", toRelativePath(imgPath), Files.exists(imgPath));
                            if (imgPath.startsWith(baseDir) && Files.exists(imgPath)) {
                                if (isValidImageFormat(imgPath.getFileName().toString(), null)) {
                                    imagePaths.add(imgPath.toString());
                                } else {
                                    log.warn("文件格式不支持: {}", imgPath);
                                }
                            } else {
                                log.warn("无效的图片路径或无访问权限: {}, startsWith: {}, exists: {}", 
                                        imgPath, imgPath.startsWith(baseDir), Files.exists(imgPath));
                            }
                        } else {
                            log.warn("URL前缀不匹配: {}", decodedUrl);
                        }
                    }
                }
            } else if ("local".equals(mode)) {
                progressTrackingService.markFailed(taskId, "本地上传模式暂不支持，请使用资源库模式");
                return;
            } else {
                progressTrackingService.markFailed(taskId, "无效的选择模式");
                return;
            }

            if (imagePaths.isEmpty()) {
                progressTrackingService.markFailed(taskId, "未找到有效的图片文件，请检查文件格式");
                return;
            }

            String krpanoPath = Paths.get("").toAbsolutePath().normalize().resolve("Tools/krpano/krpanotools.exe").toString();
            String configPath = Paths.get("").toAbsolutePath().normalize().resolve("Tools/krpano/templates/vtour-multires.config").toString();

            if (!Files.exists(Paths.get(krpanoPath))) {
                log.warn("krpanotools.exe 未找到: {}", krpanoPath);
                progressTrackingService.markFailed(taskId, "未找到 krpanotools.exe，请确保已安装 krpano");
                return;
            }

            // —— 先生成VR图片漫游：直接在sourceFolderDir运行简化版makepano ——
            progressTrackingService.updateProgress(taskId, 15, "准备生成VR漫游");

            List<String> commandArgs = new ArrayList<>();
            commandArgs.add(krpanoPath);
            commandArgs.add("makepano");
            commandArgs.add("-config=" + configPath);
            // 直接传图片的绝对路径，不使用-htmlpath/-xmlpath/-tilepath等-path参数
            for (String imgPath : imagePaths) {
                commandArgs.add(Paths.get(imgPath).toAbsolutePath().normalize().toString().replace("\\", "/"));
            }

            progressTrackingService.updateProgress(taskId, 35, "启动krpanotools处理");
            log.info("执行krpanotools命令(工作目录: {}): {}", toRelativePath(sourceFolderDir), commandArgs);

            ProcessBuilder processBuilder = new ProcessBuilder(commandArgs);
            processBuilder.redirectErrorStream(true);
            processBuilder.directory(sourceFolderDir.toFile());

            Process process = processBuilder.start();

            StringBuilder output = new StringBuilder();
            int processedCount = 0;
            boolean doneDetected = false;
            int totalImagesToProcess = imagePaths.size();
            long startTime = System.currentTimeMillis();
            final long TIMEOUT_SECONDS = 300;
            // 注意: krpano 配置 vtour-multires.config 中 htmlpath=%INPUTPATH%/vtour/tour.html
            // 即 tour.html 默认生成在 vtour 子目录内,而不是工作目录根下
            Path generatedVtourDir = sourceFolderDir.resolve("vtour");
            Path generatedTourHtml = generatedVtourDir.resolve("tour.html");

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream(), "GBK"))) {
                String line;
                long waitTime = 0;
                long lastProgressUpdate = System.currentTimeMillis();
                int currentSimProgress = 35;
                while (waitTime < TIMEOUT_SECONDS) {
                    if (reader.ready()) {
                        line = reader.readLine();
                        if (line == null) break;
                        output.append(line).append("\n");
                        if (line.contains("Processing")) {
                            processedCount++;
                            int progress = 35 + (int)(processedCount * 50.0 / totalImagesToProcess);
                            progressTrackingService.updateProgress(taskId, Math.min(progress, 85), "正在处理第 " + processedCount + " 张全景图（共 " + totalImagesToProcess + " 张）");
                        }
                        if (line.contains("Done")) {
                            doneDetected = true;
                            progressTrackingService.updateProgress(taskId, 85, "全景图处理完成，正在生成漫游文件...");
                        }
                    } else {
                        Thread.sleep(1000);
                        waitTime++;

                        long now = System.currentTimeMillis();
                        if (now - lastProgressUpdate >= 3000 && !doneDetected) {
                            lastProgressUpdate = now;
                            int estimatedProgress = Math.min(35 + (int)((waitTime * 50.0) / TIMEOUT_SECONDS * totalImagesToProcess), 84);
                            if (estimatedProgress > currentSimProgress) {
                                currentSimProgress = estimatedProgress;
                                String[] stages = {"正在初始化处理环境...", "正在加载全景图...", "正在优化图片质量...", "正在生成立方体贴图...", "正在压缩纹理...", "正在构建漫游结构..."};
                                String stageMsg = stages[Math.min(processedCount, stages.length - 1)];
                                progressTrackingService.updateProgress(taskId, currentSimProgress, stageMsg + "（已处理 " + processedCount + "/" + totalImagesToProcess + " 张）");
                            }
                        }

                        if (process.waitFor(1, java.util.concurrent.TimeUnit.SECONDS)) {
                            break;
                        }
                    }
                }

                if (waitTime >= TIMEOUT_SECONDS && process.isAlive()) {
                    log.error("krpanotools执行超时，强制终止进程");
                    process.destroyForcibly();
                    // 失败清理：删除可能残留的 tour.html 和 vtour
                    cleanGeneratedArtifacts(generatedTourHtml, generatedVtourDir);
                    progressTrackingService.markFailed(taskId, "krpanotools执行超时（超过300秒），请检查图片大小或重试");
                    return;
                }
            }

            int exitCode = process.waitFor();
            long duration = System.currentTimeMillis() - startTime;
            log.info("krpanotools执行完成 - 退出码: {}, 处理图片数: {}, 完成标记: {}, 耗时: {}ms, 输出: {}",
                    exitCode, processedCount, doneDetected, duration, output.toString());

            if (exitCode != 0) {
                log.error("krpanotools执行失败 - 退出码: {}, 输出: {}", exitCode, output.toString());
                cleanGeneratedArtifacts(generatedTourHtml, generatedVtourDir);

                String errorMsg = "漫游项目生成失败";
                if (output.toString().contains("file not found") || output.toString().contains("File not found")) {
                    errorMsg = "文件不存在，请检查路径和文件名拼写";
                } else if (output.toString().contains("access denied") || output.toString().contains("Access denied")) {
                    errorMsg = "权限不足，请以管理员身份运行或修改权限";
                } else if (output.toString().contains("out of memory") || output.toString().contains("Out of memory")) {
                    errorMsg = "内存不足，请关闭其他程序后重试";
                } else if (output.toString().contains("no such file") || output.toString().contains("No such file")) {
                    errorMsg = "找不到指定的文件或路径";
                } else if (output.toString().contains("invalid or bad argument")) {
                    errorMsg = "路径包含特殊字符或编码错误，请使用英文项目名称";
                }
                progressTrackingService.markFailed(taskId, errorMsg + "：" + output.toString());
                return;
            }

            if (!Files.exists(generatedTourHtml)) {
                log.error("krpanotools未生成tour.html文件，sourceFolderDir内容:");
                try {
                    Files.list(sourceFolderDir).forEach(p -> log.info("  {}", p.getFileName()));
                } catch (IOException e) {
                    log.error("列出目录失败", e);
                }
                cleanGeneratedArtifacts(generatedTourHtml, generatedVtourDir);
                progressTrackingService.markFailed(taskId, "漫游项目生成失败，未生成tour.html文件");
                return;
            }
            if (!Files.exists(generatedVtourDir.resolve("plugins")) || !Files.exists(generatedVtourDir.resolve("panos"))) {
                log.error("krpanotools未生成完整的vtour目录结构");
                cleanGeneratedArtifacts(generatedTourHtml, generatedVtourDir);
                progressTrackingService.markFailed(taskId, "漫游项目生成失败，vtour目录结构不完整");
                return;
            }

            // —— 再把vtour漫游目录重命名为作品名称 ——
            // krpano 生成的 tour.html 内部用相对路径引用同级的 tour.xml/plugins/skin/panos,
            // 因此直接重命名整个 vtour 目录即可,无需修改 tour.html 内部引用
            progressTrackingService.updateProgress(taskId, 86, "正在重命名vtour为作品名称");

            try {
                // 使用健壮的重命名方法（替代原先的 ATOMIC_MOVE，支持重试+降级复制+句柄等待）
                // moveDirectoryRobust 内部已做目标目录清理和存在性校验，这里不必重复删除
                moveDirectoryRobust(generatedVtourDir, targetDir);
                log.info("vtour目录已重命名为作品名称: {} -> {}",
                        toRelativePath(generatedVtourDir), toRelativePath(targetDir));

                // 修正 tour.html 中的资源路径（vtour/ 前缀 -> 同级引用）
                fixTourHtmlPaths(targetDir);

                // 复制 krpano 设计皮肤文件到 skin 目录（makepano 不自动生成这些文件）
                copyDesignSkinFiles(targetDir);

                progressTrackingService.updateProgress(taskId, 95, "目录重命名完成");
            } catch (IOException e) {
                log.error("重命名vtour为作品名称失败: {}", e.getMessage(), e);
                // 对外错误信息中使用相对路径输出，避免暴露绝对路径
                progressTrackingService.markFailed(taskId, "重命名漫游目录失败："
                        + toRelativePath(generatedVtourDir) + " -> "
                        + toRelativePath(targetDir) + "，原因: " + e.getMessage());
                cleanGeneratedArtifacts(generatedTourHtml, generatedVtourDir);
                if (Files.exists(targetDir)) {
                    try {
                        deleteDirectoryRecursively(targetDir);
                    } catch (IOException ignored) {
                    }
                }
                return;
            }

            progressTrackingService.updateProgress(taskId, 96, "写入元数据文件");

            try {
                Path metadataPath = targetDir.resolve("metadata.json");
                Map<String, Object> metadata = new HashMap<>();
                metadata.put("title", projectName);
                metadata.put("category", category);
                metadata.put("tags", tags);
                metadata.put("createTime", java.time.LocalDateTime.now().toString());
                metadata.put("userId", userId != null ? userId : "");
                metadata.put("username", username);
                metadata.put("projectName", projectName);

                com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                mapper.writerWithDefaultPrettyPrinter().writeValue(metadataPath.toFile(), metadata);
                log.info("元数据文件写入成功: {}", toRelativePath(metadataPath));
            } catch (Exception e) {
                log.error("写入元数据文件失败: {}", e.getMessage(), e);
                progressTrackingService.markFailed(taskId, "写入元数据文件失败：" + e.getMessage());
                return;
            }

            String projectRelativeFolder = folderPath != null && !folderPath.trim().isEmpty() ? folderPath : sanitizedProjectName;
            String projectUrl = "/VRimage/" + username + "/" + projectRelativeFolder + "/" + sanitizedProjectName + "/tour.html";

            progressTrackingService.updateProgress(taskId, 100, "漫游项目创建成功");
            // 返回给前端的路径统一使用相对路径，提升跨环境可移植性
            progressTrackingService.setTaskResult(taskId, Map.of(
                    "projectName", projectName,
                    "url", projectUrl,
                    "path", toRelativePath(targetDir),
                    "outputFolder", sanitizedProjectName,
                    "sourceFolder", projectRelativeFolder
            ));

            log.info("VR图片漫游项目创建成功 - 用户: {}, 项目名称: {}, 分类: {}, 标签: {}, 路径: {}, URL: {}",
                    username, projectName, category, tags, toRelativePath(targetDir), projectUrl);
            
        } catch (Exception e) {
            log.error("异步创建VR图片漫游项目失败", e);
            progressTrackingService.markFailed(taskId, "创建漫游项目失败：" + e.getMessage());
        }
    }

    @PostMapping("/create-vr-video-panorama")
    public ResponseEntity<Map<String, Object>> createVrVideoPanorama(HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();

        try {
            String taskId = progressTrackingService.createTask("video_panorama");
            response.put("taskId", taskId);

            progressTrackingService.updateProgress(taskId, 5, "验证用户身份");

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                progressTrackingService.markFailed(taskId, "用户未登录");
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);
            Long userId = extractUserId(userObj);

            if (username == null || username.trim().isEmpty()) {
                progressTrackingService.markFailed(taskId, "无法获取用户信息");
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String projectName = request.getParameter("projectName");
            String folderPath = request.getParameter("folderPath");
            if (folderPath != null && !folderPath.isEmpty()) {
                try {
                    String decoded = URLDecoder.decode(folderPath, "UTF-8");
                    log.info("folderPath解码: 原始={}, 解码后={}", folderPath, decoded);
                    folderPath = decoded;
                } catch (Exception e) {
                    log.warn("folderPath解码失败，使用原始值: {}", folderPath, e);
                }
            }
            String mode = request.getParameter("mode");

            progressTrackingService.updateProgress(taskId, 10, "验证项目参数");

            if (projectName == null || projectName.trim().isEmpty()) {
                progressTrackingService.markFailed(taskId, "项目名称不能为空");
                response.put("success", false);
                response.put("message", "项目名称不能为空");
                return ResponseEntity.badRequest().body(response);
            }

            if (projectName.length() < 3 || projectName.length() > 50) {
                progressTrackingService.markFailed(taskId, "项目名称长度需在3-50个字符之间");
                response.put("success", false);
                response.put("message", "项目名称长度需在3-50个字符之间");
                return ResponseEntity.badRequest().body(response);
            }

            if (!projectName.matches("^[a-zA-Z0-9_\\u4e00-\\u9fa5]+$")) {
                progressTrackingService.markFailed(taskId, "项目名称仅支持字母、数字、下划线及中文");
                response.put("success", false);
                response.put("message", "项目名称仅支持字母、数字、下划线及中文");
                return ResponseEntity.badRequest().body(response);
            }

            String sanitizedProjectName = sanitizeFilename(projectName);

            Path baseDir = Paths.get(vrvideoBasePath, username).toAbsolutePath().normalize();
            Path targetDir;

            if (folderPath != null && !folderPath.trim().isEmpty()) {
                if (folderPath.contains("..")) {
                    response.put("success", false);
                    response.put("message", "非法的文件夹路径");
                    return ResponseEntity.badRequest().body(response);
                }

                Path folderDir = baseDir.resolve(folderPath).normalize();
                if (!folderDir.startsWith(baseDir)) {
                    response.put("success", false);
                    response.put("message", "无权访问该文件夹");
                    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
                }
                targetDir = folderDir.resolve(sanitizedProjectName);
            } else {
                targetDir = baseDir.resolve(sanitizedProjectName);
            }

            if (Files.exists(targetDir)) {
                response.put("success", false);
                response.put("message", "项目名称已存在，请选择其他名称");
                return ResponseEntity.badRequest().body(response);
            }

            List<String> videoPaths = new ArrayList<>();

            if ("library".equals(mode)) {
                String[] fileUrls = request.getParameterValues("fileUrls[]");
                String[] filePaths = request.getParameterValues("filePaths[]");

                if (fileUrls == null || fileUrls.length == 0) {
                    response.put("success", false);
                    response.put("message", "请选择至少一个视频");
                    return ResponseEntity.badRequest().body(response);
                }

                for (int i = 0; i < fileUrls.length; i++) {
                    String url = fileUrls[i];
                    String filePath = filePaths != null && i < filePaths.length ? filePaths[i] : null;

                    if (filePath != null && !filePath.isEmpty()) {
                        Path vidPath = Paths.get(filePath).toAbsolutePath().normalize();
                        if (vidPath.startsWith(baseDir) && Files.exists(vidPath)) {
                            videoPaths.add(vidPath.toString());
                        }
                    } else {
                        String decodedUrl = URLDecoder.decode(url, StandardCharsets.UTF_8);
                        if (decodedUrl.startsWith("/VRvideo/" + username + "/")) {
                            String relativePath = decodedUrl.substring("/VRvideo/".length() + username.length() + 1);
                            Path vidPath = baseDir.resolve(relativePath).normalize();
                            if (vidPath.startsWith(baseDir) && Files.exists(vidPath)) {
                                videoPaths.add(vidPath.toString());
                            }
                        }
                    }
                }
            } else {
                response.put("success", false);
                response.put("message", "本地上传模式暂不支持，请使用资源库模式");
                return ResponseEntity.badRequest().body(response);
            }

            if (videoPaths.isEmpty()) {
                response.put("success", false);
                response.put("message", "未找到有效的视频文件");
                return ResponseEntity.badRequest().body(response);
            }

            progressTrackingService.updateProgress(taskId, 15, "准备复制视频文件");

            Files.createDirectories(targetDir);

            int totalVideos = videoPaths.size();
            List<String> targetVideoPaths = new ArrayList<>();

            for (int i = 0; i < totalVideos; i++) {
                Path srcPath = Paths.get(videoPaths.get(i));
                String fileName = srcPath.getFileName().toString();
                Path destPath = targetDir.resolve(fileName);
                Files.copy(srcPath, destPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                targetVideoPaths.add(destPath.toString());

                int progress = 15 + (int)((i + 1) * 30.0 / totalVideos);
                progressTrackingService.updateProgress(taskId, Math.min(progress, 45), "复制视频 " + (i + 1) + "/" + totalVideos);
            }

            progressTrackingService.updateProgress(taskId, 50, "生成漫游页面");

            StringBuilder scenesXml = new StringBuilder();
            for (int i = 0; i < targetVideoPaths.size(); i++) {
                String videoFileName = Paths.get(targetVideoPaths.get(i)).getFileName().toString();
                String videoUrl = "videos/" + videoFileName;
                scenesXml.append(String.format(
                    "    <scene name=\"scene_%d\" title=\"视频 %d\">\n" +
                    "        <view hlookat=\"0\" vlookat=\"0\" fovtype=\"DFOV\" fov=\"120\" fovmin=\"60\" fovmax=\"150\" distortion=\"0.0\" />\n" +
                    "        <preview url=\"\" />\n" +
                    "        <image>\n" +
                    "            <sphere url=\"plugin:videoplayer\" videourl=\"%s\" />\n" +
                    "        </image>\n" +
                    "    </scene>\n",
                    i + 1, i + 1, videoUrl
                ));
            }

            String tourXml = String.format(
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<krpano version=\"1.21\" title=\"%s\">\n" +
                "    <include url=\"skin/vtourskin.xml\" />\n" +
                "    <skin_settings maps=\"false\" maps_type=\"bing\" maps_bing_api_key=\"\" \n" +
                "               gyro=\"true\" titlebar=\"true\" titlebarclose=\"true\" \n" +
                "               layoutsettings=\"openviewstyle:STAGE\" />\n" +
                "\n" +
                "    <action name=\"startup\">\n" +
                "        if(startscene === null OR !scene[get(startscene)].name, set(startscene, scene_1));n" +
                "        loadscene(get(startscene), null, MERGE);\n" +
                "        if(preloadscene !== null, loadscene(get(preloadscene), null, MERGE); );\n" +
                "    </action>\n" +
                "\n" +
                "%s" +
                "</krpano>",
                projectName, scenesXml.toString()
            );

            Path tourXmlPath = targetDir.resolve("tour.xml");
            Files.write(tourXmlPath, tourXml.getBytes(StandardCharsets.UTF_8));

            Path vtourDir = targetDir.resolve("vtour");
            Path skinDir = vtourDir.resolve("skin");
            Files.createDirectories(skinDir);

            String krpanoSkinPath = Paths.get("").toAbsolutePath().normalize().resolve("Tools/krpano/templates/xml/skin").toString();
            if (Files.exists(Paths.get(krpanoSkinPath))) {
                try {
                    java.nio.file.Files.walk(Paths.get(krpanoSkinPath))
                            .forEach(source -> {
                                try {
                                    Path target = skinDir.resolve(Paths.get(krpanoSkinPath).relativize(source));
                                    if (Files.isDirectory(source)) {
                                        Files.createDirectories(target);
                                    } else {
                                        Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                                    }
                                } catch (IOException e) {
                                    log.warn("复制skin文件失败: {}", source, e);
                                }
                            });
                } catch (IOException e) {
                    log.warn("复制skin目录失败: {}", e.getMessage());
                }
            }

            String tourHtml = String.format(
                "<!DOCTYPE html>\n" +
                "<html lang=\"zh-CN\">\n" +
                "<head>\n" +
                "    <meta charset=\"utf-8\" />\n" +
                "    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0, minimum-scale=1.0, maximum-scale=1.0\" />\n" +
                "    <title>%s - VR视频漫游</title>\n" +
                "    <style>\n" +
                "        html, body { margin:0; padding:0; height:100%%; overflow:hidden; }\n" +
                "        #pano { width:100%%; height:100%%; }\n" +
                "    </style>\n" +
                "    <script src=\"skin/krpano.js\"></script>\n" +
                "</head>\n" +
                "<body>\n" +
                "    <div id=\"pano\"></div>\n" +
                "    <script>\n" +
                "        embedpano({\n" +
                "            swf: \"\", \n" +
                "            xml: \"tour.xml\", \n" +
                "            target: \"pano\", \n" +
                "            html5: \"auto\", \n" +
                "            mobilescale: 1.0, \n" +
                "            passQueryParameters: true\n" +
                "        });\n" +
                "    </script>\n" +
                "</body>\n" +
                "</html>",
                projectName
            );

            Path tourHtmlPath = targetDir.resolve("tour.html");
            Files.write(tourHtmlPath, tourHtml.getBytes(StandardCharsets.UTF_8));

            progressTrackingService.updateProgress(taskId, 90, "复制视频文件到项目目录");

            Path videosSubDir = targetDir.resolve("videos");
            Files.createDirectories(videosSubDir);
            for (String vidPath : targetVideoPaths) {
                Path src = Paths.get(vidPath);
                Path dest = videosSubDir.resolve(src.getFileName().toString());
                Files.copy(src, dest, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }

            progressTrackingService.updateProgress(taskId, 100, "视频漫游项目创建成功");

            String projectRelativePath = (folderPath != null && !folderPath.trim().isEmpty() ? folderPath + "/" : "") + sanitizedProjectName;
            String projectUrl = "/VRvideo/" + username + "/" + projectRelativePath + "/tour.html";

            response.put("success", true);
            response.put("message", "视频漫游项目创建成功");
            response.put("data", Map.of(
                    "projectName", projectName,
                    "path", targetDir.toString(),
                    "url", projectUrl,
                    "relativePath", projectRelativePath,
                    "folderPath", folderPath != null ? folderPath : "",
                    "videoCount", totalVideos
            ));

            log.info("VR视频漫游项目创建成功 - 用户: {}, 项目名称: {}, 路径: {}", username, projectName, targetDir);

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("创建VR视频漫游项目失败", e);
            if (response.containsKey("taskId")) {
                progressTrackingService.markFailed(response.get("taskId").toString(), "创建视频漫游项目失败：" + e.getMessage());
            }
            response.put("success", false);
            response.put("message", "创建视频漫游项目失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/material-library")
    public ResponseEntity<Map<String, Object>> getMaterialLibrary(
            HttpServletRequest request,
            @RequestParam(value = "mediaType", defaultValue = "image") String mediaType) {

        Map<String, Object> response = new HashMap<>();

        try {
            log.info("=== 获取素材库目录开始 ===");

            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            if (username == null || username.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "无法获取用户信息");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String basePath = mediaType.equalsIgnoreCase("video") ? vrvideoBasePath : vrimageBasePath;
            Path userDir = Paths.get(basePath, username).toAbsolutePath().normalize();

            if (!directoryService.verifyUserDirectoryAccess(username, mediaType, userDir)) {
                response.put("success", false);
                response.put("message", "非法的目录访问");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            List<Map<String, Object>> folders = new ArrayList<>();

            if (Files.exists(userDir) && Files.isDirectory(userDir)) {
                try (Stream<Path> entries = Files.list(userDir)) {
                    List<Path> dirList = entries
                            .filter(Files::isDirectory)
                            .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()))
                            .collect(Collectors.toList());

                    for (Path dir : dirList) {
                        String dirName = dir.getFileName().toString();
                        List<Map<String, Object>> images = new ArrayList<>();
                        int imageCount = 0;

                        try (Stream<Path> files = Files.list(dir)) {
                            List<Path> imgList = files
                                    .filter(Files::isRegularFile)
                                    .filter(p -> {
                                        String name = p.getFileName().toString().toLowerCase();
                                        return name.endsWith(".jpg") || name.endsWith(".jpeg")
                                                || name.endsWith(".png") || name.endsWith(".webp")
                                                || name.endsWith(".gif") || name.endsWith(".bmp");
                                    })
                                    .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()))
                                    .collect(Collectors.toList());

                            imageCount = imgList.size();

                            for (Path img : imgList) {
                                String imgName = img.getFileName().toString();
                                long imgSize = 0;
                                try {
                                    imgSize = Files.size(img);
                                } catch (IOException ignored) {
                                }

                                String encodedUsername = URLEncoder.encode(username, StandardCharsets.UTF_8.toString()).replace("+", "%20");
                                String encodedDirName = URLEncoder.encode(dirName, StandardCharsets.UTF_8.toString()).replace("+", "%20");
                                String encodedImgName = URLEncoder.encode(imgName, StandardCharsets.UTF_8.toString()).replace("+", "%20");

                                String urlPrefix = mediaType.equalsIgnoreCase("video") ? "/VRvideo/" : "/VRimage/";
                                String imgUrl = urlPrefix + encodedUsername + "/" + encodedDirName + "/" + encodedImgName;

                                // 检查缩略图是否存在
                                Path thumbDir = dir.resolve(".thumbnails");
                                String thumbFileName = "thumb_" + imgName;
                                String thumbUrl = imgUrl;
                                if (Files.exists(thumbDir.resolve(thumbFileName))) {
                                    thumbUrl = urlPrefix + encodedUsername + "/" + encodedDirName + "/.thumbnails/" + URLEncoder.encode(thumbFileName, StandardCharsets.UTF_8.toString()).replace("+", "%20");
                                }

                                Map<String, Object> imgInfo = new HashMap<>();
                                imgInfo.put("name", imgName);
                                imgInfo.put("size", imgSize);
                                imgInfo.put("url", imgUrl);
                                imgInfo.put("thumbUrl", thumbUrl);
                                images.add(imgInfo);
                            }
                        }

                        Map<String, Object> folderInfo = new HashMap<>();
                        folderInfo.put("name", dirName);
                        folderInfo.put("imageCount", imageCount);
                        folderInfo.put("images", images);
                        folders.add(folderInfo);
                    }
                }
            }

            response.put("success", true);
            response.put("message", "获取素材库成功");
            response.put("data", Map.of(
                    "username", username,
                    "mediaType", mediaType,
                    "folders", folders,
                    "totalFolders", folders.size()
            ));

            log.info("=== 获取素材库目录完成 ===");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取素材库目录失败", e);
            response.put("success", false);
            response.put("message", "获取素材库失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/material-info")
    public ResponseEntity<Map<String, Object>> getMaterialInfo(
            HttpServletRequest request,
            @RequestParam("url") String url) {

        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            Path metadataPath = resolveMetadataPath(url, username);

            if (!Files.exists(metadataPath)) {
                response.put("success", true);
                response.put("data", new HashMap<>());
                return ResponseEntity.ok(response);
            }

            ObjectMapper mapper = new ObjectMapper();
            Map<String, Object> metadata = mapper.readValue(metadataPath.toFile(),
                    new TypeReference<Map<String, Object>>() {});

            response.put("success", true);
            response.put("data", metadata);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("读取元数据失败: {}", e.getMessage(), e);
            response.put("success", false);
            response.put("message", "读取元数据失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @PostMapping("/material-info")
    public ResponseEntity<Map<String, Object>> updateMaterialInfo(
            HttpServletRequest request,
            @RequestBody Map<String, Object> body) {

        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "未登录或登录已过期");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Object userObj = session.getAttribute("currentUser");
            String username = extractUsername(userObj, session);

            String url = (String) body.get("url");
            if (url == null || url.trim().isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少项目路径参数");
                return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
            }

            Path metadataPath = resolveMetadataPath(url, username);

            Map<String, Object> existingMetadata = new HashMap<>();
            if (Files.exists(metadataPath)) {
                ObjectMapper mapper = new ObjectMapper();
                existingMetadata = mapper.readValue(metadataPath.toFile(),
                        new TypeReference<Map<String, Object>>() {});
            }

            String title = (String) body.get("title");
            if (title != null) existingMetadata.put("title", title);

            String description = (String) body.get("description");
            if (description != null) existingMetadata.put("description", description);

            String category = (String) body.get("category");
            if (category != null) existingMetadata.put("category", category);

            String displayName = (String) body.get("displayName");
            if (displayName != null) existingMetadata.put("displayName", displayName);

            @SuppressWarnings("unchecked")
            List<String> tags = (List<String>) body.get("tags");
            if (tags != null) existingMetadata.put("tags", tags);

            existingMetadata.put("updateTime", LocalDateTime.now().toString());

            Files.createDirectories(metadataPath.getParent());
            ObjectMapper mapper = new ObjectMapper();
            mapper.writerWithDefaultPrettyPrinter().writeValue(metadataPath.toFile(), existingMetadata);

            log.info("元数据更新成功: {}", metadataPath);

            response.put("success", true);
            response.put("message", "保存成功");
            response.put("data", existingMetadata);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("更新元数据失败: {}", e.getMessage(), e);
            response.put("success", false);
            response.put("message", "保存失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private Path resolveMetadataPath(String url, String username) throws Exception {
        String path;
        if (url.startsWith("http://") || url.startsWith("https://")) {
            path = new java.net.URL(url).getPath();
        } else {
            path = url;
        }

        path = URLDecoder.decode(path, StandardCharsets.UTF_8);

        int idx = path.indexOf("tour.html");
        if (idx != -1) {
            path = path.substring(0, idx);
        }
        if (!path.endsWith("/")) {
            path = path + "/";
        }
        path = path + "metadata.json";

        if (path.startsWith("/")) {
            path = path.substring(1);
        }

        String basePath;
        if (path.startsWith("VRvideo/") || path.startsWith("VRvideo\\")) {
            basePath = vrvideoBasePath;
        } else {
            basePath = vrimageBasePath;
        }

        String relativePath = path;
        int prefixIdx = relativePath.indexOf('/');
        if (prefixIdx == -1) {
            prefixIdx = relativePath.indexOf('\\');
        }
        if (prefixIdx != -1) {
            relativePath = relativePath.substring(prefixIdx + 1);
        }

        Path resolvedPath = Paths.get(basePath).resolve(relativePath).normalize();
        Path baseResolved = Paths.get(basePath).toAbsolutePath().normalize();

        if (!resolvedPath.toAbsolutePath().normalize().startsWith(baseResolved)) {
            throw new SecurityException("非法的路径访问");
        }

        return resolvedPath;
    }
}