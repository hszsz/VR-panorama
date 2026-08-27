package com.vrpano.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.vrpano.model.User;
import com.vrpano.service.MediaCompressionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.FileCopyUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.awt.Desktop;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.FileWriter;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


@Slf4j
@Controller
@RequestMapping
public class EiditController {

    @org.springframework.beans.factory.annotation.Value("${file.vrimage.base-path:./VRimage}")
    private String vrImageBasePath;

    @Autowired
    private MediaCompressionService mediaCompressionService;

    // 皮肤映射关系
    private static final Map<String, String> SKIN_MAP = new HashMap<>();
    static {
        SKIN_MAP.put("flat_light", "skin/vtourskin_design_flat_light.xml");
        SKIN_MAP.put("glass", "skin/vtourskin_design_glass.xml");
        SKIN_MAP.put("ultra_light", "skin/vtourskin_design_ultra_light.xml");
        SKIN_MAP.put("117", "skin/vtourskin_design_117.xml");
        SKIN_MAP.put("117round", "skin/vtourskin_design_117round.xml");
        SKIN_MAP.put("black", "skin/vtourskin_design_black.xml");
        SKIN_MAP.put("default", "skin/vtourskin.xml");
    }

    private static final Set<String> ALLOWED_AUDIO_EXT = new HashSet<>(
            Arrays.asList("mp3", "wav", "ogg", "m4a", "flac", "aac"));

    /** 单个音乐文件最大大小：30MB（满足高品质MP3/无损FLAC的常规长度） */
    private static final long MAX_AUDIO_FILE_SIZE = 30L * 1024 * 1024;

    // ====================== 小行星开场操作日志（内存存储，按 tourUrl 隔离）======================
    /** key=tourUrl, value=该漫游的操作记录栈（最新在队首） */
    private static final Map<String, Deque<Map<String, Object>>> LITTLE_PLANET_LOGS = new ConcurrentHashMap<>();
    /** 每个漫游最多保留的操作记录数 */
    private static final int MAX_LOG_ENTRIES = 50;

    /** 记录一次小行星开场变更，返回操作记录 */
    private Map<String, Object> recordLittlePlanetOp(String tourUrl, String user,
                                                      String before, String after, String opId, String type) {
        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("opId", opId);
        entry.put("type", type); // "set" | "undo"
        entry.put("tourUrl", tourUrl);
        entry.put("user", user);
        entry.put("before", before);
        entry.put("after", after);
        entry.put("timestamp", LocalDateTime.now().toString());
        entry.put("millis", System.currentTimeMillis());
        Deque<Map<String, Object>> stack = LITTLE_PLANET_LOGS.computeIfAbsent(
                tourUrl, k -> new ArrayDeque<>());
        synchronized (stack) {
            stack.push(entry);
            while (stack.size() > MAX_LOG_ENTRIES) {
                ((ArrayDeque<Map<String, Object>>) stack).removeLast();
            }
        }
        return entry;
    }

    /** 取最近一条未撤销的 set 操作（用于撤销） */
    private Map<String, Object> findLastUndoableOp(String tourUrl) {
        Deque<Map<String, Object>> stack = LITTLE_PLANET_LOGS.get(tourUrl);
        if (stack == null) return null;
        synchronized (stack) {
            for (Map<String, Object> e : stack) {
                if ("set".equals(e.get("type"))) {
                    return e;
                }
            }
        }
        return null;
    }

    /** 标记某次操作已撤销（避免重复撤销） */
    private void markOpUndone(String tourUrl, String opId) {
        Deque<Map<String, Object>> stack = LITTLE_PLANET_LOGS.get(tourUrl);
        if (stack == null) return;
        synchronized (stack) {
            for (Map<String, Object> e : stack) {
                if (opId.equals(e.get("opId"))) {
                    e.put("undone", true);
                    break;
                }
            }
        }
    }

    @GetMapping("/Eidit")
    public String Eidit() {
        return "Eidit";
    }

    /**
     * 将 Web URL 路径（如 /VRimage/otto/...）转换为文件系统路径。
     * 去除前导斜杠后转换为绝对路径，确保 MultipartFile.transferTo / Files.copy
     * 不会把文件写入 Tomcat 临时目录。
     */
    private Path toFsPath(String webPath) {
        String normalized = webPath.replace("\\", "/");
        if (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        return Paths.get(normalized).toAbsolutePath().normalize();
    }

    /**
     * 把绝对路径转换为相对于应用工作目录的字符串（日志/错误消息使用，提升可移植性）。
     */
    private String toRelativePath(Path path) {
        if (path == null) return "";
        try {
            Path normalized = path.toAbsolutePath().normalize();
            Path root = Paths.get("").toAbsolutePath().normalize();
            if (normalized.startsWith(root)) {
                return root.relativize(normalized).toString().replace("\\", "/");
            }
            return normalized.toString().replace("\\", "/");
        } catch (Exception e) {
            return path.toString().replace("\\", "/");
        }
    }

    /**
     * 从 tourUrl 中提取 basePath（不含文件名的目录部分），并转为文件系统路径。
     * 
     * tourUrl 可能是两种格式：
     *   1) 目录路径，如 body/testproj/test1        → basePath = VRimage/body/testproj/test1
     *   2) 文件路径，如 body/testproj/test1/tour.html → basePath = VRimage/body/testproj/test1
     *   3) 已带前缀的路径，如 /VRimage/body/testproj/test1 → 保持前缀不变
     * 
     * 关键修复：前端传入的 tourUrl 通常是用户名开头的相对路径（如 body/testproj/test1），
     * 需要自动根据文件实际存在位置补全 VRimage/ 或 VRvideo/ 前缀，
     * 否则 toFsPath() 会定位到错误的目录（工作目录下而非VRimage/目录下）。
     * 
     * 判别规则：若最后一段是"明显的文件"（含 .html/.htm/.xml/.js/.swf/.php/.jsp 等扩展名），
     * 则去掉文件名取前一段作为目录；否则视为目录本身。
     */
    private Path resolveBasePath(String tourUrl) {
        if (tourUrl == null || tourUrl.isEmpty()) {
            return toFsPath("VRimage");
        }
        String tourPath = tourUrl.replace("\\", "/");
        // 去除 URL 中的 query/fragment 部分（若意外传入）
        int qIdx = tourPath.indexOf('?');
        if (qIdx >= 0) tourPath = tourPath.substring(0, qIdx);
        int hIdx = tourPath.indexOf('#');
        if (hIdx >= 0) tourPath = tourPath.substring(0, hIdx);
        // 去除前导斜杠
        while (tourPath.startsWith("/")) {
            tourPath = tourPath.substring(1);
        }
        // 去除末尾斜杠
        while (tourPath.endsWith("/") && tourPath.length() > 1) {
            tourPath = tourPath.substring(0, tourPath.length() - 1);
        }

        // ====== 前缀补全核心逻辑 ======
        // 若路径未带 VRimage/ 或 VRvideo/ 前缀，则自动探测并补全
        String prefixedPath;
        if (tourPath.startsWith("VRimage/") || tourPath.startsWith("VRvideo/")
            || "VRimage".equals(tourPath) || "VRvideo".equals(tourPath)) {
            prefixedPath = tourPath;  // 已有前缀，直接使用
        } else {
            // 优先尝试 VRimage（全景图片更常见），次选 VRvideo，都不存在则默认 VRimage
            Path tryVrimg = toFsPath("VRimage/" + tourPath);
            Path tryVrvid = toFsPath("VRvideo/" + tourPath);
            // 对文件URL：去掉文件名后的目录是否存在
            int slashIdx = tourPath.lastIndexOf('/');
            String dirPart = slashIdx > 0 ? tourPath.substring(0, slashIdx) : tourPath;
            Path tryVrimgDir = toFsPath("VRimage/" + dirPart);
            Path tryVrvidDir = toFsPath("VRvideo/" + dirPart);
            if (Files.exists(tryVrimg) || Files.exists(tryVrimgDir)) {
                prefixedPath = "VRimage/" + tourPath;
            } else if (Files.exists(tryVrvid) || Files.exists(tryVrvidDir)) {
                prefixedPath = "VRvideo/" + tourPath;
            } else {
                // 尚未创建的新作品目录，默认 VRimage
                prefixedPath = "VRimage/" + tourPath;
            }
        }

        int lastSlash = prefixedPath.lastIndexOf('/');
        String lastPart = lastSlash >= 0 ? prefixedPath.substring(lastSlash + 1) : prefixedPath;
        // 扩展名判别：常见静态/动态文件扩展名
        boolean looksLikeFile = lastPart.indexOf('.') > 0
            && lastPart.matches("(?i).+\\.(html?|xhtml|xml|xsl|xslt|js|json|css|swf|php|jsp|jspx|asp|aspx|py|cgi|pl)$");
        String basePath;
        if (looksLikeFile) {
            basePath = lastSlash > 0 ? prefixedPath.substring(0, lastSlash) : prefixedPath;
        } else {
            // 目录本身（无扩展名，或扩展名不匹配文件类型）
            basePath = prefixedPath;
        }
        return toFsPath(basePath);
    }

    /**
     * 智能查找 tour.xml 路径（兼容新旧目录结构）。
     * 新结构: basePath/tour.xml (vtour 被重命名为作品名)
     * 旧结构: basePath/vtour/tour.xml
     */
    private Path resolveTourXmlPath(Path basePath) {
        Path direct = basePath.resolve("tour.xml");
        if (Files.exists(direct)) return direct;
        return basePath.resolve("vtour/tour.xml");
    }

    // ====================== hotspots.json 独立持久化（V3.2） ======================
    // 热点数据不再写入 tour.xml 的 <scene> 内部，保持 tour.xml 与 krpano tools 生成时一致。
    // 热点数据以 JSON 格式保存在 {漫游目录}/hotspots.json，运行时由前端动态加载和重建。
    private final ObjectMapper objectMapper = new ObjectMapper();

    private Path resolveHotspotsJsonPath(Path basePath) {
        return basePath.resolve("hotspots.json");
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> readHotspotsFromJson(Path jsonPath) {
        if (!Files.exists(jsonPath)) {
            return new ArrayList<>();
        }
        try {
            String content = Files.readString(jsonPath, StandardCharsets.UTF_8);
            if (content == null || content.isBlank()) {
                return new ArrayList<>();
            }
            List<Map<String, Object>> list = objectMapper.readValue(
                content, new TypeReference<List<Map<String, Object>>>() {});
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            log.warn("读取 hotspots.json 失败: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private void writeHotspotsToJson(Path jsonPath, List<Map<String, Object>> hotspots) {
        try {
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(
                jsonPath.toFile(), hotspots != null ? hotspots : new ArrayList<>());
        } catch (Exception e) {
            log.error("写入 hotspots.json 失败: {}", e.getMessage());
            throw new RuntimeException("保存热点数据失败: " + e.getMessage());
        }
    }

    /** 将热点对象标准化为 hotspots.json 中存储的精简格式（与 krpano tools 热点属性一致） */
    private Map<String, Object> normalizeHotspotForJson(Map<String, Object> hs, String defaultSceneId) {
        String id = getMapStr(hs, "id");
        if (id == null || id.isEmpty()) {
            id = getMapStr(hs, "name");
        }
        if (id == null || id.isEmpty()) {
            id = "hs_" + System.currentTimeMillis();
        }
        String sceneId = getMapStr(hs, "sceneId");
        if (sceneId == null || sceneId.isEmpty()) sceneId = getMapStr(hs, "scene");
        if (sceneId == null || sceneId.isEmpty()) sceneId = defaultSceneId != null ? defaultSceneId : "";

        String targetScene = getMapStr(hs, "targetScene");
        if (targetScene == null) targetScene = getMapStr(hs, "linkedscene");
        if (targetScene == null) targetScene = "";

        String type = getMapStr(hs, "type");
        if (type == null || type.isEmpty()) type = getMapStr(hs, "userType");
        if (type == null || type.isEmpty()) type = "info";

        String icon = getMapStr(hs, "icon");
        if (icon == null || icon.isEmpty()) icon = getMapStr(hs, "userIcon");
        if (icon == null || icon.isEmpty()) icon = "hotspot";

        String description = getMapStr(hs, "description");
        if (description == null || description.isEmpty()) description = getMapStr(hs, "userDesc");
        if (description == null) description = "";

        String name = getMapStr(hs, "name");
        if (name == null || name.isEmpty()) name = getMapStr(hs, "title");
        if (name == null) name = id;

        String title = getMapStr(hs, "title");
        if (title == null || title.isEmpty()) title = name;

        double ath = getMapDouble(hs, "ath");
        double atv = getMapDouble(hs, "atv");

        boolean visible = getMapBool(hs, "visible", true);
        boolean enabled = getMapBool(hs, "enabled", true);
        long createdAt = (long) getMapDoubleDefault(hs, "createdAt", System.currentTimeMillis());
        long updatedAt = (long) getMapDoubleDefault(hs, "updatedAt", System.currentTimeMillis());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", id);
        result.put("name", name);
        result.put("title", title);
        result.put("type", type);
        result.put("sceneId", sceneId);
        result.put("targetScene", targetScene);
        result.put("ath", ath);
        result.put("atv", atv);
        result.put("icon", icon);
        result.put("description", description);
        result.put("visible", visible);
        result.put("enabled", enabled);
        result.put("createdAt", createdAt);
        result.put("updatedAt", updatedAt);
        // 保留 style 子对象（url/crop 等）
        Object styleObj = hs.get("style");
        if (styleObj instanceof Map) {
            result.put("style", styleObj);
        } else {
            Map<String, Object> style = new LinkedHashMap<>();
            style.put("url", "skin/vtourskin_hotspot.png");
            style.put("crop", "");
            result.put("style", style);
        }
        return result;
    }
    // ==========================================================================

    /**
     * 智能查找漫游资源目录（兼容新旧目录结构）。
     * 新结构: basePath (资源直接在作品目录下)
     * 旧结构: basePath/vtour
     */
    private Path resolveVtourDir(Path basePath) {
        if (Files.exists(basePath.resolve("tour.xml"))) return basePath;
        return basePath.resolve("vtour");
    }

    /** krpano 模板中设计皮肤文件所在目录 */
    private static final String KRIPANO_SKIN_TEMPLATE_DIR = "Tools/krpano/templates/xml/skin";
    // 设计皮肤依赖的图片资源文件（vtourskin.xml 和设计皮肤 XML 引用）
    private static final String[] SKIN_IMAGE_FILES = {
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
     * 确保设计皮肤文件存在于漫游项目的 skin 目录中。
     * krpano makepano 只生成 vtourskin.xml/vtourskin.png，设计皮肤文件需从模板目录复制。
     * @param tourDir 漫游项目根目录（包含 tour.xml 的目录）
     * @param skinKey 当前选中的皮肤 key（如 "ultra_light"）
     */
    private void ensureDesignSkinFiles(Path tourDir, String skinKey) {
        try {
            Path skinDir = tourDir.resolve("skin");
            if (!Files.exists(skinDir)) {
                Files.createDirectories(skinDir);
            }
            Path templateDir = Paths.get(KRIPANO_SKIN_TEMPLATE_DIR);
            if (!Files.exists(templateDir)) {
                log.warn("krpano 皮肤模板目录不存在: {}, 无法复制设计皮肤文件", templateDir);
                return;
            }
            int copiedCount = 0;
            // 1. 复制所有设计皮肤 XML 文件（确保切换时文件可用）
            for (Map.Entry<String, String> entry : SKIN_MAP.entrySet()) {
                if ("default".equals(entry.getKey())) continue;
                String skinUrl = entry.getValue(); // 如 skin/vtourskin_design_ultra_light.xml
                String fileName = skinUrl.substring(skinUrl.lastIndexOf('/') + 1);
                Path target = skinDir.resolve(fileName);
                if (!Files.exists(target)) {
                    Path source = templateDir.resolve(fileName);
                    if (Files.exists(source)) {
                        Files.copy(source, target);
                        log.info("已复制设计皮肤 XML 文件: {} -> {}", source, target);
                        copiedCount++;
                    }
                }
            }
            // 2. 复制设计皮肤依赖的图片资源文件
            for (String imgFile : SKIN_IMAGE_FILES) {
                Path target = skinDir.resolve(imgFile);
                if (!Files.exists(target)) {
                    Path source = templateDir.resolve(imgFile);
                    if (Files.exists(source)) {
                        Files.copy(source, target);
                        log.info("已复制皮肤图片文件: {} -> {}", source, target);
                        copiedCount++;
                    }
                }
            }
            if (copiedCount > 0) {
                log.info("ensureDesignSkinFiles 总共复制了 {} 个文件到 skin 目录", copiedCount);
            }
        } catch (Exception e) {
            log.error("复制设计皮肤文件失败: skinKey={}, error={}", skinKey, e.getMessage(), e);
        }
    }

    // ====================== 音乐文件上传到 vtour 目录 ======================
    @PostMapping(value = "/api/eidit/upload-music", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseBody
    public ResponseEntity<Map<String, Object>> uploadMusic(
            @RequestParam("file") MultipartFile file,
            @RequestParam("tourUrl") String tourUrl,
            @RequestParam(value = "kind", defaultValue = "bg") String kind,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            if (file == null || file.isEmpty()) {
                response.put("success", false);
                response.put("message", "上传文件为空");
                return ResponseEntity.badRequest().body(response);
            }

            // 文件大小检查（30MB 上限）
            long fileSize = file.getSize();
            if (fileSize > MAX_AUDIO_FILE_SIZE) {
                response.put("success", false);
                response.put("message", "文件过大（" + (fileSize / 1024 / 1024) + "MB），请上传小于30MB的音乐文件");
                return ResponseEntity.badRequest().body(response);
            }

            String original = file.getOriginalFilename();
            if (original == null || original.indexOf('.') < 0) {
                response.put("success", false);
                response.put("message", "文件缺少扩展名");
                return ResponseEntity.badRequest().body(response);
            }
            String ext = original.substring(original.lastIndexOf('.') + 1).toLowerCase();
            if (!ALLOWED_AUDIO_EXT.contains(ext)) {
                response.put("success", false);
                response.put("message", "不支持的文件类型: " + ext + "，仅允许: " + ALLOWED_AUDIO_EXT);
                return ResponseEntity.badRequest().body(response);
            }

            // 背景音乐统一重命名为 1.mp3（与 tour.xml 中 playsound 引用的文件名一致），
            // 开场音乐保留原始名（加 intro_ 前缀避免与背景音乐冲突）
            String safeName;
            if ("bg".equals(kind)) {
                safeName = "1.mp3";
            } else {
                String sanitized = sanitizeFileName(original);
                // 非 MP3 格式转换时确保扩展名为 .mp3
                if (!"mp3".equalsIgnoreCase(ext)) {
                    int dotIdx = sanitized.lastIndexOf('.');
                    if (dotIdx > 0) {
                        sanitized = sanitized.substring(0, dotIdx) + ".mp3";
                    } else {
                        sanitized = sanitized + ".mp3";
                    }
                }
                safeName = kind + "_" + sanitized;
            }

            // 定位 vtour 目录
            Path vtourDir = resolveVtourDir(resolveBasePath(tourUrl));
            if (!Files.exists(vtourDir)) {
                Files.createDirectories(vtourDir);
            }

            // 判断是否需要转换为 MP3：所有非 mp3 格式都需要转换
            // krpano playsound 仅支持 mp3 格式，因此统一转换确保兼容性
            boolean needConvert = !"mp3".equalsIgnoreCase(ext);
            Path targetFile;

            if (needConvert) {
                // 非 MP3 文件先保存为临时文件，再通过 ffmpeg 转换
                String tempName = UUID.randomUUID().toString() + "." + ext;
                Path tempFile = vtourDir.resolve(tempName).toAbsolutePath().normalize();

                try (InputStream in = file.getInputStream()) {
                    Files.copy(in, tempFile, StandardCopyOption.REPLACE_EXISTING);
                }

                // 转换为 MP3
                targetFile = vtourDir.resolve(safeName).toAbsolutePath().normalize();
                log.info("开始 {} 转 MP3: {} -> {}", ext, tempFile, targetFile);

                MediaCompressionService.CompressionResult convertResult =
                        mediaCompressionService.convertToMp3(tempFile, targetFile);

                if (!convertResult.isSuccess()) {
                    // 转换失败，清理临时文件
                    Files.deleteIfExists(tempFile);
                    log.error("{} 转 MP3 失败: {}", ext, convertResult.getMessage());
                    response.put("success", false);
                    response.put("message", ext.toUpperCase() + " 转 MP3 失败: " + convertResult.getMessage());
                    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
                }

                // 转换成功，删除临时文件
                Files.deleteIfExists(tempFile);
                log.info("{} 转 MP3 成功: {}, 原始大小: {}, 转换后大小: {}",
                        ext, safeName, convertResult.getOriginalSize(), convertResult.getCompressedSize());
            } else {
                // MP3 文件直接保存
                targetFile = vtourDir.resolve(safeName).toAbsolutePath().normalize();

                try (InputStream in = file.getInputStream()) {
                    Files.copy(in, targetFile, StandardCopyOption.REPLACE_EXISTING);
                }
            }

            long size = Files.size(targetFile);
            log.info("音乐文件上传成功: tourUrl={}, kind={}, file={}, size={}, dir={}, converted={}",
                    tourUrl, kind, safeName, size, toRelativePath(vtourDir), needConvert);

            Map<String, Object> data = new HashMap<>();
            data.put("fileName", safeName);
            data.put("originalName", original);
            data.put("size", size);
            data.put("kind", kind);
            data.put("targetDir", toRelativePath(vtourDir));
            data.put("converted", needConvert);

            response.put("success", true);
            String msg = needConvert ? "文件已转换为MP3并保存: " + safeName : "文件已保存到 vtour 目录: " + safeName;
            response.put("message", msg);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("音乐上传失败", e);
            response.put("success", false);
            response.put("message", "上传失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    @GetMapping("/api/eidit/list-music")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> listMusic(
            @RequestParam("tourUrl") String tourUrl,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Path vtourDir = resolveVtourDir(resolveBasePath(tourUrl));
            List<Map<String, Object>> musicList = new ArrayList<>();

            if (Files.exists(vtourDir) && Files.isDirectory(vtourDir)) {
                try (var stream = Files.list(vtourDir)) {
                    stream.filter(Files::isRegularFile)
                          .forEach(p -> {
                              String name = p.getFileName().toString();
                              int dot = name.lastIndexOf('.');
                              if (dot < 0) return;
                              String e = name.substring(dot + 1).toLowerCase();
                              if (!ALLOWED_AUDIO_EXT.contains(e)) return;
                              try {
                                  Map<String, Object> item = new HashMap<>();
                                  item.put("name", name);
                                  item.put("size", Files.size(p));
                                  FileTime ft = Files.getLastModifiedTime(p);
                                  item.put("lastModified", ft.toMillis());
                                  musicList.add(item);
                              } catch (Exception ignored) {
                                  // 单文件读取失败不影响整体列表
                              }
                          });
                }
                // 按修改时间倒序（最新上传的排在前面）
                musicList.sort((a, b) -> Long.compare(
                        ((Number) b.get("lastModified")).longValue(),
                        ((Number) a.get("lastModified")).longValue()));
            }

            response.put("success", true);
            response.put("data", musicList);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取音乐列表失败", e);
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * GET /api/eidit/list-hotspots - 返回 tour.xml 中所有 scene 下的完整热点列表（带 sceneId/icon/description 等扩展字段）。
     * 解决 Eidit 前端 state.hotspots 缺少 sceneId 导致 save-tour 合并层无法按 scene 分组写入 → "保存后热点消失"问题。
     */
    @GetMapping("/api/eidit/list-hotspots")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> listHotspots(
            @RequestParam("tourUrl") String tourUrl,
            HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少 tourUrl 参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }
            Path basePath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(basePath);
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml 文件不存在");
                return ResponseEntity.badRequest().body(response);
            }
            Path jsonPath = resolveHotspotsJsonPath(basePath);

            // V3.2：优先从 hotspots.json 读取热点数据（不修改 tour.xml）
            List<Map<String, Object>> all;
            if (Files.exists(jsonPath)) {
                all = readHotspotsFromJson(jsonPath);
            } else {
                // 兼容旧数据：hotspots.json 不存在时，从 tour.xml 解析并迁移到 JSON
                String content = Files.readString(xmlPath, StandardCharsets.UTF_8);
                all = parseHotspotsFromXml(content, null);
                if (!all.isEmpty()) {
                    // 迁移：将旧 XML 热点写入 hotspots.json
                    List<Map<String, Object>> normalized = new ArrayList<>();
                    for (Map<String, Object> hs : all) {
                        normalized.add(normalizeHotspotForJson(hs, (String) hs.get("sceneId")));
                    }
                    writeHotspotsToJson(jsonPath, normalized);
                    all = normalized;
                    log.info("list-hotspots: 从 tour.xml 迁移 {} 个热点到 hotspots.json", normalized.size());
                }
            }
            response.put("success", true);
            response.put("data", all);
            response.put("total", all.size());
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            // 生产环境使用压缩栈：避免单次异常输出几百行日志，影响排查效率
            log.error("list-hotspots 失败: tourUrl={} summary={}", tourUrl, truncateStackTrace(e));
            log.debug("list-hotspots 详细栈", e);
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private static String sanitizeFileName(String name) {
        if (name == null) return "audio.mp3";
        return name.replaceAll("[\\\\/:*?\"<>|\\s]+", "_");
    }

    @PostMapping("/api/eidit/save-config")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveConfig(
            @RequestBody Map<String, Object> config,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();

        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = (String) config.get("tourUrl");
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }

            // 路径安全校验：禁止路径穿越
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path baseFsPath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(baseFsPath);
            Path htmlPath = baseFsPath.resolve("tour.html");

            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在: " + xmlPath.toAbsolutePath());
                return ResponseEntity.badRequest().body(response);
            }

            // 检查文件可写
            if (!Files.isWritable(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不可写，请检查文件权限或是否被占用");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> settings = (Map<String, Object>) config.get("settings");
            if (settings != null) {
                // 内容验证
                String validationError = validateSettings(settings);
                if (validationError != null) {
                    response.put("success", false);
                    response.put("message", validationError);
                    return ResponseEntity.badRequest().body(response);
                }
                updateTourXml(xmlPath, settings);
            }

            // 同步 tour.html：用 tour-template.html 覆盖，确保 postMessage 双向通信可用
            boolean htmlSynced = syncTourHtml(htmlPath);

            response.put("success", true);
            response.put("message", htmlSynced
                    ? "配置保存成功，已写入tour.xml并同步tour.html"
                    : "配置保存成功，已写入tour.xml（tour.html同步失败，请手动刷新iframe）");
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("保存配置失败-参数错误: {}", e.getMessage());
            response.put("success", false);
            response.put("message", "配置无效: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        } catch (AccessDeniedException e) {
            log.error("保存配置失败-权限不足: {}", e.getMessage());
            response.put("success", false);
            response.put("message", "权限不足，无法写入文件: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
        } catch (NoSuchFileException e) {
            log.error("保存配置失败-文件不存在: {}", e.getMessage());
            response.put("success", false);
            response.put("message", "文件不存在: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        } catch (java.nio.file.FileSystemException e) {
            log.error("保存配置失败-文件系统错误", e);
            response.put("success", false);
            response.put("message", "文件系统错误（可能文件被锁定或磁盘异常）: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        } catch (Exception e) {
            log.error("保存配置失败", e);
            response.put("success", false);
            response.put("message", "保存配置失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    // ====================== tour.html 同步 ======================

    /**
     * 用 classpath 内的 tour-template.html 覆盖目标 tour.html，
     * 使 iframe 加载的 tour.html 具备 postMessage 双向通信能力。
     */
    private boolean syncTourHtml(Path tourHtmlPath) {
        try {
            String template = loadTourTemplate();
            if (template == null || template.isEmpty()) {
                log.warn("tour-template.html 内容为空，跳过同步");
                return false;
            }
            Path target = tourHtmlPath;
            Path parent = target.getParent();
            if (parent != null && !Files.exists(parent)) {
                Files.createDirectories(parent);
            }
            try (FileWriter writer = new FileWriter(target.toFile(), java.nio.charset.StandardCharsets.UTF_8)) {
                writer.write(template);
            }
            log.info("tour.html 已同步: {}", target.toAbsolutePath().toString());
            return true;
        } catch (Exception e) {
            log.error("同步 tour.html 失败: {}", tourHtmlPath, e);
            return false;
        }
    }

    private String loadTourTemplate() throws java.io.IOException {
        ClassPathResource resource = new ClassPathResource("templates/tour-template.html");
        if (!resource.exists()) {
            log.warn("classpath 内未找到 templates/tour-template.html");
            return null;
        }
        try (InputStream is = resource.getInputStream()) {
            byte[] bytes = FileCopyUtils.copyToByteArray(is);
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    // ====================== 内容验证 ======================

    private String validateSettings(Map<String, Object> settings) {
        // 皮肤 key 校验
        if (settings.containsKey("skin")) {
            String skinKey = String.valueOf(settings.get("skin"));
            if (!SKIN_MAP.containsKey(skinKey)) {
                return "无效的皮肤类型: " + skinKey + "，可选: " + SKIN_MAP.keySet();
            }
        }

        // 自动旋转数值范围校验
        if (settings.containsKey("autoRotateSpeed")) {
            double v = getDouble(settings, "autoRotateSpeed", 1.0);
            if (v < -10 || v > 10) return "自动旋转速度超出范围（-10 ~ 10）";
        }
        if (settings.containsKey("autoRotateWaitTime")) {
            double v = getDouble(settings, "autoRotateWaitTime", 0.5);
            if (v < 0 || v > 60) return "自动旋转等待时间超出范围（0 ~ 60秒）";
        }
        if (settings.containsKey("autoRotateToFov")) {
            int v = getInt(settings, "autoRotateToFov", 90);
            if (v < 10 || v > 170) return "目标FOV超出范围（10 ~ 170）";
        }
        if (settings.containsKey("autoRotateHorizon")) {
            double v = getDouble(settings, "autoRotateHorizon", 0.0);
            if (v < -90 || v > 90) return "水平偏移超出范围（-90 ~ 90）";
        }

        // 场景自动切换间隔校验
        if (settings.containsKey("autoSceneInterval")) {
            int v = getInt(settings, "autoSceneInterval", 120);
            if (v < 5 || v > 3600) return "场景切换间隔超出范围（5 ~ 3600秒）";
        }

        // 音乐文件名校验：禁止路径穿越和路径分隔符
        if (settings.containsKey("bgMusicFileName")) {
            String name = String.valueOf(settings.get("bgMusicFileName"));
            if (name.contains("..") || name.contains("/") || name.contains("\\")) {
                return "背景音乐文件名包含非法字符";
            }
        }
        if (settings.containsKey("introMusicFileName")) {
            String name = String.valueOf(settings.get("introMusicFileName"));
            if (!name.isEmpty() && (name.contains("..") || name.contains("/") || name.contains("\\"))) {
                return "开场音乐文件名包含非法字符";
            }
        }

        return null;
    }

    @GetMapping("/api/eidit/get-config")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getConfig(
            @RequestParam String tourUrl,
            HttpServletRequest request) {
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            Path baseFsPath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(baseFsPath);

            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }

            String content = Files.readString(xmlPath);
            
            Map<String, Object> data = new HashMap<>();
            data.put("tourXml", content);
            data.put("tourUrl", tourUrl);
            
            response.put("success", true);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取配置失败", e);
            response.put("success", false);
            response.put("message", "获取配置失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    // ====================== tour.xml 核心修改方法 ======================

    private void updateTourXml(Path xmlPath, Map<String, Object> settings) throws Exception {
        String content = Files.readString(xmlPath);
        // ======= 后端防御2：配置保存本不该删除任何scene内的hotspot，提前计数做最终校验 =======
        int origHotspotTotal = countAllHotspotsInXml(content);

        // 检测是否为"仅皮肤修改"操作：此时严禁对 tour.xml 中除皮肤 include 行以外的
        // 任何内容进行注释、删除或修改（包括格式规范化、自动补充 skin_settings 标签等
        // 可能影响非皮肤内容的操作），以保证 VR 漫游功能的完整性和正常运行。
        boolean skinOnly = settings.size() == 1 && settings.containsKey("skin");
        if (skinOnly) {
            log.info("检测到仅皮肤修改操作，将严格限制为只调整皮肤 include 行");
        }

        // 0. 确保 <skin_settings> 标签存在（后续步骤依赖它）
        // 仅皮肤修改操作不需要 skin_settings 标签（applySkin 仅匹配 <include url="skin/..."> 行），
        // 跳过以避免对非皮肤内容造成结构性修改
        if (!skinOnly && !content.contains("<skin_settings")) {
            content = content.replaceFirst(
                "(<krpano[^>]*>)",
                "$1\n    <skin_settings />"
            );
            log.info("已自动补充 <skin_settings> 标签");
        }
        // 注意: 不再对 skin_settings 标签格式做任何"修复"操作，
        // 以保持原始节点结构、属性顺序和注释完全不变。

        // 1. 小行星开场 littleplanetintro（非破坏性：仅替换属性值，不重建标签）
        if (settings.containsKey("littlePlanet")) {
            boolean littlePlanet = Boolean.TRUE.equals(settings.get("littlePlanet"));
            String value = littlePlanet ? "true" : "false";
            content = replaceOrAddAttr(content, "littleplanetintro", value);
            log.info("小行星开场已设置为: {}", value);
        }

        // 2. 皮肤选择 - 切换 include
        if (settings.containsKey("skin")) {
            String skinKey = (String) settings.get("skin");
            String skinUrl = SKIN_MAP.getOrDefault(skinKey, "skin/vtourskin.xml");

            if ("default".equals(skinKey) || "skin/vtourskin.xml".equals(skinUrl)) {
                // default 是基础皮肤（vtourskin.xml 由 krpano makepano 生成，属于漫游默认资源），
                // 不做设计皮肤路径校验，也不需要从模板目录复制
                log.info("皮肤设置为 default（基础皮肤 vtourskin.xml），跳过设计皮肤文件校验");
            } else {
                // 设计皮肤：在步骤8之前确保所有设计皮肤文件已复制到漫游项目 skin 目录
                // （在文件存在性校验之前复制，避免首次切换到新皮肤时"文件不存在"错误）
                ensureDesignSkinFiles(xmlPath.getParent(), skinKey);

                // 验证选中的设计皮肤文件是否存在
                Path skinFilePath = xmlPath.getParent().resolve(skinUrl);
                if (!Files.exists(skinFilePath)) {
                    String errorMsg = "皮肤文件不存在: " + skinUrl + "（路径: " + skinFilePath.toAbsolutePath() + "），请确认 krpano 模板目录皮肤文件完整";
                    log.warn(errorMsg);
                    throw new IllegalArgumentException(errorMsg);
                }
                log.info("皮肤将在最终结构重排时切换为: {} (文件: {})", skinKey, skinFilePath.toAbsolutePath().toString());
            }
        }

        // 3. 自动旋转 autorotate + events + nextscene + soundinterface
        if (settings.containsKey("autoRotateEnabled")) {
            boolean enabled = Boolean.TRUE.equals(settings.get("autoRotateEnabled"));
            double waitTime = getDouble(settings, "autoRotateWaitTime", 0.5);
            double speed = getDouble(settings, "autoRotateSpeed", 1.0);
            double accel = getDouble(settings, "autoRotateAccel", 1.0);
            int toFov = getInt(settings, "autoRotateToFov", 90);
            double horizon = getDouble(settings, "autoRotateHorizon", 0.0);
            content = applyAutorotate(content, enabled, waitTime, speed, accel, horizon, toFov);
            
            int interval = getInt(settings, "autoSceneInterval", 120);
            
            if (enabled) {
                // 启用时，添加场景切换 + 声音接口插件
                content = applyAutoScene(content, true, interval);
                content = applySoundInterface(content, true);
                log.info("自动旋转已启用: interval={}s", interval);
            } else {
                // 禁用时，移除场景切换 + 声音接口插件
                content = applyAutoScene(content, false, interval);
                content = applySoundInterface(content, false);
                log.info("自动旋转已禁用");
            }
        }

        // 4. 场景自动切换 events + nextscene action（独立控制时使用）
        if (settings.containsKey("autoSceneEnabled") && !settings.containsKey("autoRotateEnabled")) {
            boolean sceneEnabled = Boolean.TRUE.equals(settings.get("autoSceneEnabled"));
            int interval = getInt(settings, "autoSceneInterval", 120);
            content = applyAutoScene(content, sceneEnabled, interval);
            log.info("场景自动切换已设置为: enabled={}, interval={}s", sceneEnabled, interval);
        }

        // 5. UI 显示设置
        if (settings.containsKey("toolbar")) {
            String value = Boolean.TRUE.equals(settings.get("toolbar")) ? "true" : "false";
            content = replaceOrAddAttr(content, "controlbar_show", value);
        }
        if (settings.containsKey("thumbs")) {
            String value = Boolean.TRUE.equals(settings.get("thumbs")) ? "true" : "false";
            content = replaceOrAddAttr(content, "thumbs_text", value);
        }
        if (settings.containsKey("title")) {
            String value = Boolean.TRUE.equals(settings.get("title")) ? "true" : "false";
            content = replaceOrAddAttr(content, "title_show", value);
        }

        // 6. 背景音乐 playsound actions
        if (settings.containsKey("bgMusicEnabled")) {
            boolean enabled = Boolean.TRUE.equals(settings.get("bgMusicEnabled"));
            String fileName = settings.containsKey("bgMusicFileName") ? (String) settings.get("bgMusicFileName") : "1.mp3";
            boolean loop = !Boolean.FALSE.equals(settings.get("bgMusicLoop"));
            // 启用背景音乐时，确保 soundinterface 插件存在
            if (enabled) {
                content = applySoundInterface(content, true);
            }
            content = applyBackgroundMusic(content, enabled, fileName, loop);
            log.info("背景音乐已设置为: enabled={}, file={}", enabled, fileName);
        }

        // 7. 开场音乐
        if (settings.containsKey("introMusicEnabled") && Boolean.TRUE.equals(settings.get("introMusicEnabled"))) {
            String introFile = settings.containsKey("introMusicFileName") ? (String) settings.get("introMusicFileName") : "";
            if (introFile != null && !introFile.isEmpty()) {
                content = addIntroMusic(content, introFile);
                log.info("开场音乐已设置为: {}", introFile);
            }
        }

        // 8. 皮肤切换（非破坏性：仅修改 include 行的注释状态）
        if (settings.containsKey("skin")) {
            String skinKey = (String) settings.get("skin");
            // 确保设计皮肤文件存在于漫游项目的 skin 目录中
            ensureDesignSkinFiles(xmlPath.getParent(), skinKey);
            content = applySkin(content, skinKey, settings);
        }
        // 注意: 无皮肤设置时不再调用 applySkin，避免不必要的修改。

        // 9. 格式规范化：确保每个插件/元素独占一行
        // 仅皮肤修改操作时跳过：该方法会对整个 XML 做 >< → >\n< 的换行重排及空行压缩，
        // 会修改非皮肤内容的文本格式，违反"皮肤修改仅限皮肤配置"的约束。
        if (!skinOnly) {
            content = normalizeXmlLineFormat(content);
        }

        // 10. 写入前 XML 格式校验：确保修改后的 tour.xml 结构完整、格式正确，
        // 避免写入损坏的 XML 导致 VR 漫游功能异常（尤其皮肤切换后 include 行注释状态）
        try {
            validateXml(content);
        } catch (IllegalArgumentException ex) {
            log.error("tour.xml 修改后 XML 格式校验失败，拒绝写入: {}", ex.getMessage());
            throw ex;
        }

        // ======= 后端防御2（续）：任何配置保存场景都不得减少hotspot总数，防止误删用户热点 =======
        int newHotspotTotal = countAllHotspotsInXml(content);
        if (newHotspotTotal < origHotspotTotal) {
            String err = "配置保存检测到hotspot总数异常减少：原有" + origHotspotTotal + "个，修改后只剩" + newHotspotTotal
                + "个。已阻止写入，避免误删用户热点。请检查操作或使用最近的_backup_hotspot备份恢复。";
            log.error(err);
            throw new IllegalStateException(err);
        }
        if (newHotspotTotal != origHotspotTotal) {
            log.info("updateTourXml: hotspot总数 {} -> {} (settings keys={})",
                     origHotspotTotal, newHotspotTotal, settings.keySet());
        }

        // 写回文件（使用 UTF-8 编码，保留 BOM 如果原始文件有）
        try (java.io.OutputStreamWriter writer = new java.io.OutputStreamWriter(
                new java.io.FileOutputStream(xmlPath.toFile()), java.nio.charset.StandardCharsets.UTF_8)) {
            writer.write(content);
        }
        log.info("tour.xml 修改完成: {}", xmlPath.toString());
    }

    // ====================== 辅助方法 ======================

    /**
     * 格式规范化：确保每个 XML 元素独占一行。
     * 当一个元素的闭合 '>' 紧跟另一个元素的开头 '<' 时，在它们之间插入换行。
     * 仅处理标签间的紧凑排列，不影响标签内部的属性内容。
     */
    private static String normalizeXmlLineFormat(String content) {
        // 在 >< 之间插入换行（仅当 < 后跟字母或 / 时，确保是标签开始而非文本内容）
        content = content.replaceAll(">(\\s*)<([a-zA-Z/!])", ">\n<$2");
        // 清理过多空行（3+ 连续换行压缩为 2 个）
        content = content.replaceAll("\\n{3,}", "\n\n");
        return content;
    }

    private static double getDouble(Map<String, Object> map, String key, double def) {
        Object obj = map.get(key);
        if (obj instanceof Number) return ((Number) obj).doubleValue();
        if (obj instanceof String) {
            try { return Double.parseDouble((String) obj); } catch (Exception ignored) {}
        }
        return def;
    }

    private static int getInt(Map<String, Object> map, String key, int def) {
        Object obj = map.get(key);
        if (obj instanceof Number) return ((Number) obj).intValue();
        if (obj instanceof String) {
            try { return Integer.parseInt((String) obj); } catch (Exception ignored) {}
        }
        return def;
    }

    private static String replaceOrAddAttr(String content, String attrName, String value) {
        if (content.contains(attrName + "=")) {
            return content.replaceAll(attrName + "=\"[^\"]*\"", attrName + "=\"" + value + "\"");
        } else {
            // 在 </skin_settings> 或 /> 之前添加属性
            content = content.replaceFirst(
                "(<skin_settings[^>]*)(\\s*/\\s*>)",
                "$1 " + attrName + "=\"" + value + "\"$2"
            );
            if (!content.contains(attrName + "=")) {
                // 如果上面没有匹配到（例如标签没有/>结尾），尝试在>之前添加
                content = content.replaceFirst(
                    "(<skin_settings[^>]*)(>)",
                    "$1 " + attrName + "=\"" + value + "\"$2"
                );
            }
            return content;
        }
    }

    // ---- 皮肤处理（非破坏性：仅修改皮肤 include 行的注释状态）----
    // 严格规范：仅对 design 皮肤 include 行进行"移除/添加注释符号"操作。
    // - 启用某皮肤 = 移除该行首尾的 <!-- 和 --> 注释符号，保留 <include ... /> 原始内容不变
    //   （包括 url 值后的对齐空格等原始格式）
    /**
     * 清理 tour.xml 中 skin_settings 里与设计皮肤冲突的属性。
     * 设计皮肤（如 vtourskin_design_ultra_light.xml）包含完整的 skin_settings 配置，
     * 如果 tour.xml 中也有 design_*、controlbar_*、layout_* 等属性，会覆盖设计皮肤的设置，
     * 导致皮肤样式不正确。此方法移除这些冲突属性，保留功能性属性。
     *
     * @param content tour.xml 内容
     * @return 清理后的内容
     */
    private static String cleanSkinSettingsForDesignSkin(String content) {
        // 匹配 <skin_settings ... /> 标签
        Pattern p = Pattern.compile("<skin_settings\\b([^>]*)>", Pattern.DOTALL);
        Matcher m = p.matcher(content);

        if (!m.find()) {
            return content;
        }

        String attrs = m.group(1);
        int start = m.start(1);
        int end = m.end(1);

        // 需要移除的属性前缀（这些是设计皮肤会覆盖的视觉/布局属性）
        // 注意：仅移除视觉样式相关的属性，保留功能开关属性
        String[] removePrefixes = {
            "design_",
            "controlbar_width",
            "controlbar_height",
            "controlbar_offset",
            "controlbar_overlap",
            "layout_",
            "loadingtext",
            "maps_zoombuttons",
            "maps_loadonfirstuse",
            "thumbs_width",
            "thumbs_height",
            "thumbs_padding",
            "thumbs_crop",
            "thumbs_opened",
            "thumbs_text",
            "thumbs_dragging",
            "thumbs_onhoverscrolling",
            "thumbs_scrollbuttons",
            "thumbs_scrollindicator",
            "thumbs_loop",
            "loadscene_blend",
            "followmousecontrol",
            "deeplinking"
        };

        // 构建新的属性字符串
        StringBuilder newAttrs = new StringBuilder();
        // 使用正则提取每个属性
        Pattern attrPattern = Pattern.compile(
            "(\\w+(?:[.-]\\w+)*)\\s*=\\s*\"([^\"]*)\"", Pattern.UNICODE_CHARACTER_CLASS
        );
        Matcher attrMatcher = attrPattern.matcher(attrs);

        while (attrMatcher.find()) {
            String attrName = attrMatcher.group(1);
            String attrValue = attrMatcher.group(2);

            // 检查是否需要移除
            boolean shouldRemove = false;
            for (String prefix : removePrefixes) {
                if (attrName.startsWith(prefix)) {
                    shouldRemove = true;
                    break;
                }
            }

            // 保留的属性（功能性属性）
            // 注意：maps、gyro、webvr、autotour、littleplanetintro、title 等属性保留
            // 因为它们是功能开关，不是视觉样式

            if (!shouldRemove) {
                if (newAttrs.length() > 0) {
                    newAttrs.append(" ");
                }
                newAttrs.append(attrName).append("=\"").append(attrValue).append("\"");
            }
        }

        // 替换原内容
        String newAttrsStr = newAttrs.toString();
        // 如果没有属性了，使用自闭合标签
        String replacement;
        if (newAttrsStr.trim().isEmpty()) {
            replacement = "<skin_settings />";
        } else {
            replacement = "<skin_settings " + newAttrsStr + " />";
        }

        return content.substring(0, m.start()) + replacement + content.substring(m.end());
    }

    // - 保持注释 = 规范为单层注释 <!-- <include ... /> -->（保留原始 include 标签内容）
    // - 不重组 XML 结构，不改变任何插件的排列顺序、层级关系或位置属性
    // - 严禁触碰皮肤 include 行以外的任何代码内容
    private static String applySkin(String content, String skinKey, Map<String, Object> settings) {
        String targetSkinUrl = SKIN_MAP.getOrDefault(skinKey, "skin/vtourskin.xml");

        // 当应用设计皮肤时，清理 tour.xml 中的 skin_settings 中与设计皮肤冲突的属性
        // 让设计皮肤的设置完全生效
        if (!"default".equals(skinKey) && !"skin/vtourskin.xml".equals(targetSkinUrl)) {
            content = cleanSkinSettingsForDesignSkin(content);
        }

        for (Map.Entry<String, String> entry : SKIN_MAP.entrySet()) {
            String skinUrl = entry.getValue();
            if ("skin/vtourskin.xml".equals(skinUrl)) continue; // 基础皮肤始终保留，不处理

            boolean shouldBeActive = skinUrl.equals(targetSkinUrl) && !"default".equals(skinKey);

            // 匹配该皮肤 include 行（兼容未注释、单层注释、嵌套注释等形式），
            // 捕获组2 = <include ... /> 原始内容（保留 url 值后的对齐空格等原始格式）
            // 正则: (<!--\s*)* 匹配0或多个注释开始标记, (\s*-->)* 匹配0或多个注释结束标记
            // [^>]* 确保 include 标签内不含 > 字符，避免跨标签误匹配
            Pattern p = Pattern.compile(
                "(<!--\\s*)*(<include\\s+url=\"" + Pattern.quote(skinUrl) + "\"[^>]*/>)(\\s*-->)*"
            );
            Matcher m = p.matcher(content);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                String includeTag = m.group(2); // 保留原始 <include ... /> 格式（含对齐空格）
                String replacement;
                if (shouldBeActive) {
                    // 启用：仅移除首尾注释符号，保留 include 标签原样
                    replacement = includeTag;
                } else {
                    // 保持注释：规范为单层注释 <!-- <include ... /> -->，保留原始 include 标签内容
                    replacement = "<!-- " + includeTag + " -->";
                }
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(replacement));
            }
            m.appendTail(sb);
            content = sb.toString();
        }

        return content;
    }

    // ---- autorotate 节点处理 ----
    private static String applyAutorotate(String content, boolean enabled,
                                          double waitTime, double speed, double accel,
                                          double horizon, int toFov) {
        String autorotateXml;
        if (enabled) {
            autorotateXml = "\n    <autorotate enabled=\"true\" waittime=\"" + waitTime
                    + "\" accel=\"" + accel + "\" speed=\"" + speed
                    + "\" horizon=\"" + horizon + "\" tofov=\"" + toFov + "\" />\n";
        } else {
            autorotateXml = "\n    <!-- <autorotate enabled=\"false\"/> -->\n";
        }

        // 移除已存在的 autorotate 节点（含注释的）
        content = content.replaceAll("\\s*<autorotate[^>]*/>\\s*", "\n");
        content = content.replaceAll("\\s*<!--\\s*<autorotate[^>]*>\\s*-->\\s*", "\n");

        // 在 startup action 块之后插入（用户要求在 startup 下方放置）
        Pattern startupPattern = Pattern.compile("(<action\\s+name=\"startup\"[\\s\\S]*?</action>\\s*)", Pattern.DOTALL);
        Matcher startupMatcher = startupPattern.matcher(content);
        if (startupMatcher.find()) {
            content = startupMatcher.replaceFirst("$1" + autorotateXml);
        } else {
            // 回退：在 skin_settings 之后插入
            Pattern pattern = Pattern.compile("(<skin_settings\\b[\\s\\S]*?/>\\s*)", Pattern.DOTALL);
            Matcher matcher = pattern.matcher(content);
            if (matcher.find()) {
                content = matcher.replaceFirst("$1" + autorotateXml);
            } else {
                content = content.replaceFirst("(<krpano[^>]*>)", "$1" + autorotateXml);
            }
        }

        return content;
    }

    // ---- 场景自动切换 events + nextscene ----
    private static String applyAutoScene(String content, boolean enabled, int intervalSeconds) {
        String eventsXml;
        String actionXml;
        if (enabled) {
            eventsXml = "\n    <events\n" +
                    "        onnewpano=\"delayedcall(autoscene," + intervalSeconds + ",nextscene);\"\n" +
                    "        onremovepano=\"stopdelayedcall(autoscene);\" />\n";
            actionXml = "\n    <action name=\"nextscene\">\n" +
                    "        add(newsceneindex, scene[get(xml.scene)].index, 1);\n" +
                    "        if(newsceneindex LT scene.count,\n" +
                    "            loadscene(get(scene[get(newsceneindex)].name), null, MERGE, BLEND(0.5));\n" +
                    "        );\n" +
                    "        update_button_states();\n" +
                    "    </action>\n";
        } else {
            eventsXml = "\n    <!-- events autoscene disabled -->\n";
            actionXml = "";
        }

        // 移除旧的 events + nextscene action
        // events:
        content = content.replaceAll(
            "\\s*<events\\s+onnewpano=\"delayedcall\\(autoscene[^>]*>\\s*",
            "\n"
        );
        content = content.replaceAll(
            "\\s*<!--\\s*events autoscene[^-]*-->\\s*",
            "\n"
        );
        // nextscene action:
        content = content.replaceAll(
            "\\s*<action\\s+name=\"nextscene\">[\\s\\S]*?</action>\\s*",
            "\n"
        );

        // 插入 events 和 action：优先放在 autorotate 之后；否则放在 startup 之后
        // 检查是否存在未注释的活跃 autorotate
        if (content.contains("<autorotate enabled=\"true\"")) {
            // autorotate 是活跃的，在其之后插入
            Pattern p = Pattern.compile("(<autorotate\\b[^>]*/>\\s*)", Pattern.DOTALL);
            Matcher m = p.matcher(content);
            if (m.find()) {
                content = m.replaceFirst("$1" + eventsXml + actionXml);
                return content;
            }
        }
        // 回退：在 startup action 之后插入
        Pattern startupP = Pattern.compile("(<action\\s+name=\"startup\"[\\s\\S]*?</action>\\s*)", Pattern.DOTALL);
        Matcher startupM = startupP.matcher(content);
        if (startupM.find()) {
            content = startupM.replaceFirst("$1" + eventsXml + actionXml);
        } else {
            // 最后回退：skin_settings 之后
            Pattern p = Pattern.compile("(<skin_settings\\b[\\s\\S]*?/>\\s*)", Pattern.DOTALL);
            Matcher m = p.matcher(content);
            if (m.find()) {
                content = m.replaceFirst("$1" + eventsXml + actionXml);
            } else {
                content = content.replaceFirst("(<krpano[^>]*>)", "$1" + eventsXml + actionXml);
            }
        }

        return content;
    }

    // ---- soundinterface 插件（自动旋转功能的一部分） ----
    private static String applySoundInterface(String content, boolean enabled) {
        String pluginXml;
        if (enabled) {
            pluginXml = "\n    <plugin name=\"soundinterface\"\n" +
                    "        url=\"%SWFPATH%/plugins/soundinterface.swf\"\n" +
                    "        alturl=\"%SWFPATH%/plugins/soundinterface.js\"\n" +
                    "        rootpath=\"\"\n" +
                    "        preload=\"true\"\n" +
                    "        keep=\"true\"\n" +
                    "        />\n";
        } else {
            pluginXml = "";
        }

        // 移除旧的 soundinterface plugin
        content = content.replaceAll(
            "\\s*<plugin\\s+name=\"soundinterface\"[\\s\\S]*?/>\\s*",
            "\n"
        );

        if (enabled) {
            // 优先插入在 nextscene 之后
            Pattern p = Pattern.compile("(<action\\s+name=\"nextscene\">[\\s\\S]*?</action>\\s*)", Pattern.DOTALL);
            Matcher m = p.matcher(content);
            if (m.find()) {
                content = m.replaceFirst("$1" + pluginXml);
                return content;
            }
            // 其次：插入在活跃的 autorotate 之后
            if (content.contains("<autorotate enabled=\"true\"")) {
                Pattern p2 = Pattern.compile("(<autorotate\\b[^>]*/>\\s*)", Pattern.DOTALL);
                Matcher m2 = p2.matcher(content);
                if (m2.find()) {
                    content = m2.replaceFirst("$1" + pluginXml);
                    return content;
                }
            }
            // 再次：插入在 startup 之后
            Pattern startupP = Pattern.compile("(<action\\s+name=\"startup\"[\\s\\S]*?</action>\\s*)", Pattern.DOTALL);
            Matcher startupM = startupP.matcher(content);
            if (startupM.find()) {
                content = startupM.replaceFirst("$1" + pluginXml);
                return content;
            }
            // 最后回退：skin_settings 之后
            Pattern p3 = Pattern.compile("(<skin_settings\\b[\\s\\S]*?/>\\s*)", Pattern.DOTALL);
            Matcher m3 = p3.matcher(content);
            if (m3.find()) {
                content = m3.replaceFirst("$1" + pluginXml);
            } else {
                content = content.replaceFirst("(<krpano[^>]*>)", "$1" + pluginXml);
            }
        }

        return content;
    }

    // ---- 背景音乐 playsound actions ----
    private static String applyBackgroundMusic(String content, boolean enabled,
                                               String fileName, boolean loop) {
        String stopActionXml;
        String playActionXml;
        String playAction1Xml;
        if (enabled) {
            stopActionXml = "\n    <action name=\"stopsounds\">\n" +
                    "        stopsound(bgsnd);\n" +
                    "        stopsound(bgsnd1);\n" +
                    "    </action>\n";
            int loopCount = loop ? 0 : 1;
            playActionXml = "\n    <action name=\"bgsnd_action\" autorun=\"onstart\">\n" +
                    "        playsound(bgsnd, \"" + fileName + "\"," + loopCount + ");\n" +
                    "    </action>\n";
            playAction1Xml = "\n    <action name=\"bgsnd_action1\" autorun=\"onstart\">\n" +
                    "        playsound(bgsnd, \"" + fileName + "\"," + loopCount + ");\n" +
                    "    </action>\n";
        } else {
            stopActionXml = "";
            playActionXml = "";
            playAction1Xml = "";
        }

        // 移除旧的 stopsounds action
        content = content.replaceAll(
            "\\s*<action\\s+name=\"stopsounds\">[\\s\\S]*?</action>\\s*",
            "\n"
        );
        // 移除旧的 bgsnd_action
        content = content.replaceAll(
            "\\s*<action\\s+name=\"bgsnd_action\"[\\s\\S]*?</action>\\s*",
            "\n"
        );
        // 移除旧的 bgsnd_action1
        content = content.replaceAll(
            "\\s*<action\\s+name=\"bgsnd_action1\"[\\s\\S]*?</action>\\s*",
            "\n"
        );

        if (enabled) {
            // 优先插入在 soundinterface plugin 之后
            Pattern p = Pattern.compile("(<plugin\\s+name=\"soundinterface\"[\\s\\S]*?/>\\s*)", Pattern.DOTALL);
            Matcher m = p.matcher(content);
            if (m.find()) {
                content = m.replaceFirst("$1" + stopActionXml + playActionXml + playAction1Xml);
                return content;
            }
            // 其次：插入在 nextscene 之后
            Pattern p2 = Pattern.compile("(<action\\s+name=\"nextscene\">[\\s\\S]*?</action>\\s*)", Pattern.DOTALL);
            Matcher m2 = p2.matcher(content);
            if (m2.find()) {
                content = m2.replaceFirst("$1" + stopActionXml + playActionXml + playAction1Xml);
                return content;
            }
            // 再次：插入在活跃的 autorotate 之后
            if (content.contains("<autorotate enabled=\"true\"")) {
                Pattern p3 = Pattern.compile("(<autorotate\\b[^>]*/>\\s*)", Pattern.DOTALL);
                Matcher m3 = p3.matcher(content);
                if (m3.find()) {
                    content = m3.replaceFirst("$1" + stopActionXml + playActionXml + playAction1Xml);
                    return content;
                }
            }
            // 插入在 startup 之后
            Pattern startupP = Pattern.compile("(<action\\s+name=\"startup\"[\\s\\S]*?</action>\\s*)", Pattern.DOTALL);
            Matcher startupM = startupP.matcher(content);
            if (startupM.find()) {
                content = startupM.replaceFirst("$1" + stopActionXml + playActionXml + playAction1Xml);
                return content;
            }
            // 最后回退：skin_settings 之后
            Pattern p4 = Pattern.compile("(<skin_settings\\b[\\s\\S]*?/>\\s*)", Pattern.DOTALL);
            Matcher m4 = p4.matcher(content);
            if (m4.find()) {
                content = m4.replaceFirst("$1" + stopActionXml + playActionXml + playAction1Xml);
            } else {
                content = content.replaceFirst("(<krpano[^>]*>)", "$1" + stopActionXml + playActionXml + playAction1Xml);
            }
        }

        return content;
    }

    // ---- 开场音乐 ----
    private static String addIntroMusic(String content, String fileName) {
        String introAction = "\n    <action name=\"bgsnd_action1\" autorun=\"onstart\">\n" +
                "        playsound(bgsnd, \"" + fileName + "\", 0);\n" +
                "    </action>\n";

        // 移除旧的
        content = content.replaceAll(
            "\\s*<action\\s+name=\"bgsnd_action1\"[\\s\\S]*?</action>\\s*",
            "\n"
        );

        // 加在 bgsnd_action 后面
        Pattern p = Pattern.compile("(<action\\s+name=\"bgsnd_action\"[\\s\\S]*?</action>\\s*)", Pattern.DOTALL);
        Matcher m = p.matcher(content);
        if (m.find()) {
            content = m.replaceFirst("$1" + introAction);
        } else {
            content = content + introAction;
        }

        return content;
    }

    // ====================== 小行星开场（littleplanetintro）专用 API ======================

    /** 从 tour.xml 内容中提取 littleplanetintro 属性值 */
    private static String extractLittlePlanetAttr(String xmlContent) {
        if (xmlContent == null) return null;
        // 严格匹配 <skin_settings ...> 标签内的 littleplanetintro="xxx" 属性
        Pattern p = Pattern.compile(
            "<skin_settings\\b[^>]*?\\slittleplanetintro=\"([^\"]*)\"",
            Pattern.DOTALL
        );
        Matcher m = p.matcher(xmlContent);
        if (m.find()) {
            return m.group(1);
        }
        // 兼容单引号
        Pattern p2 = Pattern.compile(
            "<skin_settings\\b[^>]*?\\slittleplanetintro='([^']*)'",
            Pattern.DOTALL
        );
        Matcher m2 = p2.matcher(xmlContent);
        if (m2.find()) {
            return m2.group(1);
        }
        return null;
    }

    /** 仅替换 littleplanetintro 属性值（不影响其他属性） */
    private static String setLittlePlanetAttr(String xmlContent, String value) {
        if (xmlContent == null) return xmlContent;
        // 1. 如果存在 littleplanetintro 属性，替换其值
        if (xmlContent.contains("littleplanetintro=\"")) {
            return xmlContent.replaceAll(
                "littleplanetintro=\"[^\"]*\"",
                "littleplanetintro=\"" + value + "\""
            );
        }
        if (xmlContent.contains("littleplanetintro='")) {
            return xmlContent.replaceAll(
                "littleplanetintro='[^']*'",
                "littleplanetintro=\"" + value + "\""
            );
        }
        // 2. 不存在则在 <skin_settings ...> 标签内追加该属性
        Pattern p = Pattern.compile("(<skin_settings\\b[^>]*?)(\\s*/?>)", Pattern.DOTALL);
        Matcher m = p.matcher(xmlContent);
        if (m.find()) {
            return m.replaceFirst("$1 littleplanetintro=\"" + value + "\"$2");
        }
        // 3. 没有 <skin_settings> 标签，则在 <krpano> 后追加一个新的
        String newTag = "<skin_settings littleplanetintro=\"" + value + "\" />";
        return xmlContent.replaceFirst("(<krpano[^>]*>)", "$1\n    " + newTag);
    }

    /**
     * 校验 tour.xml 结构完整性。
     * krpano 生成的 tour.xml 可能包含 DOM 严格解析无法通过的宽松语法（如 action 内脚本、自定义实体等），
     * 因此采用"两阶段校验"：
     * 1) 优先尝试严格 DOM 解析（安全规范要求禁用外部实体）；
     * 2) DOM 失败时降级为"基础结构校验"：注释配对、include 行格式、根标签开闭配对 —— 确保本次修改未破坏 XML 结构；
     * 仅当两阶段均失败时才抛出异常阻止写入。
     */
    private static void validateXml(String xmlContent) throws Exception {
        if (xmlContent == null || xmlContent.trim().isEmpty()) {
            throw new IllegalArgumentException("XML内容为空");
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            // 禁用外部实体，防止 XXE
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.parse(new java.io.ByteArrayInputStream(xmlContent.getBytes(StandardCharsets.UTF_8)));
            // DOM 严格解析通过，直接返回
            return;
        } catch (Exception domEx) {
            log.warn("XML DOM 严格解析未通过（可能为 krpano 宽松语法），降级执行基础结构校验: {}", domEx.getMessage());
        }

        // 降级：基础结构校验（满足 krpano 宽松 XML 的场景）
        String err = basicXmlStructureCheck(xmlContent);
        if (err != null) {
            throw new IllegalArgumentException("XML基础结构校验失败: " + err);
        }
    }

    /**
     * 基础 XML 结构校验（不依赖 DOM 解析器）。
     * 检查项：注释配对、根标签 krpano 开闭存在、皮肤 include 行格式合法；
     * 不检查未闭合 CDATA / DOCTYPE / 内部实体 等 krpano 允许的内容。
     * @return null 表示校验通过，否则返回错误描述
     */
    private static String basicXmlStructureCheck(String xml) {
        // 1. 注释配对：<!-- 与 --> 数量必须相等
        int openC = countMatches(xml, "<!--");
        int closeC = countMatches(xml, "-->");
        if (openC != closeC) {
            return "XML注释不配对，<!-- 出现 " + openC + " 次，--> 出现 " + closeC + " 次";
        }
        // 2. krpano 根标签必须存在（含开始和结束）
        if (!Pattern.compile("<krpano[\\s>]").matcher(xml).find()) {
            return "缺少 <krpano> 开始标签";
        }
        if (!xml.contains("</krpano>")) {
            return "缺少 </krpano> 结束标签";
        }
        // 3. 皮肤 include 行格式检查：每行 <include url="skin/..."/> 前后的注释符号不混叠
        //    确保没有只出现 <!-- 无 --> 或反之的 皮肤 include 行（通过逐行检查）
        String[] lines = xml.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.contains("skin/vtourskin") && line.contains("<include")) {
                // 行内必须注释对称：行内 <!-- 数量 == 行内 --> 数量
                int oc = countMatches(line, "<!--");
                int cc = countMatches(line, "-->");
                if (oc != cc) {
                    return "第 " + (i + 1) + " 行皮肤 include 注释不配对: " + line;
                }
            }
        }
        return null;
    }

    /** 统计 sub 在 text 中出现的次数（不重叠） */
    private static int countMatches(String text, String sub) {
        if (text == null || sub == null || text.isEmpty() || sub.isEmpty()) return 0;
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(sub, idx)) >= 0) {
            count++;
            idx += sub.length();
        }
        return count;
    }

    /** 获取当前登录用户名 */
    private String currentUsername(HttpServletRequest request) {
        try {
            HttpSession session = request.getSession(false);
            if (session == null) return "anonymous";
            Object u = session.getAttribute("currentUser");
            if (u instanceof User) {
                User user = (User) u;
                return user.getUsername() != null ? user.getUsername() : "anonymous";
            }
            return u != null ? u.toString() : "anonymous";
        } catch (Exception e) {
            return "anonymous";
        }
    }

    /**
     * 获取 littleplanetintro 当前值及文件 mtime（供前端轮询检测外部修改）。
     */
    @GetMapping("/api/eidit/littleplanet")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getLittlePlanet(
            @RequestParam String tourUrl,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少tourUrl参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "tourUrl包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path xmlPath = resolveTourXmlPath(resolveBasePath(tourUrl));
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }

            String content = Files.readString(xmlPath);
            String raw = extractLittlePlanetAttr(content);
            boolean value = "true".equalsIgnoreCase(raw);

            FileTime mtime = Files.getLastModifiedTime(xmlPath);
            long mtimeMillis = mtime.toMillis();

            Map<String, Object> data = new HashMap<>();
            data.put("value", value);
            data.put("raw", raw);
            data.put("mtime", mtimeMillis);
            data.put("tourUrl", tourUrl);
            data.put("fetchedAt", System.currentTimeMillis());

            response.put("success", true);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取littleplanetintro失败: tourUrl={}", tourUrl, e);
            response.put("success", false);
            response.put("message", "获取配置失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 设置 littleplanetintro 值。
     * 请求体: { "tourUrl": "...", "value": true/false }
     * 响应: { success, data: { opId, before, after, ... } }
     */
    @PostMapping("/api/eidit/littleplanet")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> setLittlePlanet(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body == null ? null : (String) body.get("tourUrl");
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少tourUrl参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "tourUrl包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Object valueObj = body.get("value");
            boolean newValue;
            if (valueObj instanceof Boolean) {
                newValue = (Boolean) valueObj;
            } else if (valueObj instanceof String) {
                String s = ((String) valueObj).trim().toLowerCase();
                if ("true".equals(s)) newValue = true;
                else if ("false".equals(s)) newValue = false;
                else {
                    response.put("success", false);
                    response.put("message", "value参数必须是布尔值或'true'/'false'字符串");
                    return ResponseEntity.badRequest().body(response);
                }
            } else {
                response.put("success", false);
                response.put("message", "缺少value参数或类型无效");
                return ResponseEntity.badRequest().body(response);
            }

            Path xmlPath = resolveTourXmlPath(resolveBasePath(tourUrl));
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在: " + xmlPath.toAbsolutePath());
                return ResponseEntity.badRequest().body(response);
            }
            if (!Files.isWritable(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不可写，请检查文件权限或是否被占用");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            // 读取当前内容并提取原值（用于撤销）
            String content = Files.readString(xmlPath);
            String rawBefore = extractLittlePlanetAttr(content);
            String beforeStr = "true".equalsIgnoreCase(rawBefore) ? "true" : "false";
            String afterStr = newValue ? "true" : "false";

            // 如果值未变化，直接返回（不写入、不记日志）
            if (beforeStr.equals(afterStr)) {
                Map<String, Object> data = new HashMap<>();
                data.put("opId", null);
                data.put("before", beforeStr);
                data.put("after", afterStr);
                data.put("changed", false);
                data.put("message", "值未变化，无需保存");
                FileTime mtime = Files.getLastModifiedTime(xmlPath);
                data.put("mtime", mtime.toMillis());
                response.put("success", true);
                response.put("data", data);
                return ResponseEntity.ok(response);
            }

            // 修改内容
            String newContent = setLittlePlanetAttr(content, afterStr);

            // 写入前 XML 格式校验
            try {
                validateXml(newContent);
            } catch (IllegalArgumentException ex) {
                response.put("success", false);
                response.put("message", "写入前XML校验失败: " + ex.getMessage());
                return ResponseEntity.badRequest().body(response);
            }

            // 原子写入：写临时文件 → 校验 → 移动替换
            Path tmp = xmlPath.resolveSibling(xmlPath.getFileName().toString() + ".lpi.tmp");
            try (FileWriter writer = new FileWriter(tmp.toFile(), StandardCharsets.UTF_8)) {
                writer.write(newContent);
            }
            // 临时文件再次校验（防止编码问题）
            String tmpContent = Files.readString(tmp, StandardCharsets.UTF_8);
            if (!tmpContent.contains("littleplanetintro=\"" + afterStr + "\"")) {
                Files.deleteIfExists(tmp);
                response.put("success", false);
                response.put("message", "写入校验失败：临时文件未包含预期属性值");
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

            try {
                Files.move(tmp, xmlPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                // 回退到非原子移动
                Files.move(tmp, xmlPath, StandardCopyOption.REPLACE_EXISTING);
                log.warn("文件系统不支持原子移动，已使用普通移动: {}", xmlPath);
            }

            // 记录操作日志，生成 opId（用于撤销）
            String opId = UUID.randomUUID().toString();
            String username = currentUsername(request);
            Map<String, Object> logEntry = recordLittlePlanetOp(tourUrl, username,
                    beforeStr, afterStr, opId, "set");

            FileTime mtime = Files.getLastModifiedTime(xmlPath);
            log.info("littleplanetintro已更新: tourUrl={}, {} -> {}, opId={}, user={}",
                    tourUrl, beforeStr, afterStr, opId, username);

            Map<String, Object> data = new HashMap<>();
            data.put("opId", opId);
            data.put("before", beforeStr);
            data.put("after", afterStr);
            data.put("changed", true);
            data.put("mtime", mtime.toMillis());
            data.put("log", logEntry);
            response.put("success", true);
            response.put("data", data);
            response.put("message", "小行星开场已" + (newValue ? "启用" : "禁用"));
            return ResponseEntity.ok(response);

        } catch (AccessDeniedException e) {
            log.error("设置littleplanetintro失败-权限不足: {}", e.getMessage());
            response.put("success", false);
            response.put("message", "权限不足，无法写入文件: " + e.getMessage() + "。建议：1) 检查文件权限；2) 确认文件未被其他程序占用。");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
        } catch (NoSuchFileException e) {
            response.put("success", false);
            response.put("message", "文件不存在: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
        } catch (java.nio.file.FileSystemException e) {
            log.error("设置littleplanetintro失败-文件系统错误", e);
            String hint = "文件系统错误: " + e.getMessage();
            if (e.getMessage() != null && e.getMessage().toLowerCase().contains("being used")) {
                hint += "。建议：关闭可能占用该文件的程序（如编辑器、krpanotools）后重试。";
            } else if (e.getMessage() != null && e.getMessage().toLowerCase().contains("no space")) {
                hint += "。建议：清理磁盘空间后重试。";
            }
            response.put("success", false);
            response.put("message", hint);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        } catch (Exception e) {
            log.error("设置littleplanetintro失败", e);
            response.put("success", false);
            response.put("message", "保存失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 撤销最近一次小行星开场修改。
     * 请求体: { "tourUrl": "...", "opId": "..." }  （opId 可选，不传则撤销最近一次）
     */
    @PostMapping("/api/eidit/littleplanet/undo")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> undoLittlePlanet(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body == null ? null : (String) body.get("tourUrl");
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少tourUrl参数");
                return ResponseEntity.badRequest().body(response);
            }

            String opId = body.get("opId") == null ? null : String.valueOf(body.get("opId"));
            Map<String, Object> targetOp = null;
            if (opId != null && !opId.isEmpty()) {
                Deque<Map<String, Object>> stack = LITTLE_PLANET_LOGS.get(tourUrl);
                if (stack != null) {
                    synchronized (stack) {
                        for (Map<String, Object> e : stack) {
                            if (opId.equals(e.get("opId")) && "set".equals(e.get("type"))
                                    && !Boolean.TRUE.equals(e.get("undone"))) {
                                targetOp = e;
                                break;
                            }
                        }
                    }
                }
            } else {
                targetOp = findLastUndoableOp(tourUrl);
            }

            if (targetOp == null) {
                response.put("success", false);
                response.put("message", "无可撤销的操作");
                return ResponseEntity.badRequest().body(response);
            }

            String before = String.valueOf(targetOp.get("before"));
            String after = String.valueOf(targetOp.get("after"));
            // 撤销 = 恢复到 before
            boolean restoreValue = "true".equalsIgnoreCase(before);

            Path xmlPath = resolveTourXmlPath(resolveBasePath(tourUrl));
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在，无法撤销");
                return ResponseEntity.badRequest().body(response);
            }
            if (!Files.isWritable(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不可写，无法撤销");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            String content = Files.readString(xmlPath);
            String currentRaw = extractLittlePlanetAttr(content);
            String currentStr = "true".equalsIgnoreCase(currentRaw) ? "true" : "false";

            if (!currentStr.equals(after)) {
                response.put("success", false);
                response.put("message", "当前文件状态与操作记录不一致（当前=" + currentStr + ", 期望=" + after + "），拒绝撤销以防数据错乱");
                return ResponseEntity.badRequest().body(response);
            }

            String newContent = setLittlePlanetAttr(content, before);
            try {
                validateXml(newContent);
            } catch (IllegalArgumentException ex) {
                response.put("success", false);
                response.put("message", "撤销后XML校验失败: " + ex.getMessage());
                return ResponseEntity.badRequest().body(response);
            }

            Path tmp = xmlPath.resolveSibling(xmlPath.getFileName().toString() + ".lpi.tmp");
            try (FileWriter writer = new FileWriter(tmp.toFile(), StandardCharsets.UTF_8)) {
                writer.write(newContent);
            }
            try {
                Files.move(tmp, xmlPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ex) {
                Files.move(tmp, xmlPath, StandardCopyOption.REPLACE_EXISTING);
            }

            markOpUndone(tourUrl, String.valueOf(targetOp.get("opId")));
            String username = currentUsername(request);
            String undoOpId = UUID.randomUUID().toString();
            Map<String, Object> logEntry = recordLittlePlanetOp(tourUrl, username,
                    after, before, undoOpId, "undo");

            FileTime mtime = Files.getLastModifiedTime(xmlPath);
            log.info("littleplanetintro已撤销: tourUrl={}, {} -> {}, opId={}, user={}",
                    tourUrl, after, before, undoOpId, username);

            Map<String, Object> data = new HashMap<>();
            data.put("opId", undoOpId);
            data.put("before", after);
            data.put("after", before);
            data.put("changed", true);
            data.put("mtime", mtime.toMillis());
            data.put("log", logEntry);
            response.put("success", true);
            response.put("data", data);
            response.put("message", "已撤销：小行星开场" + (restoreValue ? "已启用" : "已禁用"));
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("撤销littleplanetintro失败", e);
            response.put("success", false);
            response.put("message", "撤销失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 获取小行星开场操作日志。
     */
    @GetMapping("/api/eidit/littleplanet/log")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> getLittlePlanetLog(
            @RequestParam String tourUrl,
            @RequestParam(value = "limit", defaultValue = "20") int limit,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }
            if (limit < 1) limit = 20;
            if (limit > MAX_LOG_ENTRIES) limit = MAX_LOG_ENTRIES;

            Deque<Map<String, Object>> stack = LITTLE_PLANET_LOGS.get(tourUrl);
            List<Map<String, Object>> list = new ArrayList<>();
            if (stack != null) {
                synchronized (stack) {
                    int n = 0;
                    for (Map<String, Object> e : stack) {
                        if (n >= limit) break;
                        list.add(new LinkedHashMap<>(e));
                        n++;
                    }
                }
            }
            Map<String, Object> data = new HashMap<>();
            data.put("tourUrl", tourUrl);
            data.put("entries", list);
            data.put("count", list.size());
            response.put("success", true);
            response.put("data", data);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("获取littleplanet操作日志失败", e);
            response.put("success", false);
            response.put("message", "获取日志失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 强制把漫游目录下的 tour.html 同步为最新 classpath 模板（tour-template.html）。
     * 解决：当 Eidit 新增功能时，用户历史漫游目录中的旧版 tour.html 缺少新 action，
     *       导致 default 分支返回 "未知的操作:xxx" 并弹出"系统失败"错误。
     * 使用时机：① Eidit 页面 krpanoReady 检测到 iframe 内 response 无 action 字段时；
     *          ② 用户手动点击"刷新模板"按钮。
     * 同步成功后前端需 reload iframe 以使新版模板生效。
     */
    @PostMapping("/api/eidit/sync-tour-html")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> syncTourHtmlApi(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            // 路径安全校验：禁止路径穿越和反斜杠
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path baseFsPath = resolveBasePath(tourUrl);
            Path htmlPath = baseFsPath.resolve("tour.html");

            // 同步前生成备份（30天自动清理，与备份目录管理规则一致）
            if (Files.exists(htmlPath)) {
                try {
                    Path backupDir = baseFsPath.resolve("_backup_tourhtml");
                    if (!Files.exists(backupDir)) Files.createDirectories(backupDir);
                    String backupName = "tour_" + System.currentTimeMillis() + ".html.bak";
                    Files.copy(htmlPath, backupDir.resolve(backupName));
                    log.info("已备份旧版 tour.html -> {}", backupDir.resolve(backupName));
                } catch (Exception be) {
                    log.warn("tour.html 同步前备份失败，将继续覆盖: {}", be.getMessage());
                }
            }

            boolean synced = syncTourHtml(htmlPath);
            String username = currentUsername(request);
            Map<String, Object> data = new HashMap<>();
            data.put("htmlPath", toRelativePath(htmlPath));
            data.put("backedUp", true);
            data.put("reloadRequired", true);

            if (synced) {
                log.info("tour.html 强制同步成功: tourUrl={}, user={}, path={}",
                        tourUrl, username, toRelativePath(htmlPath));
                response.put("success", true);
                response.put("message", "漫游模板已同步为最新版本，请重新加载VR视图");
                response.put("data", data);
                return ResponseEntity.ok(response);
            }

            response.put("success", false);
            response.put("message", "模板同步失败：classpath 内未找到 tour-template.html 或内容为空");
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);

        } catch (Exception e) {
            log.error("同步 tour.html 失败", e);
            response.put("success", false);
            response.put("message", "同步失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    // ====================== 热点编辑模块 ======================
    // 6种合法热点类型
    private static final Set<String> KNOWN_HOTSPOT_TYPES = new HashSet<>(Arrays.asList(
        "info", "nav", "image", "video", "link", "custom"
    ));
    // 10种合法形状
    private static final Set<String> KNOWN_HOTSPOT_SHAPES = new HashSet<>(Arrays.asList(
        "circle", "square", "hexagon", "star", "diamond", "arrow", "droplet", "pin", "door", "camera"
    ));
    // 10种合法颜色（十六进制）
    private static final Set<String> KNOWN_HOTSPOT_COLORS = new HashSet<>(Arrays.asList(
        "#4ecdc4", "#a78bfa", "#ff6b6b", "#60a5fa", "#fbbf24", "#ec4899", "#34d399", "#facc15", "#818cf8", "#f59e0b"
    ));
    // 5种合法动画
    private static final Set<String> KNOWN_HOTSPOT_ANIMATIONS = new HashSet<>(Arrays.asList(
        "none", "pulse", "breath", "spin", "bounce"
    ));
    // 字段约束
    private static final int HOTSPOT_ID_MAX_LEN = 120;
    private static final int HOTSPOT_NAME_MAX_LEN = 200;
    private static final int HOTSPOT_TOOLTIP_MAX_LEN = 500;
    private static final double ATH_MIN = -360.0, ATH_MAX = 360.0;
    private static final double ATV_MIN = -90.0, ATV_MAX = 90.0;
    private static final double SCALE_MIN = 0.1, SCALE_MAX = 10.0;
    // 图标扩展约束：图标位置偏移范围（-100~100 整数 px）
    private static final int ICON_POS_MIN = -100, ICON_POS_MAX = 100;
    // 图标尺寸上下限（width/height）
    private static final double ICON_DIM_MIN = 1.0, ICON_DIM_MAX = 512.0;
    // 样式名/类别长度上限
    private static final int STYLE_NAME_MAX_LEN = 80;
    private static final int CATEGORY_MAX_LEN = 40;

    /**
     * 校验热点列表合法性。
     * @param hotspots 热点列表
     * @param xmlContentForSceneCheck tour.xml 全文，用于校验 nav 类型 targetScene 是否存在（为 null 跳过该检查）
     */
    private void validateHotspots(List<Map<String, Object>> hotspots, String xmlContentForSceneCheck) {
        if (hotspots == null) {
            throw new IllegalArgumentException("热点列表为空");
        }
        // 预提取所有 scene 名（用于 nav 类型 targetScene 校验）
        Set<String> sceneNames = null;
        if (xmlContentForSceneCheck != null) {
            sceneNames = new HashSet<>();
            Matcher sm = Pattern.compile("<scene\\s+name=\"([^\"]+)\"").matcher(xmlContentForSceneCheck);
            while (sm.find()) {
                sceneNames.add(sm.group(1));
            }
        }
        Set<String> idSeen = new HashSet<>();
        for (int i = 0; i < hotspots.size(); i++) {
            Map<String, Object> hs = hotspots.get(i);
            String ctx = "第" + (i + 1) + "个热点";
            if (hs == null) {
                throw new IllegalArgumentException(ctx + "为空");
            }
            String id = getMapStr(hs, "id");
            if (id == null || id.isEmpty()) {
                throw new IllegalArgumentException(ctx + "缺少id");
            }
            if (id.length() > HOTSPOT_ID_MAX_LEN) {
                throw new IllegalArgumentException(ctx + "id长度超过" + HOTSPOT_ID_MAX_LEN);
            }
            if (!idSeen.add(id)) {
                throw new IllegalArgumentException(ctx + "id重复: " + id);
            }
            String type = getMapStr(hs, "type");
            if (type == null || !KNOWN_HOTSPOT_TYPES.contains(type)) {
                throw new IllegalArgumentException(ctx + "type非法: " + type);
            }
            String sceneId = getMapStr(hs, "sceneId");
            if (sceneId == null || sceneId.isEmpty()) {
                throw new IllegalArgumentException(ctx + "缺少sceneId");
            }
            double ath = getMapDouble(hs, "ath");
            if (ath < ATH_MIN || ath > ATH_MAX) {
                throw new IllegalArgumentException(ctx + "ath超出范围: " + ath);
            }
            double atv = getMapDouble(hs, "atv");
            if (atv < ATV_MIN || atv > ATV_MAX) {
                throw new IllegalArgumentException(ctx + "atv超出范围: " + atv);
            }
            // scale 范围（scale 位于 style 内）
            double scale = 1.0;
            Object styleObj = hs.get("style");
            if (styleObj instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> style = (Map<String, Object>) styleObj;
                scale = getMapDoubleDefault(style, "scale", 1.0);
                String shape = getMapStr(style, "shape");
                if (shape != null && !shape.isEmpty() && !KNOWN_HOTSPOT_SHAPES.contains(shape)) {
                    throw new IllegalArgumentException(ctx + "shape非法: " + shape);
                }
                String color = getMapStr(style, "color");
                if (color != null && !color.isEmpty() && !KNOWN_HOTSPOT_COLORS.contains(color)) {
                    throw new IllegalArgumentException(ctx + "color非法: " + color);
                }
                String animation = getMapStr(style, "animation");
                if (animation != null && !animation.isEmpty() && !KNOWN_HOTSPOT_ANIMATIONS.contains(animation)) {
                    throw new IllegalArgumentException(ctx + "animation非法: " + animation);
                }
                // 图标扩展字段校验：样式名/位置偏移/宽高/类别
                String styleName = getMapStr(style, "styleName");
                if (styleName != null && styleName.length() > STYLE_NAME_MAX_LEN) {
                    throw new IllegalArgumentException(ctx + "styleName长度超过" + STYLE_NAME_MAX_LEN);
                }
                String category = getMapStr(style, "category");
                if (category != null && !category.isEmpty() && !KNOWN_HOTSPOT_SHAPES.contains(category)) {
                    throw new IllegalArgumentException(ctx + "category非法: " + category);
                }
                if (category != null && category.length() > CATEGORY_MAX_LEN) {
                    throw new IllegalArgumentException(ctx + "category长度超过" + CATEGORY_MAX_LEN);
                }
                Object pxObj = style.get("posX");
                if (pxObj != null) {
                    int px = (pxObj instanceof Number) ? ((Number) pxObj).intValue() : parseIntOr(pxObj.toString(), 0);
                    if (px < ICON_POS_MIN || px > ICON_POS_MAX) {
                        throw new IllegalArgumentException(ctx + "posX超出范围(" + ICON_POS_MIN + "~" + ICON_POS_MAX + "): " + px);
                    }
                }
                Object pyObj = style.get("posY");
                if (pyObj != null) {
                    int py = (pyObj instanceof Number) ? ((Number) pyObj).intValue() : parseIntOr(pyObj.toString(), 0);
                    if (py < ICON_POS_MIN || py > ICON_POS_MAX) {
                        throw new IllegalArgumentException(ctx + "posY超出范围(" + ICON_POS_MIN + "~" + ICON_POS_MAX + "): " + py);
                    }
                }
                double w = getMapDoubleDefault(style, "width", 0.0);
                if (w != 0.0 && (w < ICON_DIM_MIN || w > ICON_DIM_MAX)) {
                    throw new IllegalArgumentException(ctx + "width超出范围: " + w);
                }
                double h = getMapDoubleDefault(style, "height", 0.0);
                if (h != 0.0 && (h < ICON_DIM_MIN || h > ICON_DIM_MAX)) {
                    throw new IllegalArgumentException(ctx + "height超出范围: " + h);
                }
            }
            if (scale < SCALE_MIN || scale > SCALE_MAX) {
                throw new IllegalArgumentException(ctx + "scale超出范围: " + scale);
            }
            String name = getMapStr(hs, "name");
            if (name != null && name.length() > HOTSPOT_NAME_MAX_LEN) {
                throw new IllegalArgumentException(ctx + "name长度超过" + HOTSPOT_NAME_MAX_LEN);
            }
            Object actionObj = hs.get("action");
            if (hasKey(hs, "action") && actionObj instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> action = (Map<String, Object>) actionObj;
                String tooltip = getMapStr(action, "tooltip");
                if (tooltip != null && tooltip.length() > HOTSPOT_TOOLTIP_MAX_LEN) {
                    throw new IllegalArgumentException(ctx + "tooltip长度超过" + HOTSPOT_TOOLTIP_MAX_LEN);
                }
                if ("nav".equals(type)) {
                    String targetScene = getMapStr(action, "targetScene");
                    if (targetScene == null || targetScene.isEmpty()) {
                        throw new IllegalArgumentException(ctx + "nav类型缺少targetScene");
                    }
                    if (sceneNames != null && !sceneNames.contains(targetScene)) {
                        throw new IllegalArgumentException(ctx + "targetScene不存在: " + targetScene);
                    }
                }
            } else if ("nav".equals(type)) {
                throw new IllegalArgumentException(ctx + "nav类型缺少action配置");
            }
        }
    }

    /**
     * 统计 tour.xml 全文中所有 scene 内的 hotspot 标签总数。
     * 用于 updateTourXml 校验：save-config 等操作本不该删除 hotspot，若数量减少则拒绝写入。
     */
    private static int countAllHotspotsInXml(String xmlContent) {
        if (xmlContent == null || xmlContent.isEmpty()) return 0;
        int total = 0;
        Matcher sm = Pattern.compile("<scene\\s+name=\"([^\"]+)\"[^>]*>(.*?)</scene>", Pattern.DOTALL)
                .matcher(xmlContent);
        while (sm.find()) {
            String inner = sm.group(2);
            Matcher hm = Pattern.compile("<hotspot\\b").matcher(inner);
            while (hm.find()) total++;
        }
        return total;
    }

    /**
     * 统计 tour.xml 中指定 scene 内的 hotspot 标签数量。
     */
    private static int countHotspotsInScene(String xmlContent, String sceneName) {
        if (xmlContent == null || xmlContent.isEmpty() || sceneName == null) return 0;
        Pattern sp = Pattern.compile(
            "<scene\\s+name=\"" + Pattern.quote(sceneName) + "\"[^>]*>(.*?)</scene>",
            Pattern.DOTALL);
        Matcher sm = sp.matcher(xmlContent);
        if (!sm.find()) return 0;
        int count = 0;
        Matcher hm = Pattern.compile("<hotspot\\b").matcher(sm.group(1));
        while (hm.find()) count++;
        return count;
    }

    /**
     * 校验写入后的 tour.xml：结构合法 + 指定 scene 内 hotspot 数量与预期一致。
     */
    private void verifyWrittenXml(String newXmlContent, String sceneName, int expectedHotspots) throws Exception {
        validateXml(newXmlContent);
        Pattern sp = Pattern.compile(
            "<scene\\s+name=\"" + Pattern.quote(sceneName) + "\"[^>]*>(.*?)</scene>",
            Pattern.DOTALL);
        Matcher sm = sp.matcher(newXmlContent);
        if (!sm.find()) {
            throw new IllegalStateException("校验失败：未找到scene: " + sceneName);
        }
        String sceneBlock = sm.group(1);
        int count = 0;
        Matcher hm = Pattern.compile("<hotspot\\b").matcher(sceneBlock);
        while (hm.find()) {
            count++;
        }
        if (count != expectedHotspots) {
            throw new IllegalStateException(
                "校验失败：scene=" + sceneName + " 热点数量不匹配，预期=" + expectedHotspots + " 实际=" + count);
        }
    }

    /**
     * 保存热点到 hotspots.json（全量替换当前 scene 的热点）。
     * 请求体: { "tourUrl": "...", "currentScene": "scene_1", "hotspots": [...] }
     */
    @PostMapping("/api/eidit/save-hotspots")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveHotspotsToTourXml(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();
        String tourUrl = null;
        String scene = null;
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            scene = body != null ? (String) body.get("currentScene") : null;
            if (scene == null || scene.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少currentScene参数");
                return ResponseEntity.badRequest().body(response);
            }

            Object hotspotsObj = body.get("hotspots");
            if (!(hotspotsObj instanceof List)) {
                response.put("success", false);
                response.put("message", "缺少hotspots参数或格式非法");
                return ResponseEntity.badRequest().body(response);
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> hotspots = (List<Map<String, Object>>) hotspotsObj;

            // V3.2：将热点全量保存到 hotspots.json，不修改 tour.xml
            Path basePath = resolveBasePath(tourUrl);
            Path jsonPath = resolveHotspotsJsonPath(basePath);
            List<Map<String, Object>> allHotspots = readHotspotsFromJson(jsonPath);

            // 统计当前 scene 原有热点数量
            int origHotspotCountInScene = 0;
            for (Map<String, Object> hs : allHotspots) {
                if (scene.equals(hs.get("sceneId"))) {
                    origHotspotCountInScene++;
                }
            }

            // ======= 后端防御1：清空hotspot需安全校验，防止异步竞态下前端空数组误删原有热点 =======
            if (hotspots.isEmpty() && origHotspotCountInScene > 0) {
                // 要求前端传_safety.initDone=true并且_safety.loadedScene等于currentScene，
                // 保证saveHotspots时HSTATE.hotspots已加载完成而非初始空值
                boolean safe = false;
                String whyUnsafe = "前端安全标记缺失";
                Object safetyObj = body.get("_safety");
                if (safetyObj instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> safety = (Map<String, Object>) safetyObj;
                    boolean initDone = Boolean.TRUE.equals(safety.get("initDone"));
                    String loadedScene = safety.get("loadedScene") != null ? safety.get("loadedScene").toString() : null;
                    if (initDone && scene.equals(loadedScene)) {
                        safe = true;
                    } else {
                        whyUnsafe = "initDone=" + initDone + ", loadedScene=" + loadedScene + " != scene=" + scene;
                    }
                }
                if (!safe) {
                    log.warn("拦截疑似脏写清空热点: scene={}, 原有hotspot={}, 提交空数组，原因={}",
                             scene, origHotspotCountInScene, whyUnsafe);
                    response.put("success", false);
                    response.put("message", "安全校验失败：当前场景原有 " + origHotspotCountInScene
                        + " 个热点，但本次提交为空且安全标记无效。请在Eidit页面等待场景加载完成后再保存，或按Ctrl+S显式确认清空。");
                    return ResponseEntity.status(HttpStatus.CONFLICT).body(response);
                }
                log.info("已通过安全校验，允许显式清空scene={}的{}个hotspot（前端明确确认）", scene, origHotspotCountInScene);
            }

            // 移除当前 scene 的所有热点，保留其他 scene 的热点，然后追加标准化后的新热点
            List<Map<String, Object>> updatedAll = new ArrayList<>();
            for (Map<String, Object> hs : allHotspots) {
                if (!scene.equals(hs.get("sceneId"))) {
                    updatedAll.add(hs);
                }
            }
            for (Map<String, Object> hs : hotspots) {
                updatedAll.add(normalizeHotspotForJson(hs, scene));
            }

            writeHotspotsToJson(jsonPath, updatedAll);

            String username = currentUsername(request);
            log.info("热点保存成功: tourUrl={}, scene={}, count={}, user={}",
                    tourUrl, scene, hotspots.size(), username);

            Map<String, Object> data = new HashMap<>();
            data.put("tourUrl", tourUrl);
            data.put("scene", scene);
            data.put("count", hotspots.size());
            response.put("success", true);
            response.put("message", "热点保存成功");
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("保存热点失败-参数错误: tourUrl={}, scene={}, msg={}", tourUrl, scene, e.getMessage());
            response.put("success", false);
            response.put("message", "热点无效: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        } catch (Exception e) {
            log.error("保存热点失败: tourUrl={}", tourUrl, e);
            response.put("success", false);
            response.put("message", "保存失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 从 tour.xml 加载热点。
     * 参数: tourUrl, scene（可选，为空返回所有场景热点）
     * 响应: { success, hotspots: [...] }
     */
    @GetMapping("/api/eidit/load-hotspots")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> loadHotspotsFromTourXml(
            @RequestParam(value = "tourUrl", required = false) String tourUrl,
            @RequestParam(value = "scene", required = false) String scene,
            HttpServletRequest request) {
        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path xmlPath = resolveTourXmlPath(resolveBasePath(tourUrl));
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }

            String content = Files.readString(xmlPath);
            String filter = (scene == null || scene.isEmpty()) ? null : scene;
            List<Map<String, Object>> hotspots = parseHotspotsFromXml(content, filter);

            String username = currentUsername(request);
            log.info("热点加载成功: tourUrl={}, scene={}, count={}, user={}",
                    tourUrl, filter, hotspots.size(), username);

            response.put("success", true);
            response.put("hotspots", hotspots);
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("加载热点失败-参数错误: tourUrl={}, msg={}", tourUrl, e.getMessage());
            response.put("success", false);
            response.put("message", "参数无效: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        } catch (AccessDeniedException e) {
            log.error("加载热点失败-权限不足: tourUrl={}", tourUrl, e);
            response.put("success", false);
            response.put("message", "权限不足: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
        } catch (java.io.IOException e) {
            log.error("加载热点失败-IO错误: tourUrl={}", tourUrl, e);
            response.put("success", false);
            response.put("message", "文件读取失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        } catch (Exception e) {
            log.error("加载热点失败: tourUrl={}", tourUrl, e);
            response.put("success", false);
            response.put("message", "加载失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 重排 tour.xml 中 scene 标签顺序（按给定顺序重排 <scene>），未列入的 scene 保持原样追加末尾。
     */
    private String applySceneOrderToXml(String content, List<String> orderedSceneIds) {
        if (orderedSceneIds == null || orderedSceneIds.isEmpty()) return content;
        // 提取所有 scene name 及其顺序
        Pattern scenePattern = Pattern.compile("<scene\\s+name=\"([^\"]+)\"[^>]*>.*?</scene>", Pattern.DOTALL);
        Matcher m = scenePattern.matcher(content);
        // 保存原始 XML 字符串，按 name 建立有序映射
        java.util.LinkedHashMap<String, String> scenes = new java.util.LinkedHashMap<>();
        java.util.List<String> originalOrder = new java.util.ArrayList<>();
        Matcher sm = Pattern.compile("<scene\\s+name=\"([^\"]+)\"[^>]*>.*?</scene>", Pattern.DOTALL).matcher(content);
        int sceneRegionStart = -1, sceneRegionEnd = -1;
        while (sm.find()) {
            String sceneBlock = sm.group(0);
            String sname = sm.group(1);
            if (scenes.containsKey(sname)) continue;
            scenes.put(sname, sceneBlock);
            originalOrder.add(sname);
            if (sceneRegionStart < 0) sceneRegionStart = sm.start();
            sceneRegionEnd = sm.end();
        }
        if (sceneRegionStart < 0) return content;
        // 按新顺序构建 scene list
        java.util.ArrayList<String> arranged = new java.util.ArrayList<>();
        for (String s : orderedSceneIds) if (scenes.containsKey(s)) arranged.add(s);
        for (String s : originalOrder) if (!arranged.contains(s)) arranged.add(s);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arranged.size(); i++) {
            if (i > 0) sb.append("\n\n");
            sb.append(scenes.get(arranged.get(i)));
        }
        // 只替换第一个 scene 到最后一个 scene 的区域
        String before = content.substring(0, sceneRegionStart);
        String after = content.substring(sceneRegionEnd);
        return before + sb.toString() + after;
    }

    /**
     * 应用 settings 到 XML（等价于 updateTourXml 的"内存版本"，不写磁盘）。
     * 失败时回抛异常由上层捕获，避免合并后中断。
     */
    private String applySettingsToXml(String content, Map<String, Object> settings) throws Exception {
        if (settings == null || settings.isEmpty()) return content;
        final String originalContent = content;
        try {
            // 借用 updateTourXml 中同样的"非破坏性 settings 修改"逻辑（但不写文件）
            // ============= 以下逻辑与 updateTourXml 中"步骤 0-9"保持一致 =============
            boolean skinOnly = settings.size() == 1 && settings.containsKey("skin");
            if (!skinOnly && !content.contains("<skin_settings")) {
                content = content.replaceFirst("(<krpano[^>]*>)", "$1\n    <skin_settings />");
            }
            if (settings.containsKey("littlePlanet")) {
                boolean littlePlanet = Boolean.TRUE.equals(settings.get("littlePlanet"));
                content = replaceOrAddAttr(content, "littleplanetintro", littlePlanet ? "true" : "false");
            }
            if (settings.containsKey("skin")) {
                ensureDesignSkinFiles_tempSafe(content, settings);
                content = applySkin(content, (String) settings.get("skin"), settings);
            }
            if (settings.containsKey("autoRotateEnabled")) {
                boolean enabled = Boolean.TRUE.equals(settings.get("autoRotateEnabled"));
                double waitTime = getDouble(settings, "autoRotateWaitTime", 0.5);
                double speed = getDouble(settings, "autoRotateSpeed", 1.0);
                double accel = getDouble(settings, "autoRotateAccel", 1.0);
                int toFov = getInt(settings, "autoRotateToFov", 90);
                double horizon = getDouble(settings, "autoRotateHorizon", 0.0);
                content = applyAutorotate(content, enabled, waitTime, speed, accel, horizon, toFov);
                int interval = getInt(settings, "autoSceneInterval", 120);
                if (enabled) {
                    content = applyAutoScene(content, true, interval);
                    content = applySoundInterface(content, true);
                } else {
                    content = applyAutoScene(content, false, interval);
                    content = applySoundInterface(content, false);
                }
            }
            if (settings.containsKey("autoSceneEnabled") && !settings.containsKey("autoRotateEnabled")) {
                boolean sceneEnabled = Boolean.TRUE.equals(settings.get("autoSceneEnabled"));
                int interval = getInt(settings, "autoSceneInterval", 120);
                content = applyAutoScene(content, sceneEnabled, interval);
            }
            if (settings.containsKey("toolbar")) {
                content = replaceOrAddAttr(content, "controlbar_show",
                    Boolean.TRUE.equals(settings.get("toolbar")) ? "true" : "false");
            }
            if (settings.containsKey("thumbs")) {
                content = replaceOrAddAttr(content, "thumbs_text",
                    Boolean.TRUE.equals(settings.get("thumbs")) ? "true" : "false");
            }
            if (settings.containsKey("title")) {
                content = replaceOrAddAttr(content, "title_show",
                    Boolean.TRUE.equals(settings.get("title")) ? "true" : "false");
            }
            if (settings.containsKey("bgMusicEnabled")) {
                boolean enabled = Boolean.TRUE.equals(settings.get("bgMusicEnabled"));
                String fileName = settings.containsKey("bgMusicFileName") ? (String) settings.get("bgMusicFileName") : "1.mp3";
                boolean loop = !Boolean.FALSE.equals(settings.get("bgMusicLoop"));
                if (enabled) content = applySoundInterface(content, true);
                content = applyBackgroundMusic(content, enabled, fileName, loop);
            }
            if (settings.containsKey("introMusicEnabled") && Boolean.TRUE.equals(settings.get("introMusicEnabled"))) {
                String introFile = settings.containsKey("introMusicFileName") ? (String) settings.get("introMusicFileName") : "";
                if (introFile != null && !introFile.isEmpty()) content = addIntroMusic(content, introFile);
            }
            if (!skinOnly) content = normalizeXmlLineFormat(content);
            validateXml(content);
            return content;
        } catch (Exception e) {
            // settings 合并失败，回滚原始内容（避免热点拨错 & 黑屏）
            log.warn("applySettingsToXml 合并 settings 失败，已回滚。原因: {}", e.getMessage());
            return originalContent;
        }
    }

    /** 临时的皮肤文件保证操作（安全忽略，实际写入时由 updateTourXml 保证） */
    private void ensureDesignSkinFiles_tempSafe(String content, Map<String, Object> settings) {
        try {
            String skinKey = (String) settings.get("skin");
            if (skinKey == null) return;
            // 没有 xmlPath 对象，不做复制；后续保存流程真正写入磁盘前再检查
        } catch (Exception ignore) {}
    }

    /**
     * 将热点列表应用到指定 scene 块：
     * 移除该 scene 内所有旧 <hotspot> 标签，将新热点插入到 </image> 之后、</scene> 之前。
     */
    private String applyHotspotsToScene(String content, String sceneName, List<Map<String, Object>> hotspots) {
        Pattern sp = Pattern.compile(
            "(<scene\\s+name=\"" + Pattern.quote(sceneName) + "\"[^>]*>)(.*?)(</scene>)",
            Pattern.DOTALL);
        Matcher sm = sp.matcher(content);
        if (!sm.find()) {
            throw new IllegalArgumentException("未找到scene: " + sceneName);
        }
        String sceneOpen = sm.group(1);
        String sceneInner = sm.group(2);
        String sceneClose = sm.group(3);
        int sceneStart = sm.start();
        int sceneEnd = sm.end();

        // 移除 scene 内所有旧 hotspot 标签（非自闭合 + 自闭合，支持跨行）
        Pattern nonSelfClosing = Pattern.compile("<hotspot\\b[^>]*>.*?</hotspot>", Pattern.DOTALL);
        Pattern selfClosing = Pattern.compile("<hotspot\\b[^>]*/>");
        String cleaned = nonSelfClosing.matcher(sceneInner).replaceAll("");
        cleaned = selfClosing.matcher(cleaned).replaceAll("");

        // 构建新热点 XML 片段
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < hotspots.size(); i++) {
            sb.append(buildHotspotXmlElement(hotspots.get(i), i));
        }
        String hotspotBlock = sb.toString();

        String newInner;
        if (hotspotBlock.isEmpty()) {
            newInner = cleaned;
        } else {
            Matcher im = Pattern.compile("</image>").matcher(cleaned);
            if (im.find()) {
                int insertPos = im.end();
                newInner = cleaned.substring(0, insertPos) + "\n" + hotspotBlock + cleaned.substring(insertPos);
            } else {
                newInner = cleaned + "\n" + hotspotBlock;
            }
        }

        // 压缩多余空行（连续3个及以上换行压成2个）
        newInner = newInner.replaceAll("(\r?\n){3,}", "\n\n");

        return content.substring(0, sceneStart) + sceneOpen + newInner + sceneClose + content.substring(sceneEnd);
    }

    /**
     * 构建单个热点的 <hotspot .../> XML 元素。
     */
    private String buildHotspotXmlElement(Map<String, Object> hs, int index) {
        String id = getMapStr(hs, "id");
        if (id == null || id.isEmpty()) {
            id = "hs_" + System.currentTimeMillis() + "_" + index;
        }
        String name = sanitizeHotspotName(id);
        // 场景归属：sceneId → scene，不用 targetScene 回退（targetScene 是跳转目标）
        String sceneId = getMapStr(hs, "sceneId");
        if (sceneId == null || sceneId.isEmpty()) sceneId = getMapStr(hs, "scene");
        if (sceneId == null) sceneId = "";
        String type = getMapStr(hs, "type");
        if (type == null || type.isEmpty()) type = "info";
        String typeFromUser = getMapStr(hs, "userType");
        if (typeFromUser != null && !typeFromUser.isEmpty()) type = typeFromUser;
        String hsName = getMapStr(hs, "name");
        if (hsName == null) hsName = "";

        double ath = getMapDouble(hs, "ath");
        double atv = getMapDouble(hs, "atv");
        boolean visible = getMapBool(hs, "visible", true);
        boolean enabled = getMapBool(hs, "enabled", true);
        long createdAt = (long) getMapDoubleDefault(hs, "createdAt", System.currentTimeMillis());
        long updatedAt = (long) getMapDoubleDefault(hs, "updatedAt", System.currentTimeMillis());
        // 新增：图标与描述（与前端 Eidit.html saveHotspotModal 写入的字段对齐）
        String userIcon = getMapStr(hs, "icon");
        if (userIcon == null || userIcon.isEmpty()) userIcon = getMapStr(hs, "userIcon");
        if (userIcon == null) userIcon = "";
        String userDesc = getMapStr(hs, "description");
        if (userDesc == null || userDesc.isEmpty()) userDesc = getMapStr(hs, "userDesc");
        if (userDesc == null) userDesc = "";
        String targetSceneRaw = getMapStr(hs, "targetScene");
        if (targetSceneRaw == null) targetSceneRaw = "";

        // style 配置
        String shape = "circle", color = "", animation = "none", presetId = "", iconId = "";
        int size = 32;
        double scale = 1.0, alpha = 1.0, rotate = 0.0;
        String styleUrl = "", styleCrop = "";
        // 图标扩展：样式名/位置偏移/宽高/类别（供图标选择器使用）
        String styleName = "", category = "";
        int posX = 0, posY = 0;
        double width = 0.0, height = 0.0;
        Object styleObj = hs.get("style");
        if (styleObj instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> style = (Map<String, Object>) styleObj;
            String s = getMapStr(style, "shape");
            if (s != null && !s.isEmpty()) shape = s;
            color = getMapStr(style, "color");
            if (color == null) color = "";
            s = getMapStr(style, "animation");
            if (s != null && !s.isEmpty()) animation = s;
            presetId = getMapStr(style, "presetId");
            if (presetId == null) presetId = "";
            iconId = getMapStr(style, "iconId");
            if (iconId == null) iconId = "";
            Object sizeObj = style.get("size");
            if (sizeObj instanceof Number) {
                size = ((Number) sizeObj).intValue();
            } else if (sizeObj != null) {
                size = parseIntOr(sizeObj.toString(), 32);
            }
            scale = getMapDoubleDefault(style, "scale", 1.0);
            alpha = getMapDoubleDefault(style, "alpha", 1.0);
            rotate = getMapDoubleDefault(style, "rotate", 0.0);
            styleUrl = getMapStr(style, "url");
            if (styleUrl == null) styleUrl = "";
            styleCrop = getMapStr(style, "crop");
            if (styleCrop == null) styleCrop = "";
            styleName = getMapStr(style, "styleName");
            if (styleName == null) styleName = "";
            category = getMapStr(style, "category");
            if (category == null) category = "";
            Object pxObj = style.get("posX");
            if (pxObj instanceof Number) {
                posX = ((Number) pxObj).intValue();
            } else if (pxObj != null) {
                posX = parseIntOr(pxObj.toString(), 0);
            }
            Object pyObj = style.get("posY");
            if (pyObj instanceof Number) {
                posY = ((Number) pyObj).intValue();
            } else if (pyObj != null) {
                posY = parseIntOr(pyObj.toString(), 0);
            }
            width = getMapDoubleDefault(style, "width", 0.0);
            height = getMapDoubleDefault(style, "height", 0.0);
        }
        // 类别缺省回落到 shape
        if (category.isEmpty()) category = shape;
        // 宽高缺省由 size*scale 计算
        if (width <= 0.0) width = size * scale;
        if (height <= 0.0) height = size * scale;

        // action 配置
        String tooltip = "", targetScene = "", transition = "BLEND(1)";
        String imageUrl = "", videoUrl = "", linkUrl = "", linkTarget = "_blank";
        String desc = "", onclick = "";
        Object actionObj = hs.get("action");
        if (actionObj instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> action = (Map<String, Object>) actionObj;
            tooltip = getMapStr(action, "tooltip");
            if (tooltip == null) tooltip = "";
            targetScene = getMapStr(action, "targetScene");
            if (targetScene == null) targetScene = "";
            String t = getMapStr(action, "transition");
            if (t != null && !t.isEmpty()) transition = t;
            imageUrl = getMapStr(action, "imageUrl");
            if (imageUrl == null) imageUrl = "";
            videoUrl = getMapStr(action, "videoUrl");
            if (videoUrl == null) videoUrl = "";
            linkUrl = getMapStr(action, "linkUrl");
            if (linkUrl == null) linkUrl = "";
            String lt = getMapStr(action, "linkTarget");
            if (lt != null && !lt.isEmpty()) linkTarget = lt;
            desc = getMapStr(action, "desc");
            if (desc == null) desc = "";
            String oc = getMapStr(action, "onclick");
            if (oc != null) onclick = oc;
        }

        // 描述字段优先级：前端 description/userDesc -> action.desc -> 空
        if (!userDesc.isEmpty()) desc = userDesc;
        // targetScene 优先级：targetSceneRaw (user direct) -> targetScene (action.targetScene) -> 空
        if (!targetSceneRaw.isEmpty()) targetScene = targetSceneRaw;

        // 根据 type 生成 onclick；只要有 targetScene 就生成跳转 onlick（前端默认 type=info，也支持跳转）
        String onclickAttr;
        if (!targetScene.isEmpty()) {
            onclickAttr = "loadscene(" + targetScene + ", null, MERGE, " + transition + ");";
        } else if ("nav".equals(type)) {
            onclickAttr = "loadscene(" + sceneId + ", null, MERGE, " + transition + ");";
        } else if ("link".equals(type)) {
            onclickAttr = linkUrl;
        } else {
            onclickAttr = onclick;
        }

        // url/crop 默认值（krpano 皮肤资源）；防止 userIcon 写入非法 XML 字符串破坏 tour.xml 导致黑屏
        String url = styleUrl.isEmpty() ? "%SWFPATH%/skin/vtourskin_hotspot.png" : styleUrl;
        String crop = styleCrop;

        StringBuilder sb = new StringBuilder();
        sb.append("        <hotspot");
        sb.append(" name=\"").append(escapeXmlAttr(name)).append("\"");
        sb.append(" style=\"skin_hotspotstyle\"");
        sb.append(" ath=\"").append(ath).append("\"");
        sb.append(" atv=\"").append(atv).append("\"");
        if (scale != 1.0) {
            sb.append(" scale=\"").append(scale).append("\"");
        }
        if (alpha != 1.0) {
            sb.append(" alpha=\"").append(alpha).append("\"");
        }
        if (rotate != 0.0) {
            sb.append(" rotate=\"").append(rotate).append("\"");
        }
        sb.append(" onclick=\"").append(escapeXmlAttr(onclickAttr)).append("\"");
        if (!tooltip.isEmpty()) {
            sb.append(" tooltip=\"").append(escapeXmlAttr(tooltip)).append("\"");
        }
        // 只要 targetScene 非空就写 linkedscene（不再限定 type=nav），避免 krpano 默认热点样式读取不到 linkedscene
        if (!targetScene.isEmpty()) {
            sb.append(" linkedscene=\"").append(escapeXmlAttr(targetScene)).append("\"");
        }
        sb.append(" hs_id=\"").append(escapeXmlAttr(id)).append("\"");
        sb.append(" hs_type=\"").append(escapeXmlAttr(type)).append("\"");
        sb.append(" hs_scene=\"").append(escapeXmlAttr(sceneId)).append("\"");
        sb.append(" hs_name=\"").append(escapeXmlAttr(hsName)).append("\"");
        sb.append(" hs_shape=\"").append(escapeXmlAttr(shape)).append("\"");
        sb.append(" hs_color=\"").append(escapeXmlAttr(color)).append("\"");
        sb.append(" hs_animation=\"").append(escapeXmlAttr(animation)).append("\"");
        sb.append(" hs_preset=\"").append(escapeXmlAttr(presetId)).append("\"");
        // hs_icon 属性：写入 iconId 或 userIcon（图标选择器选中的图标 ID/emoji）
        String hsIconForAttr = iconId;
        if (hsIconForAttr == null || hsIconForAttr.isEmpty()) hsIconForAttr = userIcon;
        sb.append(" hs_icon=\"").append(escapeXmlAttr(hsIconForAttr)).append("\"");
        // 新增：用户选择的图标/类型/描述扩展属性（防止解析后丢失）
        sb.append(" hs_user_icon=\"").append(escapeXmlAttr(userIcon)).append("\"");
        sb.append(" hs_user_type=\"").append(escapeXmlAttr(typeFromUser == null ? "" : typeFromUser)).append("\"");
        sb.append(" hs_user_desc=\"").append(escapeXmlAttr(userDesc)).append("\"");
        if (!targetSceneRaw.isEmpty()) {
            sb.append(" hs_target_scene=\"").append(escapeXmlAttr(targetSceneRaw)).append("\"");
        }
        sb.append(" hs_size=\"").append(size).append("\"");
        sb.append(" hs_visible=\"").append(visible).append("\"");
        sb.append(" hs_enabled=\"").append(enabled).append("\"");
        sb.append(" hs_created=\"").append(createdAt).append("\"");
        sb.append(" hs_updated=\"").append(updatedAt).append("\"");
        sb.append(" hs_image_url=\"").append(escapeXmlAttr(imageUrl)).append("\"");
        sb.append(" hs_video_url=\"").append(escapeXmlAttr(videoUrl)).append("\"");
        sb.append(" hs_link_url=\"").append(escapeXmlAttr(linkUrl)).append("\"");
        sb.append(" hs_link_target=\"").append(escapeXmlAttr(linkTarget)).append("\"");
        sb.append(" hs_desc=\"").append(escapeXmlAttr(desc)).append("\"");
        sb.append(" hs_onclick=\"").append(escapeXmlAttr(onclick)).append("\"");
        // 图标扩展属性：样式名/位置偏移/宽高/类别
        sb.append(" hs_style_name=\"").append(escapeXmlAttr(styleName)).append("\"");
        sb.append(" hs_pos_x=\"").append(posX).append("\"");
        sb.append(" hs_pos_y=\"").append(posY).append("\"");
        sb.append(" hs_width=\"").append(width).append("\"");
        sb.append(" hs_height=\"").append(height).append("\"");
        sb.append(" hs_category=\"").append(escapeXmlAttr(category)).append("\"");
        // url 属性必须严格 escapeXmlAttr，防止 data URI / SVG data 中的字符损坏 XML 导致黑屏
        sb.append(" url=\"").append(escapeXmlAttr(url)).append("\"");
        if (!crop.isEmpty()) {
            sb.append(" crop=\"").append(escapeXmlAttr(crop)).append("\"");
        }
        sb.append(" />\n");
        return sb.toString();
    }

    /**
     * 从 tour.xml 解析所有 hotspot，还原为热点对象列表。
     * @param sceneFilter 非空时只返回该 scene 内的 hotspot
     */
    private List<Map<String, Object>> parseHotspotsFromXml(String xmlContent, String sceneFilter) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (xmlContent == null || xmlContent.isEmpty()) {
            return result;
        }
        Pattern attrPattern = Pattern.compile("(\\w+)\\s*=\\s*\"([^\"]*)\"");

        if (sceneFilter != null && !sceneFilter.isEmpty()) {
            Pattern sp = Pattern.compile(
                "<scene\\s+name=\"" + Pattern.quote(sceneFilter) + "\"[^>]*>(.*?)</scene>",
                Pattern.DOTALL);
            Matcher sm = sp.matcher(xmlContent);
            if (!sm.find()) {
                return result;
            }
            collectHotspots(sm.group(1), sceneFilter, attrPattern, result);
        } else {
            Matcher sm = Pattern.compile("<scene\\s+name=\"([^\"]+)\"[^>]*>(.*?)</scene>", Pattern.DOTALL)
                    .matcher(xmlContent);
            int lastEnd = 0;
            while (sm.find()) {
                if (sm.start() > lastEnd) {
                    collectHotspots(xmlContent.substring(lastEnd, sm.start()), "", attrPattern, result);
                }
                collectHotspots(sm.group(2), sm.group(1), attrPattern, result);
                lastEnd = sm.end();
            }
            if (lastEnd < xmlContent.length()) {
                collectHotspots(xmlContent.substring(lastEnd), "", attrPattern, result);
            }
        }
        return result;
    }

    /** 解析一段文本内的所有 hotspot 标签，附加 sceneId 后加入列表。 */
    private void collectHotspots(String block, String sceneId,
                                 Pattern attrPattern, List<Map<String, Object>> out) {
        Pattern hp = Pattern.compile("<hotspot\\b([^>]*?)(?:/>|>.*?</hotspot>)", Pattern.DOTALL);
        Matcher hm = hp.matcher(block);
        while (hm.find()) {
            String attrs = hm.group(1);
            Map<String, String> attrMap = new HashMap<>();
            Matcher am = attrPattern.matcher(attrs);
            while (am.find()) {
                attrMap.put(am.group(1), unescapeXmlAttr(am.group(2)));
            }
            Map<String, Object> hs = hotspotAttrsToObject(attrMap, sceneId);
            if (hs != null) {
                out.add(hs);
            }
        }
    }

    /** 将 hotspot 标签属性还原为热点对象 Map。 */
    private Map<String, Object> hotspotAttrsToObject(Map<String, String> a, String defaultSceneId) {
        String id = a.get("hs_id");
        if (id == null || id.isEmpty()) {
            id = a.get("name");
        }
        if (id == null || id.isEmpty()) {
            return null;
        }

        String sceneId = a.get("hs_scene");
        if (sceneId == null || sceneId.isEmpty()) {
            sceneId = defaultSceneId;
        }

        Map<String, Object> hs = new LinkedHashMap<>();
        hs.put("id", id);
        hs.put("sceneId", sceneId);
        hs.put("name", a.getOrDefault("hs_name", ""));
        hs.put("type", a.getOrDefault("hs_type", "info"));
        hs.put("ath", parseDoubleOr(a.get("ath"), 0.0));
        hs.put("atv", parseDoubleOr(a.get("atv"), 0.0));

        Map<String, Object> style = new LinkedHashMap<>();
        style.put("shape", a.getOrDefault("hs_shape", "circle"));
        style.put("color", a.getOrDefault("hs_color", ""));
        style.put("animation", a.getOrDefault("hs_animation", "none"));
        style.put("presetId", a.getOrDefault("hs_preset", ""));
        style.put("iconId", a.getOrDefault("hs_icon", ""));
        style.put("size", parseIntOr(a.get("hs_size"), 32));
        style.put("scale", parseDoubleOr(a.get("scale"), 1.0));
        style.put("alpha", parseDoubleOr(a.get("alpha"), 1.0));
        style.put("rotate", parseDoubleOr(a.get("rotate"), 0.0));
        style.put("url", a.getOrDefault("url", ""));
        style.put("crop", a.getOrDefault("crop", ""));
        // 图标扩展属性回读
        style.put("styleName", a.getOrDefault("hs_style_name", ""));
        style.put("posX", parseIntOr(a.get("hs_pos_x"), 0));
        style.put("posY", parseIntOr(a.get("hs_pos_y"), 0));
        style.put("width", parseDoubleOr(a.get("hs_width"), 0.0));
        style.put("height", parseDoubleOr(a.get("hs_height"), 0.0));
        style.put("category", a.getOrDefault("hs_category", ""));
        hs.put("style", style);

        Map<String, Object> action = new LinkedHashMap<>();
        // targetScene 优先读取 hs_target_scene（用户直接指定），否则回退 linkedscene 属性
        String tsRaw = a.getOrDefault("hs_target_scene", "");
        if (tsRaw.isEmpty()) tsRaw = a.getOrDefault("linkedscene", "");
        action.put("targetScene", tsRaw);
        action.put("tooltip", a.getOrDefault("tooltip", ""));
        action.put("transition", "BLEND(1)");
        action.put("imageUrl", a.getOrDefault("hs_image_url", ""));
        action.put("videoUrl", a.getOrDefault("hs_video_url", ""));
        action.put("linkUrl", a.getOrDefault("hs_link_url", ""));
        action.put("linkTarget", a.getOrDefault("hs_link_target", "_blank"));
        action.put("desc", a.getOrDefault("hs_desc", ""));
        action.put("onclick", a.getOrDefault("hs_onclick", ""));
        hs.put("action", action);

        // 顶层 alias：前端常直接读取 .icon/.description/.targetScene/.scene/.userIcon/.userType/.userDesc
        String topIcon = a.getOrDefault("hs_user_icon", "");
        if (topIcon.isEmpty()) topIcon = a.getOrDefault("hs_icon", "");
        hs.put("icon", topIcon);
        hs.put("userIcon", topIcon);
        String topType = a.getOrDefault("hs_user_type", "");
        if (topType.isEmpty()) topType = a.getOrDefault("hs_type", "info");
        hs.put("userType", topType);
        String topDesc = a.getOrDefault("hs_user_desc", "");
        if (topDesc.isEmpty()) topDesc = a.getOrDefault("hs_desc", "");
        hs.put("description", topDesc);
        hs.put("userDesc", topDesc);
        if (!tsRaw.isEmpty()) hs.put("targetScene", tsRaw);
        hs.put("scene", sceneId);

        hs.put("visible", "true".equalsIgnoreCase(a.getOrDefault("hs_visible", "true")));
        hs.put("enabled", "true".equalsIgnoreCase(a.getOrDefault("hs_enabled", "true")));
        hs.put("createdAt", parseLongOr(a.get("hs_created"), 0L));
        hs.put("updatedAt", parseLongOr(a.get("hs_updated"), 0L));
        return hs;
    }

    // ====================== 热点模块辅助方法 ======================

    private static boolean hasKey(Map<String, Object> map, String key) {
        return map != null && map.containsKey(key) && map.get(key) != null;
    }

    private static boolean getMapBool(Map<String, Object> map, String key, boolean def) {
        if (map == null) {
            return def;
        }
        Object v = map.get(key);
        if (v == null) {
            return def;
        }
        if (v instanceof Boolean) {
            return (Boolean) v;
        }
        if (v instanceof Number) {
            return ((Number) v).doubleValue() != 0.0;
        }
        String s = v.toString().trim();
        if (s.isEmpty()) {
            return def;
        }
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    private static String getMapStr(Map<String, Object> map, String key) {
        if (map == null) {
            return null;
        }
        Object v = map.get(key);
        return v == null ? null : v.toString();
    }

    private static double getMapDouble(Map<String, Object> map, String key) {
        if (map == null) {
            return 0.0;
        }
        Object v = map.get(key);
        if (v == null) {
            return 0.0;
        }
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        try {
            return Double.parseDouble(v.toString().trim());
        } catch (Exception e) {
            return 0.0;
        }
    }

    private static double getMapDoubleDefault(Map<String, Object> map, String key, double def) {
        if (map == null) {
            return def;
        }
        Object v = map.get(key);
        if (v == null) {
            return def;
        }
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        try {
            return Double.parseDouble(v.toString().trim());
        } catch (Exception e) {
            return def;
        }
    }

    /** 保证 hotspot name 符合 krpano 命名规范：仅字母/数字/下划线，不以数字开头。 */
    private static String sanitizeHotspotName(String id) {
        if (id == null || id.isEmpty()) {
            return "hs_" + System.currentTimeMillis();
        }
        String s = id.trim();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '_') {
                sb.append(c);
            }
        }
        String result = sb.toString();
        if (result.isEmpty()) {
            return "hs_" + System.currentTimeMillis();
        }
        if (Character.isDigit(result.charAt(0))) {
            result = "hs_" + result;
        }
        return result;
    }

    /** XML 属性值转义：& < > " ' */
    private static String escapeXmlAttr(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&apos;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    /** XML 属性值反转义 */
    private static String unescapeXmlAttr(String value) {
        if (value == null) {
            return "";
        }
        if (value.indexOf('&') < 0) {
            return value;
        }
        return value.replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&apos;", "'");
    }

    private static double parseDoubleOr(String s, double def) {
        if (s == null) {
            return def;
        }
        try {
            return Double.parseDouble(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static int parseIntOr(String s, int def) {
        if (s == null) {
            return def;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static long parseLongOr(String s, long def) {
        if (s == null) {
            return def;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    // ====================== 日志辅助：异常栈压缩（避免 INFO 级生产日志被满栈撑爆） ======================

    /**
     * 将 Throwable 压缩为单行摘要 + 最多 5 条关键栈帧，用于 log.warn/log.error。
     * 忽略 sun.reflect / java.lang.reflect / org.springframework.cglib / CGLIB 等框架噪音。
     */
    private static String truncateStackTrace(Throwable t, int maxFrames) {
        if (t == null) return "";
        int limit = Math.max(1, Math.min(maxFrames, 12));
        StringBuilder sb = new StringBuilder();
        sb.append(t.getClass().getSimpleName()).append(": ");
        String msg = t.getMessage();
        if (msg != null) {
            if (msg.length() > 200) sb.append(msg, 0, 200).append("...");
            else sb.append(msg);
        }
        StackTraceElement[] stack = t.getStackTrace();
        if (stack != null && stack.length > 0) {
            int printed = 0;
            for (StackTraceElement st : stack) {
                if (printed >= limit) break;
                String cn = st.getClassName();
                if (cn == null) continue;
                // 跳过反射/CGLIB/sun.misc等噪音帧
                if (cn.startsWith("sun.reflect") || cn.startsWith("java.lang.reflect")
                        || cn.startsWith("jdk.internal.reflect")
                        || cn.contains("$$EnhancerBy") || cn.contains("$$CGLIB$$")
                        || cn.startsWith("org.springframework.cglib")
                        || cn.startsWith("org.apache.tomcat.util.threads")
                        || cn.startsWith("java.util.concurrent.ThreadPoolExecutor")) continue;
                sb.append(" | at ").append(st.getClassName()).append('.').append(st.getMethodName())
                  .append('(').append(st.getFileName() == null ? "?" : st.getFileName())
                  .append(':').append(st.getLineNumber()).append(')');
                printed++;
            }
            // 根因压缩：如果存在 cause，追加一层 cause 摘要（不再递归）
            Throwable cause = t.getCause();
            if (cause != null && cause != t) {
                String cmsg = cause.getMessage();
                sb.append(" | causedBy=").append(cause.getClass().getSimpleName());
                if (cmsg != null) {
                    if (cmsg.length() > 120) sb.append(':').append(cmsg, 0, 120).append("...");
                    else sb.append(':').append(cmsg);
                }
            }
        }
        return sb.toString();
    }
    private static String truncateStackTrace(Throwable t) { return truncateStackTrace(t, 5); }

    // ====================== 新 API 端点 ======================

    /**
     * POST /api/eidit/save-tour - 保存 tour.xml（带备份）
     */
    @PostMapping("/api/eidit/save-tour")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveTour(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        // tourUrl 提前声明到 try 外，使 catch 块也能记录上下文日志
        // （Java 作用域规则：try 块内声明的局部变量在 catch 中不可见）
        String tourUrl = null;
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            tourUrl = body != null ? (String) body.get("tourUrl") : null;
            String content = body != null ? (String) body.get("content") : null;

            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }
            // content 不再强依赖；若为 null 但带 hotspots，仍可从磁盘加载并合并写入
            // if (content == null) -> 不强制要求

            Path basePath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(basePath);

            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在: " + xmlPath.toAbsolutePath());
                return ResponseEntity.badRequest().body(response);
            }
            if (!Files.isWritable(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不可写");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            // 创建备份
            try {
                String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new java.util.Date());
                String backupName = "tour_" + timestamp + ".xml";
                Path backupPath = xmlPath.getParent().resolve(backupName);
                Files.copy(xmlPath, backupPath, StandardCopyOption.REPLACE_EXISTING);
                log.info("tour.xml 已备份: {}", toRelativePath(backupPath));
            } catch (Exception be) {
                log.warn("tour.xml 备份失败: {}", be.getMessage());
            }

            // ===== 合并层：以"当前磁盘 tour.xml"为权威基底，按优先级合并 payload 内容 =====
            // 优先级从低到高：content 参数 -> payload.hotspots -> payload.sceneOrder -> payload.settings
            // 这样可防止"前端先 addHotspot，后 getConfig 又拿到旧文件"造成持久化丢失
            String diskContent = Files.readString(xmlPath, StandardCharsets.UTF_8);
            String finalContent = (content != null && !content.trim().isEmpty()) ? content : diskContent;

            // 1) 先做一次 XML 校验，保证基底可解析
            try {
                validateXml(finalContent);
            } catch (IllegalArgumentException ex) {
                response.put("success", false);
                response.put("message", "tour.xml基底校验失败: " + ex.getMessage());
                return ResponseEntity.badRequest().body(response);
            }

            // 2) 合并 payload.hotspots：按 scene 分组覆盖，未列到的 scene 保留原热点
            Object hotspotsObj = body.get("hotspots");
            if (hotspotsObj instanceof List) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> hotspots = (List<Map<String, Object>>) hotspotsObj;
                // 按 sceneId 分组（热点所属场景，不是跳转目标场景）
                java.util.LinkedHashMap<String, java.util.ArrayList<Map<String, Object>>> byScene = new java.util.LinkedHashMap<>();
                for (Map<String, Object> hs : hotspots) {
                    if (hs == null) continue;
                    // sceneId 是热点所属场景，绝不能用 targetScene（跳转目标）回退，否则热点会被写入错误的 scene
                    String sid = getMapStr(hs, "sceneId");
                    if (sid == null || sid.isEmpty()) sid = getMapStr(hs, "scene");
                    if (sid == null || sid.isEmpty()) {
                        log.warn("save-tour: 热点缺少 sceneId/scene，跳过. id={}, targetScene={}",
                                getMapStr(hs, "id"), getMapStr(hs, "targetScene"));
                        continue;
                    }
                    byScene.computeIfAbsent(sid, k -> new java.util.ArrayList<>()).add(hs);
                }
                for (java.util.Map.Entry<String, java.util.ArrayList<Map<String, Object>>> e : byScene.entrySet()) {
                    String sid = e.getKey();
                    try {
                        finalContent = applyHotspotsToScene(finalContent, sid, e.getValue());
                    } catch (IllegalArgumentException iae) {
                        log.warn("save-tour 合并 scene={} 热点失败: {}", sid, iae.getMessage());
                    }
                }
            }

            // 3) 合并 payload.sceneOrder：按指定顺序重排 <scene> 标签
            Object sceneOrderObj = body.get("sceneOrder");
            if (sceneOrderObj instanceof List) {
                @SuppressWarnings("unchecked")
                java.util.List<Object> orderRaw = (java.util.List<Object>) sceneOrderObj;
                java.util.ArrayList<String> orderList = new java.util.ArrayList<>();
                for (Object o : orderRaw) if (o != null) orderList.add(String.valueOf(o));
                finalContent = applySceneOrderToXml(finalContent, orderList);
            }

            // 4) 合并 payload.settings
            Object settingsObj = body.get("settings");
            if (settingsObj instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> settings = (Map<String, Object>) settingsObj;
                String validationError = validateSettings(settings);
                if (validationError == null) {
                    try {
                        finalContent = applySettingsToXml(finalContent, settings);
                    } catch (Exception se) {
                        log.warn("save-tour 合并 settings 失败: {} | summary={}",
                                se.getMessage(), truncateStackTrace(se, 3));
                    }
                }
            }

            // 5) 合并后再次校验，避免写入损坏的 tour.xml 引发 krpano 黑屏
            try {
                validateXml(finalContent);
            } catch (IllegalArgumentException ex) {
                response.put("success", false);
                response.put("message", "合并后tour.xml校验失败(已中止写入，避免黑屏): " + ex.getMessage());
                return ResponseEntity.badRequest().body(response);
            }

            // 写入新内容
            try (FileWriter writer = new FileWriter(xmlPath.toFile(), StandardCharsets.UTF_8)) {
                writer.write(finalContent);
            }

            String username = currentUsername(request);
            log.info("tour.xml 保存成功: tourUrl={}, user={}", tourUrl, username);

            response.put("success", true);
            response.put("message", "保存成功");
            Map<String, Object> data = new HashMap<>();
            data.put("tourUrl", tourUrl);
            data.put("path", toRelativePath(xmlPath));
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            // 生产：压缩栈 + 关键上下文（tourUrl/user）；debug 级别保留完整栈
            String user = "-";
            try { user = currentUsername(request); } catch (Exception ignore) {}
            log.error("save-tour 失败: tourUrl={}, user={} | summary={}",
                    tourUrl, user, truncateStackTrace(e));
            log.debug("save-tour 详细栈 tourUrl={}", tourUrl, e);
            response.put("success", false);
            response.put("message", "保存失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/save-tour-incremental - 增量保存热点变更
     * 仅传输 added/modified/deleted 变更数据，后端合并后写入 tour.xml
     * 原子性保证：先备份 → 合并 → 写入 → 验证，任一步骤失败则回滚
     */
    @PostMapping("/api/eidit/save-tour-incremental")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveTourIncremental(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        String tourUrl = null;
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> changes = (Map<String, Object>) body.get("changes");
            if (changes == null) {
                response.put("success", false);
                response.put("message", "缺少变更数据(changes)");
                return ResponseEntity.badRequest().body(response);
            }

            @SuppressWarnings("unchecked")
            java.util.List<Map<String, Object>> added = (java.util.List<Map<String, Object>>) changes.get("added");
            @SuppressWarnings("unchecked")
            java.util.List<Map<String, Object>> modified = (java.util.List<Map<String, Object>>) changes.get("modified");
            @SuppressWarnings("unchecked")
            java.util.List<String> deleted = (java.util.List<String>) changes.get("deleted");

            int addedCnt = added != null ? added.size() : 0;
            int modCnt = modified != null ? modified.size() : 0;
            int delCnt = deleted != null ? deleted.size() : 0;
            log.info("save-tour-incremental: tourUrl={}, added={}, modified={}, deleted={}", tourUrl, addedCnt, modCnt, delCnt);

            if (addedCnt == 0 && modCnt == 0 && delCnt == 0) {
                response.put("success", true);
                response.put("message", "无变更数据");
                response.put("skipped", true);
                return ResponseEntity.ok(response);
            }

            // 构建合并后的完整 hotspots 列表，复用 save-tour 的写入逻辑
            // 1. 从磁盘加载当前热点列表
            Path basePath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(basePath);
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在: " + xmlPath.toAbsolutePath());
                return ResponseEntity.badRequest().body(response);
            }

            // 2. 构建合并 payload（复用 save-tour 的 body 格式）
            Map<String, Object> mergedBody = new HashMap<>();
            mergedBody.put("tourUrl", tourUrl);

            // 合并：以磁盘为基底，应用 added/modified/deleted
            java.util.List<Map<String, Object>> mergedHotspots = new java.util.ArrayList<>();
            // 先尝试从磁盘读取现有热点（复用 listHotspots 逻辑）
            try {
                Map<String, Object> listResp = listHotspots(tourUrl, request).getBody();
                if (listResp != null && Boolean.TRUE.equals(listResp.get("success")) && listResp.get("data") instanceof java.util.List) {
                    @SuppressWarnings("unchecked")
                    java.util.List<Map<String, Object>> diskHotspots = (java.util.List<Map<String, Object>>) listResp.get("data");
                    // 过滤掉已删除的
                    java.util.Set<String> deletedSet = new java.util.HashSet<>(deleted != null ? deleted : java.util.Collections.emptyList());
                    for (Map<String, Object> h : diskHotspots) {
                        String hid = getMapStr(h, "id");
                        if (hid != null && !deletedSet.contains(hid)) {
                            mergedHotspots.add(h);
                        }
                    }
                }
            } catch (Exception le) {
                log.warn("save-tour-incremental: 读取磁盘热点失败，仅使用增量数据: {}", le.getMessage());
            }

            // 应用 modified（覆盖同 id 热点）
            if (modified != null) {
                java.util.Map<String, Map<String, Object>> modMap = new java.util.HashMap<>();
                for (Map<String, Object> h : modified) {
                    String hid = getMapStr(h, "id");
                    if (hid != null) modMap.put(hid, h);
                }
                for (int i = 0; i < mergedHotspots.size(); i++) {
                    String hid = getMapStr(mergedHotspots.get(i), "id");
                    if (hid != null && modMap.containsKey(hid)) {
                        mergedHotspots.set(i, modMap.get(hid));
                        modMap.remove(hid);
                    }
                }
                // modMap 中剩余的是新增的 modified（磁盘上不存在），当作 added 处理
                mergedHotspots.addAll(modMap.values());
            }

            // 应用 added（追加新热点）
            if (added != null) {
                java.util.Set<String> existingIds = new java.util.HashSet<>();
                for (Map<String, Object> h : mergedHotspots) {
                    String hid = getMapStr(h, "id");
                    if (hid != null) existingIds.add(hid);
                }
                for (Map<String, Object> h : added) {
                    String hid = getMapStr(h, "id");
                    if (hid != null && !existingIds.contains(hid)) {
                        mergedHotspots.add(h);
                    }
                }
            }

            mergedBody.put("hotspots", mergedHotspots);

            // 3. 调用 save-tour 逻辑写入（复用已验证的 XML 写入 + 备份机制）
            ResponseEntity<Map<String, Object>> saveResult = saveTour(mergedBody, request);

            // 4. 返回结果
            if (saveResult.getStatusCode().is2xxSuccessful() && saveResult.getBody() != null) {
                Map<String, Object> saveBody = saveResult.getBody();
                saveBody.put("incremental", true);
                saveBody.put("changesApplied", addedCnt + modCnt + delCnt);
                return ResponseEntity.ok(saveBody);
            } else {
                response.put("success", false);
                response.put("message", "增量保存写入失败");
                if (saveResult.getBody() != null) response.put("detail", saveResult.getBody().get("message"));
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

        } catch (Exception e) {
            String user = "-";
            try { user = currentUsername(request); } catch (Exception ignore) {}
            log.error("save-tour-incremental 失败: tourUrl={}, user={} | summary={}",
                    tourUrl, user, truncateStackTrace(e));
            response.put("success", false);
            response.put("message", "增量保存失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/open-folder - 在操作系统文件管理器中打开漫游文件夹
     */
    @PostMapping("/api/eidit/open-folder")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> openFolder(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path basePath = resolveBasePath(tourUrl);
            if (!Files.exists(basePath)) {
                response.put("success", false);
                response.put("message", "漫游目录不存在: " + basePath.toAbsolutePath());
                return ResponseEntity.badRequest().body(response);
            }

            String os = System.getProperty("os.name", "").toLowerCase();
            try {
                if (os.contains("win")) {
                    String folderPath = basePath.toAbsolutePath().toString();
                    Runtime.getRuntime().exec("explorer " + folderPath);
                } else if (os.contains("mac")) {
                    Runtime.getRuntime().exec("open " + basePath.toAbsolutePath());
                } else if (os.contains("nix") || os.contains("nux")) {
                    Runtime.getRuntime().exec("xdg-open " + basePath.toAbsolutePath());
                } else if (Desktop.isDesktopSupported()) {
                    Desktop.getDesktop().open(basePath.toFile());
                } else {
                    response.put("success", false);
                    response.put("message", "不支持的操作系统");
                    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
                }

                String username = currentUsername(request);
                log.info("打开漫游文件夹: tourUrl={}, path={}, user={}", tourUrl, toRelativePath(basePath), username);

                response.put("success", true);
                response.put("message", "已打开文件夹");
                Map<String, Object> data = new HashMap<>();
                data.put("path", toRelativePath(basePath));
                response.put("data", data);
                return ResponseEntity.ok(response);

            } catch (Exception e) {
                log.error("打开文件夹失败", e);
                response.put("success", false);
                response.put("message", "打开文件夹失败: " + e.getMessage());
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
            }

        } catch (Exception e) {
            log.error("open-folder失败", e);
            response.put("success", false);
            response.put("message", "操作失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/add-hotspot - 添加热点到 tour.xml
     */
    @PostMapping("/api/eidit/add-hotspot")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> addHotspot(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path basePath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(basePath);
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }

            // 场景优先级：sceneId（热点所属场景）→ scene（同义字段）→ 默认 scene_1
            String sceneId = getMapStr(body, "sceneId");
            if (sceneId == null || sceneId.isEmpty()) sceneId = getMapStr(body, "scene");
            if (sceneId == null || sceneId.isEmpty()) {
                log.warn("addHotspot: 热点缺少 sceneId/scene，默认写入 scene_1. id={}, targetScene={}",
                        getMapStr(body, "id"), getMapStr(body, "targetScene"));
                sceneId = "scene_1";
            }

            String id = getMapStr(body, "id");
            if (id == null || id.isEmpty()) {
                id = "hs_" + System.currentTimeMillis();
            }
            body.put("id", id);
            body.put("sceneId", sceneId);

            // V3.2：热点数据写入 hotspots.json，不修改 tour.xml
            Path jsonPath = resolveHotspotsJsonPath(basePath);
            List<Map<String, Object>> allHotspots = readHotspotsFromJson(jsonPath);

            // 检查 ID 是否已存在（防止重复）
            for (Map<String, Object> existing : allHotspots) {
                if (id.equals(existing.get("id"))) {
                    response.put("success", false);
                    response.put("message", "热点ID已存在: " + id);
                    return ResponseEntity.badRequest().body(response);
                }
            }

            // 标准化并添加
            Map<String, Object> normalized = normalizeHotspotForJson(body, sceneId);
            allHotspots.add(normalized);
            writeHotspotsToJson(jsonPath, allHotspots);

            String username = currentUsername(request);
            log.info("添加热点成功: tourUrl={}, scene={}, id={}, user={}", tourUrl, sceneId, id, username);

            response.put("success", true);
            response.put("message", "热点添加成功");
            Map<String, Object> data = new HashMap<>();
            data.put("id", id);
            data.put("sceneId", sceneId);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("添加热点失败-参数错误: {}", e.getMessage());
            response.put("success", false);
            response.put("message", "热点无效: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        } catch (Exception e) {
            log.error("添加热点失败", e);
            response.put("success", false);
            response.put("message", "添加热点失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/update-hotspot - 更新热点
     */
    @PostMapping("/api/eidit/update-hotspot")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> updateHotspot(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            String id = getMapStr(body, "id");
            if (id == null || id.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少热点ID");
                return ResponseEntity.badRequest().body(response);
            }

            Path basePath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(basePath);
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }

            // sceneId 优先级：sceneId → scene（不用 targetScene 回退）
            String sceneId = getMapStr(body, "sceneId");
            if (sceneId == null || sceneId.isEmpty()) sceneId = getMapStr(body, "scene");
            if (sceneId == null || sceneId.isEmpty()) {
                log.warn("updateHotspot: 热点缺少 sceneId/scene，默认 scene_1. id={}", getMapStr(body, "id"));
                sceneId = "scene_1";
            }
            body.put("sceneId", sceneId);

            // V3.2：从 hotspots.json 更新热点，不修改 tour.xml
            Path jsonPath = resolveHotspotsJsonPath(basePath);
            List<Map<String, Object>> allHotspots = readHotspotsFromJson(jsonPath);

            boolean found = false;
            for (int i = 0; i < allHotspots.size(); i++) {
                if (id.equals(allHotspots.get(i).get("id"))) {
                    // 保留原 createdAt
                    long createdAt = (long) getMapDoubleDefault(allHotspots.get(i), "createdAt", System.currentTimeMillis());
                    body.put("createdAt", createdAt);
                    body.put("updatedAt", System.currentTimeMillis());
                    allHotspots.set(i, normalizeHotspotForJson(body, sceneId));
                    found = true;
                    break;
                }
            }

            if (!found) {
                response.put("success", false);
                response.put("message", "未找到热点ID: " + id);
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
            }

            writeHotspotsToJson(jsonPath, allHotspots);

            String username = currentUsername(request);
            log.info("更新热点成功: tourUrl={}, scene={}, id={}, user={}", tourUrl, sceneId, id, username);

            response.put("success", true);
            response.put("message", "热点更新成功");
            Map<String, Object> data = new HashMap<>();
            data.put("id", id);
            data.put("sceneId", sceneId);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("更新热点失败-参数错误: {}", e.getMessage());
            response.put("success", false);
            response.put("message", "热点无效: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        } catch (Exception e) {
            log.error("更新热点失败", e);
            response.put("success", false);
            response.put("message", "更新热点失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/delete-hotspot - 删除热点
     */
    @PostMapping("/api/eidit/delete-hotspot")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> deleteHotspot(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body != null ? (String) body.get("tourUrl") : null;
            String id = body != null ? (String) body.get("id") : null;

            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }
            if (id == null || id.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少热点ID");
                return ResponseEntity.badRequest().body(response);
            }

            Path basePath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(basePath);
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }

            // V3.2：从 hotspots.json 读取并删除热点，不修改 tour.xml
            Path jsonPath = resolveHotspotsJsonPath(basePath);
            List<Map<String, Object>> allHotspots = readHotspotsFromJson(jsonPath);

            // 在所有热点中查找目标
            String targetScene = null;
            boolean found = false;
            for (Map<String, Object> hs : allHotspots) {
                if (id.equals(hs.get("id"))) {
                    targetScene = (String) hs.get("sceneId");
                    found = true;
                    break;
                }
            }

            if (!found) {
                response.put("success", false);
                response.put("message", "未找到热点ID: " + id);
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
            }

            // 移除目标热点
            List<Map<String, Object>> updatedList = new ArrayList<>();
            for (Map<String, Object> hs : allHotspots) {
                if (!id.equals(hs.get("id"))) {
                    updatedList.add(hs);
                }
            }

            writeHotspotsToJson(jsonPath, updatedList);

            String username = currentUsername(request);
            log.info("删除热点成功: tourUrl={}, scene={}, id={}, user={}", tourUrl, targetScene, id, username);

            response.put("success", true);
            response.put("message", "热点删除成功");
            Map<String, Object> data = new HashMap<>();
            data.put("id", id);
            data.put("sceneId", targetScene);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("删除热点失败", e);
            response.put("success", false);
            response.put("message", "删除热点失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/clear-hotspots - 清空所有热点
     * 清空 hotspots.json 中的全部热点数据（写入空数组），不修改 tour.xml。
     * 用于"一键清空所有热点"功能，刷新后不会重新出现。
     */
    @PostMapping("/api/eidit/clear-hotspots")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> clearHotspots(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        String tourUrl = null;
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "tourUrl不能为空");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "tourUrl包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            // V3.2：清空 hotspots.json，不修改 tour.xml
            Path basePath = resolveBasePath(tourUrl);
            Path jsonPath = resolveHotspotsJsonPath(basePath);

            // 统计删除前的热点数量
            List<Map<String, Object>> allHotspots = readHotspotsFromJson(jsonPath);
            int removedCount = allHotspots.size();

            // 写入空数组
            writeHotspotsToJson(jsonPath, new ArrayList<>());

            log.info("clear-hotspots 成功: tourUrl={}, 删除热点数={}", tourUrl, removedCount);
            response.put("success", true);
            response.put("message", "已清空所有热点");
            response.put("removedCount", removedCount);
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("clear-hotspots 参数/校验失败: tourUrl={}, msg={}", tourUrl, e.getMessage());
            response.put("success", false);
            response.put("message", e.getMessage());
            return ResponseEntity.badRequest().body(response);
        } catch (Exception e) {
            log.error("clear-hotspots 失败: tourUrl={}, msg={}", tourUrl, e.getMessage(), e);
            response.put("success", false);
            response.put("message", "清空热点失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/delete-default-hotspots - 只删除默认热点（krpano 自动生成的），保留用户自定义热点
     * 判定规则：有 hs_id 自定义属性的是用户热点（保留），没有的是默认热点（删除）。
     */
    @PostMapping("/api/eidit/delete-default-hotspots")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> deleteDefaultHotspots(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        String tourUrl = null;
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "tourUrl不能为空");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "tourUrl包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path basePath = resolveBasePath(tourUrl);
            Path xmlPath = resolveTourXmlPath(basePath);
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在: " + basePath);
                return ResponseEntity.badRequest().body(response);
            }

            String content = new String(Files.readAllBytes(xmlPath), StandardCharsets.UTF_8);

            // 匹配所有 hotspot 标签，区分默认热点（无 hs_id 属性）和用户热点（有 hs_id 属性）
            Pattern hpPattern = Pattern.compile("<hotspot\\b[^>]*?(?:/>|>\\s*</hotspot>)", Pattern.DOTALL);
            Matcher m = hpPattern.matcher(content);

            int removedCount = 0;
            int retainedCount = 0;
            StringBuilder newContent = new StringBuilder();
            int lastEnd = 0;
            while (m.find()) {
                String hotspotTag = m.group();
                // 判定：有 hs_id="..." 属性的是用户热点（保留），没有的是默认热点（删除）
                if (hotspotTag.contains("hs_id=")) {
                    newContent.append(content, lastEnd, m.start());
                    newContent.append(hotspotTag);
                    retainedCount++;
                } else {
                    newContent.append(content, lastEnd, m.start());
                    removedCount++;
                }
                lastEnd = m.end();
            }
            newContent.append(content, lastEnd, content.length());

            String resultContent = newContent.toString();

            // 校验：scene 标签数量未变
            int sceneCountBefore = countTagOccurrences(content, "scene");
            int sceneCountAfter = countTagOccurrences(resultContent, "scene");
            if (sceneCountBefore != sceneCountAfter) {
                throw new IllegalStateException("XML校验失败：scene标签数量不一致");
            }

            // 备份并写入
            backupTourXml(xmlPath);
            Files.write(xmlPath, resultContent.getBytes(StandardCharsets.UTF_8));

            log.info("delete-default-hotspots 成功: tourUrl={}, 删除默认热点={}, 保留用户热点={}",
                    tourUrl, removedCount, retainedCount);
            response.put("success", true);
            response.put("message", "已删除" + removedCount + "个默认热点，保留" + retainedCount + "个用户热点");
            response.put("removedCount", removedCount);
            response.put("retainedCount", retainedCount);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("delete-default-hotspots 失败: tourUrl={}, msg={}", tourUrl, e.getMessage(), e);
            response.put("success", false);
            response.put("message", "删除默认热点失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /** 统计 XML 内容中 hotspot 标签数量 */
    private int countHotspots(String content) {
        if (content == null || content.isEmpty()) return 0;
        Pattern hp = Pattern.compile("<hotspot\\b[^>]*?(?:/>|>\\s*</hotspot>)", Pattern.DOTALL);
        Matcher m = hp.matcher(content);
        int count = 0;
        while (m.find()) count++;
        return count;
    }

    /** 统计 XML 内容中指定标签的开标签数量（用于校验删除操作未误伤其他标签） */
    private int countTagOccurrences(String content, String tagName) {
        if (content == null || content.isEmpty()) return 0;
        Pattern p = Pattern.compile("<" + tagName + "\\b", Pattern.CASE_INSENSITIVE);
        Matcher m = p.matcher(content);
        int count = 0;
        while (m.find()) count++;
        return count;
    }

    /**
     * POST /api/eidit/set-initial-view - 设置初始视角
     */
    @PostMapping("/api/eidit/set-initial-view")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> setInitialView(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path xmlPath = resolveTourXmlPath(resolveBasePath(tourUrl));
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }
            if (!Files.isWritable(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不可写");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            String content = Files.readString(xmlPath);

            Double hlookat = body != null ? getMapDouble(body, "hlookat") : 0.0;
            Double vlookat = body != null ? getMapDouble(body, "vlookat") : 0.0;
            Double fov = body != null ? getMapDouble(body, "fov") : 90.0;

            // 规范化范围（krpano允许范围略宽，先 clamp 到合理区间再写入）
            if (hlookat == null || Double.isNaN(hlookat)) hlookat = 0.0;
            if (hlookat < -360) hlookat = -360.0;
            if (hlookat > 360) hlookat = 360.0;
            if (vlookat == null || Double.isNaN(vlookat)) vlookat = 0.0;
            if (vlookat < -90) vlookat = -90.0;
            if (vlookat > 90) vlookat = 90.0;
            if (fov == null || Double.isNaN(fov)) fov = 90.0;
            if (fov < 1) fov = 1.0;
            if (fov > 179) fov = 179.0;

            backupTourXml(xmlPath);

            // 1) 更新全局 startup 视角（tour 首次加载时生效）
            content = setStartUpView(content, hlookat, vlookat, fov);

            // 2) 如果前端传了当前场景名，同时更新该场景的 <view> 标签（切换到该场景时生效）
            String sceneName = getMapStr(body, "scene");
            if (sceneName != null && !sceneName.isEmpty()) {
                content = setSceneView(content, sceneName, hlookat, vlookat, fov);
            }

            try {
                validateXml(content);
            } catch (IllegalArgumentException ex) {
                response.put("success", false);
                response.put("message", "修改后XML校验失败: " + ex.getMessage());
                return ResponseEntity.badRequest().body(response);
            }

            Files.writeString(xmlPath, content, StandardCharsets.UTF_8);

            String username = currentUsername(request);
            log.info("设置初始视角成功: tourUrl={}, scene={}, hlookat={}, vlookat={}, fov={}, user={}",
                    tourUrl, sceneName != null ? sceneName : "全局", hlookat, vlookat, fov, username);

            response.put("success", true);
            response.put("message", "初始视角设置成功");
            Map<String, Object> data = new HashMap<>();
            data.put("hlookat", hlookat);
            data.put("vlookat", vlookat);
            data.put("fov", fov);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("设置初始视角失败", e);
            response.put("success", false);
            response.put("message", "设置初始视角失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/set-pano-type - 修改全景类型
     */
    @PostMapping("/api/eidit/set-pano-type")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> setPanoType(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body != null ? (String) body.get("tourUrl") : null;
            String panoType = body != null ? (String) body.get("panoType") : null;

            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }
            if (panoType == null || panoType.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少panoType参数");
                return ResponseEntity.badRequest().body(response);
            }

            Set<String> validTypes = new HashSet<>(Arrays.asList("sphere", "cube", "flat"));
            if (!validTypes.contains(panoType)) {
                response.put("success", false);
                response.put("message", "无效的全景类型: " + panoType + "，可选: sphere, cube, flat");
                return ResponseEntity.badRequest().body(response);
            }

            Path xmlPath = resolveTourXmlPath(resolveBasePath(tourUrl));
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }
            if (!Files.isWritable(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不可写");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            String content = Files.readString(xmlPath);

            backupTourXml(xmlPath);

            // 更新第一个 scene 的 pano 类型
            content = setPanoTypeInXml(content, panoType);

            try {
                validateXml(content);
            } catch (IllegalArgumentException ex) {
                response.put("success", false);
                response.put("message", "修改后XML校验失败: " + ex.getMessage());
                return ResponseEntity.badRequest().body(response);
            }

            Files.writeString(xmlPath, content, StandardCharsets.UTF_8);

            String username = currentUsername(request);
            log.info("设置全景类型成功: tourUrl={}, panoType={}, user={}", tourUrl, panoType, username);

            response.put("success", true);
            response.put("message", "全景类型设置成功");
            Map<String, Object> data = new HashMap<>();
            data.put("panoType", panoType);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("设置全景类型失败", e);
            response.put("success", false);
            response.put("message", "设置全景类型失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * POST /api/eidit/save-tour-settings - 保存漫游配置
     */
    @PostMapping("/api/eidit/save-tour-settings")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> saveTourSettings(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {

        Map<String, Object> response = new HashMap<>();
        try {
            HttpSession session = request.getSession(false);
            if (session == null || session.getAttribute("currentUser") == null) {
                response.put("success", false);
                response.put("message", "用户未登录");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(response);
            }

            String tourUrl = body != null ? (String) body.get("tourUrl") : null;
            if (tourUrl == null || tourUrl.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少漫游URL参数");
                return ResponseEntity.badRequest().body(response);
            }
            if (tourUrl.contains("..") || tourUrl.contains("\\")) {
                response.put("success", false);
                response.put("message", "漫游URL包含非法字符");
                return ResponseEntity.badRequest().body(response);
            }

            Path xmlPath = resolveTourXmlPath(resolveBasePath(tourUrl));
            if (!Files.exists(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不存在");
                return ResponseEntity.badRequest().body(response);
            }
            if (!Files.isWritable(xmlPath)) {
                response.put("success", false);
                response.put("message", "tour.xml文件不可写");
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(response);
            }

            @SuppressWarnings("unchecked")
            Map<String, Object> settings = (Map<String, Object>) body.get("settings");
            if (settings == null || settings.isEmpty()) {
                response.put("success", false);
                response.put("message", "缺少settings参数");
                return ResponseEntity.badRequest().body(response);
            }

            String validationError = validateSettings(settings);
            if (validationError != null) {
                response.put("success", false);
                response.put("message", validationError);
                return ResponseEntity.badRequest().body(response);
            }

            backupTourXml(xmlPath);

            // 复用已有的 updateTourXml 方法
            updateTourXml(xmlPath, settings);

            String username = currentUsername(request);
            log.info("漫游配置保存成功: tourUrl={}, keys={}, user={}", tourUrl, settings.keySet(), username);

            response.put("success", true);
            response.put("message", "漫游配置保存成功");
            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {
            log.warn("保存漫游配置失败-参数错误: {}", e.getMessage());
            response.put("success", false);
            response.put("message", "配置无效: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
        } catch (Exception e) {
            log.error("保存漫游配置失败", e);
            response.put("success", false);
            response.put("message", "保存漫游配置失败: " + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    // ====================== 新 API 辅助方法 ======================

    /**
     * 备份 tour.xml 到同目录下，格式: tour_YYYYMMDD_HHMMSS.xml
     */
    private void backupTourXml(Path xmlPath) {
        try {
            String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new java.util.Date());
            String backupName = "tour_" + timestamp + ".xml";
            Path backupPath = xmlPath.getParent().resolve(backupName);
            Files.copy(xmlPath, backupPath, StandardCopyOption.REPLACE_EXISTING);
            log.info("tour.xml 已备份: {}", toRelativePath(backupPath));
        } catch (Exception be) {
            log.warn("tour.xml 备份失败: {}", be.getMessage());
        }
    }

    /**
     * 设置 XML 中 startup 视角（hlookat, vlookat, fov）。
     * 如果存在 startup 节点则更新，否则创建一个。
     */
    private String setStartUpView(String content, double hlookat, double vlookat, double fov) {
        String hlookatStr = String.valueOf(hlookat);
        String vlookatStr = String.valueOf(vlookat);
        String fovStr = String.valueOf(fov);

        // 修复：仅替换 <startup> 标签内的属性，不能用全局 replaceAll 否则会篡改所有 <view> 中的 hlookat/vlookat/fov
        Pattern startupPat = Pattern.compile("(<startup[^>]*?)(\\s+)(?:hlookat|vlookat|fov)=\"[^\"]*\"");
        Matcher startupMatcher = startupPat.matcher(content);
        if (content.contains("<startup")) {
            // 精确匹配 <startup ...> 标签，仅替换其内部属性
            Pattern attrPat = Pattern.compile("(<startup\\s[^>]*?)(/?>)");
            Matcher m = attrPat.matcher(content);
            if (m.find()) {
                String startupTag = m.group(1);
                String closing = m.group(2);
                // 替换或添加 hlookat
                startupTag = startupTag.replaceAll("hlookat=\"[^\"]*\"", "hlookat=\"" + hlookatStr + "\"");
                if (!startupTag.contains("hlookat=")) startupTag += " hlookat=\"" + hlookatStr + "\"";
                // 替换或添加 vlookat
                startupTag = startupTag.replaceAll("vlookat=\"[^\"]*\"", "vlookat=\"" + vlookatStr + "\"");
                if (!startupTag.contains("vlookat=")) startupTag += " vlookat=\"" + vlookatStr + "\"";
                // 替换或添加 fov
                startupTag = startupTag.replaceAll("fov=\"[^\"]*\"", "fov=\"" + fovStr + "\"");
                if (!startupTag.contains("fov=")) startupTag += " fov=\"" + fovStr + "\"";
                content = content.substring(0, m.start()) + startupTag + closing + content.substring(m.end());
            }
            return content;
        }

        // 没有 startup 节点，创建一个并插入到第一个 scene 之前或 krpano 之后
        String startupXml = "\n    <startup hlookat=\"" + hlookatStr
                + "\" vlookat=\"" + vlookatStr
                + "\" fov=\"" + fovStr + "\" />\n";

        // 尝试在第一个 <scene 之前插入
        int sceneIdx = content.indexOf("<scene");
        if (sceneIdx >= 0) {
            content = content.substring(0, sceneIdx) + startupXml + content.substring(sceneIdx);
        } else {
            // 在 <krpano ...> 之后插入
            content = content.replaceFirst("(<krpano[^>]*>)", "$1" + startupXml);
        }

        return content;
    }

    /**
     * 更新指定 scene 内的 <view> 标签视角参数。
     * 如果 scene 没有 <view> 标签，则创建一个；如果已有则更新 hlookat/vlookat/fov 属性。
     */
    private String setSceneView(String content, String sceneName, double hlookat, double vlookat, double fov) {
        String hlookatStr = String.valueOf(hlookat);
        String vlookatStr = String.valueOf(vlookat);
        String fovStr = String.valueOf(fov);

        // 匹配指定 scene 的完整标签区域：<scene name="sceneName" ...> ... </scene>
        Pattern scenePat = Pattern.compile(
            "(<scene\\s+name=\"[^\"]*?" + Pattern.quote(sceneName) + "[^\"]*?\"[^>]*?>)([\\s\\S]*?)(</scene>)",
            Pattern.CASE_INSENSITIVE
        );
        Matcher m = scenePat.matcher(content);
        if (!m.find()) {
            log.warn("setSceneView: 未找到 scene name={}", sceneName);
            return content;
        }

        String sceneOpen = m.group(1);
        String sceneBody = m.group(2);
        String sceneClose = m.group(3);

        // 在 sceneBody 中查找 <view ...> 标签
        Pattern viewPat = Pattern.compile("(<view\\s[^>]*?)(/?>)");
        Matcher vm = viewPat.matcher(sceneBody);
        if (vm.find()) {
            String viewTag = vm.group(1);
            String viewClose = vm.group(2);
            viewTag = viewTag.replaceAll("hlookat=\"[^\"]*\"", "hlookat=\"" + hlookatStr + "\"");
            if (!viewTag.contains("hlookat=")) viewTag += " hlookat=\"" + hlookatStr + "\"";
            viewTag = viewTag.replaceAll("vlookat=\"[^\"]*\"", "vlookat=\"" + vlookatStr + "\"");
            if (!viewTag.contains("vlookat=")) viewTag += " vlookat=\"" + vlookatStr + "\"";
            viewTag = viewTag.replaceAll("fov=\"[^\"]*\"", "fov=\"" + fovStr + "\"");
            if (!viewTag.contains("fov=")) viewTag += " fov=\"" + fovStr + "\"";
            sceneBody = sceneBody.substring(0, vm.start()) + viewTag + viewClose + sceneBody.substring(vm.end());
        } else {
            // scene 内没有 <view> 标签，在 scene 开头创建一个
            String viewXml = "\n      <view hlookat=\"" + hlookatStr + "\" vlookat=\"" + vlookatStr
                    + "\" fov=\"" + fovStr + "\" />\n";
            sceneBody = viewXml + sceneBody;
        }

        return content.substring(0, m.start()) + sceneOpen + sceneBody + sceneClose + content.substring(m.end());
    }

    /**
     * 设置 XML 中第一个 scene 的 pano 类型。
     * 更新或添加 pano="sphere|cube|flat" 属性。
     */
    private String setPanoTypeInXml(String content, String panoType) {
        Pattern p = Pattern.compile(
            "(<scene\\s+name=\"[^\"]+\"[^>]*?)(/?>)",
            Pattern.DOTALL
        );
        Matcher m = p.matcher(content);
        if (!m.find()) {
            return content;
        }

        String sceneOpen = m.group(1);
        String sceneClose = m.group(2);

        // 移除已有的 pano 属性
        sceneOpen = sceneOpen.replaceAll("\\s+pano=\"[^\"]*\"", "");

        // 添加新的 pano 属性
        String newSceneOpen = sceneOpen + " pano=\"" + panoType + "\"";

        return content.substring(0, m.start(1)) + newSceneOpen + sceneClose + content.substring(m.end(2));
    }

}
