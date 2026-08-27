package com.vrpano.controller;

import com.vrpano.service.ProgressTrackingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Mock进度测试控制器
 * 用于本地测试进度条更新逻辑，不依赖krpanotools
 * 使用otto用户已有的VR图片数据模拟整个流程
 */
@Slf4j
@RestController
@RequestMapping("/api/mock")
@RequiredArgsConstructor
public class MockProgressController {

    private final ProgressTrackingService progressTrackingService;

    /**
     * Otto用户的Mock VR图片数据
     */
    private static final String MOCK_USERNAME = "otto";
    private static final String MOCK_FOLDER = "多米尼加共和国加勒比海的天堂";
    
    private static final List<Map<String, String>> MOCK_VR_IMAGES = new ArrayList<>();
    
    static {
        // 初始化Mock VR图片数据（基于实际文件）
        String[] imageNames = {"1.jpg", "2.jpg", "3.jpg", "4.jpg", "5.jpg", 
                                 "6.jpg", "7.jpg", "8.jpg", "9.jpg", "10.jpg"};
        long[] imageSizes = {2956136, 2505594, 1846625, 3104945, 1990731,
                             2557236, 3675817, 3157001, 2540691, 2719161};
        
        for (int i = 0; i < imageNames.length; i++) {
            Map<String, String> img = new HashMap<>();
            img.put("name", imageNames[i]);
            img.put("url", "/VRimage/otto/" + MOCK_FOLDER + "/" + imageNames[i]);
            img.put("path", "E:\\CODE\\JAVA\\VR-Panorama\\VRimage\\otto\\" + MOCK_FOLDER + "\\" + imageNames[i]);
            img.put("size", String.valueOf(imageSizes[i]));
            MOCK_VR_IMAGES.add(img);
        }
    }

    /**
     * 获取Mock VR图片列表
     */
    @GetMapping("/vr-images")
    public ResponseEntity<Map<String, Object>> getMockVrImages() {
        Map<String, Object> response = new HashMap<>();
        response.put("success", true);
        response.put("data", MOCK_VR_IMAGES);
        response.put("username", MOCK_USERNAME);
        response.put("folder", MOCK_FOLDER);
        log.info("返回Mock VR图片数据 - 数量: {}", MOCK_VR_IMAGES.size());
        return ResponseEntity.ok(response);
    }

    /**
     * 启动Mock漫游项目创建（模拟进度更新）
     */
    @PostMapping("/create-panorama")
    public ResponseEntity<Map<String, Object>> createMockPanorama() {
        Map<String, Object> response = new HashMap<>();

        try {
            String taskId = progressTrackingService.createTask("mock_panorama");
            log.info("创建Mock进度任务 - taskId: {}", taskId);

            response.put("taskId", taskId);
            response.put("success", true);
            response.put("message", "Mock任务已创建，正在后台模拟处理");

            // 异步模拟进度更新
            new Thread(() -> simulatePanoramaCreation(taskId), "mock-panorama-" + taskId).start();

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("创建Mock任务失败", e);
            response.put("success", false);
            response.put("message", "创建Mock任务失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 模拟VR漫游项目创建过程
     */
    private void simulatePanoramaCreation(String taskId) {
        try {
            log.info("开始模拟VR漫游项目创建 - taskId: {}", taskId);

            // 阶段1: 验证用户身份 (5%)
            progressTrackingService.updateProgress(taskId, 5, "验证用户身份");
            Thread.sleep(500);

            // 阶段2: 验证项目参数 (10%)
            progressTrackingService.updateProgress(taskId, 10, "验证项目参数");
            Thread.sleep(500);

            // 阶段3: 准备复制图片 (15%)
            progressTrackingService.updateProgress(taskId, 15, "准备复制图片");
            Thread.sleep(500);

            // 阶段4: 模拟复制图片 (15%-35%)
            int totalImages = MOCK_VR_IMAGES.size();
            for (int i = 0; i < totalImages; i++) {
                int progress = 15 + (int) ((i + 1) * 20.0 / totalImages);
                progressTrackingService.updateProgress(taskId, Math.min(progress, 35),
                        "复制图片 " + (i + 1) + "/" + totalImages + " - " + MOCK_VR_IMAGES.get(i).get("name"));
                Thread.sleep(300);
            }

            // 阶段5: 启动krpanotools处理 (35%)
            progressTrackingService.updateProgress(taskId, 35, "启动krpanotools处理");
            Thread.sleep(500);

            // 阶段6: 模拟krpanotools处理图片 (35%-85%)
            String[] stages = {
                    "正在初始化处理环境...",
                    "正在加载全景图...",
                    "正在优化图片质量...",
                    "正在生成立方体贴图...",
                    "正在压缩纹理...",
                    "正在构建漫游结构..."
            };

            for (int i = 0; i < totalImages; i++) {
                int progress = 35 + (int) ((i + 1) * 50.0 / totalImages);
                String stageMsg = stages[Math.min(i, stages.length - 1)];
                progressTrackingService.updateProgress(taskId, Math.min(progress, 85),
                        stageMsg + "（已处理 " + (i + 1) + "/" + totalImages + " 张）");
                Thread.sleep(500);
            }

            // 阶段7: 全景图处理完成 (85%)
            progressTrackingService.updateProgress(taskId, 85, "全景图处理完成，正在生成漫游文件...");
            Thread.sleep(500);

            // 阶段8: 准备复制项目文件 (86%)
            progressTrackingService.updateProgress(taskId, 86, "准备复制项目文件");
            Thread.sleep(500);

            // 阶段9: 模拟复制项目文件 (86%-94%)
            int totalFiles = 15;
            for (int i = 0; i < totalFiles; i++) {
                int progress = 86 + (int) ((i + 1) * 8.0 / totalFiles);
                progressTrackingService.updateProgress(taskId, Math.min(progress, 94),
                        "复制项目文件 " + (i + 1) + "/" + totalFiles);
                Thread.sleep(200);
            }

            // 阶段10: 清理临时文件 (95%)
            progressTrackingService.updateProgress(taskId, 95, "清理临时文件");
            Thread.sleep(500);

            // 阶段11: 写入元数据文件 (96%)
            progressTrackingService.updateProgress(taskId, 96, "写入元数据文件");
            Thread.sleep(500);

            // 阶段12: 完成 (100%)
            progressTrackingService.updateProgress(taskId, 100, "漫游项目创建成功");
            
            // 设置任务结果
            Map<String, Object> result = new HashMap<>();
            result.put("projectName", "测试漫游项目_Mock");
            result.put("url", "/VRimage/otto/" + MOCK_FOLDER + "/tour.html");
            result.put("path", "E:\\CODE\\JAVA\\VR-Panorama\\VRimage\\otto\\" + MOCK_FOLDER);
            progressTrackingService.setTaskResult(taskId, result);

            log.info("Mock VR漫游项目创建完成 - taskId: {}", taskId);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Mock任务被中断 - taskId: {}", taskId);
            progressTrackingService.markFailed(taskId, "Mock任务被中断");
        } catch (Exception e) {
            log.error("Mock任务执行失败 - taskId: {}", taskId, e);
            progressTrackingService.markFailed(taskId, "Mock任务执行失败：" + e.getMessage());
        }
    }

    /**
     * 快速测试模式 - 进度更新更快
     */
    @PostMapping("/create-panorama-fast")
    public ResponseEntity<Map<String, Object>> createMockPanoramaFast() {
        Map<String, Object> response = new HashMap<>();

        try {
            String taskId = progressTrackingService.createTask("mock_fast");
            log.info("创建快速Mock进度任务 - taskId: {}", taskId);

            response.put("taskId", taskId);
            response.put("success", true);
            response.put("message", "快速Mock任务已创建");

            new Thread(() -> simulateFastPanoramaCreation(taskId), "mock-fast-" + taskId).start();

            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("创建快速Mock任务失败", e);
            response.put("success", false);
            response.put("message", "创建快速Mock任务失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    /**
     * 快速模拟进度更新
     */
    private void simulateFastPanoramaCreation(String taskId) {
        try {
            int[] progressSteps = {5, 10, 15, 25, 35, 50, 65, 75, 85, 90, 95, 100};
            String[] messages = {
                    "验证用户身份",
                    "验证项目参数",
                    "准备复制图片",
                    "复制图片完成",
                    "启动krpanotools处理",
                    "正在处理全景图...",
                    "正在生成立方体贴图...",
                    "正在压缩纹理...",
                    "全景图处理完成",
                    "复制项目文件",
                    "写入元数据文件",
                    "漫游项目创建成功"
            };

            for (int i = 0; i < progressSteps.length; i++) {
                progressTrackingService.updateProgress(taskId, progressSteps[i], messages[i]);
                Thread.sleep(500);
            }

            Map<String, Object> result = new HashMap<>();
            result.put("projectName", "快速测试_Mock");
            result.put("url", "/VRimage/otto/" + MOCK_FOLDER + "/tour.html");
            result.put("path", "E:\\CODE\\JAVA\\VR-Panorama\\VRimage\\otto\\" + MOCK_FOLDER);
            progressTrackingService.setTaskResult(taskId, result);

            log.info("快速Mock任务完成 - taskId: {}", taskId);

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            progressTrackingService.markFailed(taskId, "快速Mock任务被中断");
        } catch (Exception e) {
            progressTrackingService.markFailed(taskId, "快速Mock任务失败：" + e.getMessage());
        }
    }
}
