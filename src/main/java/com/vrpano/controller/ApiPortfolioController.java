package com.vrpano.controller;

import com.vrpano.model.Portfolio;
import com.vrpano.service.PortfolioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/api/portfolio")
@RequiredArgsConstructor
public class ApiPortfolioController {

    private final PortfolioService portfolioService;

    @GetMapping("/user-projects")
    public ResponseEntity<Map<String, Object>> getUserProjects(HttpServletRequest request) {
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

            List<Portfolio> imageProjects = portfolioService.getUserPortfoliosByCategory(userId, "image");
            List<Portfolio> videoProjects = portfolioService.getUserPortfoliosByCategory(userId, "video");

            long imageCount = portfolioService.countUserPortfoliosByCategory(userId, "image");
            long videoCount = portfolioService.countUserPortfoliosByCategory(userId, "video");

            Map<String, Object> data = new HashMap<>();
            data.put("imageProjects", imageProjects.stream()
                    .map(p -> {
                        Map<String, Object> project = new HashMap<>();
                        project.put("id", p.getId());
                        project.put("title", p.getTitle());
                        project.put("category", p.getCategory());
                        return project;
                    })
                    .collect(Collectors.toList()));
            data.put("videoProjects", videoProjects.stream()
                    .map(p -> {
                        Map<String, Object> project = new HashMap<>();
                        project.put("id", p.getId());
                        project.put("title", p.getTitle());
                        project.put("category", p.getCategory());
                        return project;
                    })
                    .collect(Collectors.toList()));
            data.put("imageCount", imageCount);
            data.put("videoCount", videoCount);
            data.put("totalCount", imageCount + videoCount);

            response.put("success", true);
            response.put("data", data);
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("获取用户项目列表失败", e);
            response.put("success", false);
            response.put("message", "获取项目列表失败：" + e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
        }
    }

    private Long extractUserId(Object userObj) {
        if (userObj == null) {
            return null;
        }
        try {
            if (userObj instanceof com.vrpano.model.User) {
                return ((com.vrpano.model.User) userObj).getId();
            }
            return null;
        } catch (Exception e) {
            log.warn("提取用户ID失败", e);
            return null;
        }
    }
}
