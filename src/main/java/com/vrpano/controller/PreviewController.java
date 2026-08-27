package com.vrpano.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * 预览页面控制器
 * 处理 /preview/** 路径的请求，返回 preview 目录下的静态 HTML 文件
 */
@Slf4j
@Controller
public class PreviewController {

    private static final String PREVIEW_DIR = "static/preview/";

    /**
     * 处理预览页面请求
     * @param name 预览页面名称（包含中文，URL编码后的）
     * @return 静态 HTML 文件内容
     * 
     * 注释：此方法已禁用，改用静态资源处理器直接处理 /preview/** 路径
     * 避免与静态资源路径冲突，确保 HTML 文件能被正确访问
     */
    // @GetMapping("/preview/{name}")
    // public ResponseEntity<Resource> preview(@PathVariable String name) {
    //     try {
    //         String decodedName = URLDecoder.decode(name, StandardCharsets.UTF_8.name());
    //         log.info("预览页面请求: {}", decodedName);

    //         String fileName = decodedName.endsWith(".html") ? decodedName : decodedName + ".html";
    //         String resourcePath = PREVIEW_DIR + fileName;

    //         Resource resource = new ClassPathResource(resourcePath);
    //         if (!resource.exists()) {
    //             log.warn("预览页面不存在: {}", resourcePath);
    //             return ResponseEntity.notFound().build();
    //         }

    //         HttpHeaders headers = new HttpHeaders();
    //         headers.setContentType(MediaType.TEXT_HTML);

    //         return ResponseEntity.ok()
    //                 .headers(headers)
    //                 .body(resource);
    //     } catch (Exception e) {
    //         log.error("处理预览页面请求失败: {}", name, e);
    //         return ResponseEntity.internalServerError().build();
    //     }
    // }
}