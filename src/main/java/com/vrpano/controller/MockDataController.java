package com.vrpano.controller;

import com.vrpano.model.User;
import com.vrpano.model.News;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/mock")
public class MockDataController {

    @GetMapping("/users")
    public Map<String, Object> getMockUsers() {
        Map<String, Object> response = new HashMap<>();
        response.put("code", 200);
        response.put("message", "Mock Users Data");
        response.put("data", createMockUsers());
        response.put("total", 3);
        return response;
    }

    @GetMapping("/news")
    public Map<String, Object> getMockNews() {
        Map<String, Object> response = new HashMap<>();
        response.put("code", 200);
        response.put("message", "Mock News Data");
        response.put("data", createMockNews());
        response.put("total", 3);
        return response;
    }

    @GetMapping("/all")
    public Map<String, Object> getAllMockData() {
        Map<String, Object> response = new HashMap<>();
        response.put("code", 200);
        response.put("message", "All Mock Data");
        
        Map<String, Object> data = new HashMap<>();
        data.put("users", createMockUsers());
        data.put("news", createMockNews());
        
        response.put("data", data);
        return response;
    }

    /**
     * 创建 Mock User 数据列表
     */
    private List<User> createMockUsers() {
        List<User> users = new ArrayList<>();
        
        // 管理员用户
        User admin = new User();
        admin.setId(1L);
        admin.setUsername("admin");
        admin.setPassword("admin123");
        admin.setEmail("admin@vrpano.com");
        admin.setPhone("13900001111");
        admin.setNickname("系统管理员");
        admin.setAvatar("/uploads/avatar/admin.png");
        admin.setRole("ADMIN");
        admin.setEnabled(true);
        admin.setCreateTime(LocalDateTime.of(2026, 1, 1, 10, 0, 0));
        admin.setUpdateTime(LocalDateTime.of(2026, 6, 30, 16, 0, 0));
        users.add(admin);
        
        // 普通用户1
        User user1 = new User();
        user1.setId(2L);
        user1.setUsername("zhangsan");
        user1.setPassword("user123");
        user1.setEmail("zhangsan@example.com");
        user1.setPhone("13800002222");
        user1.setNickname("张三");
        user1.setAvatar("/uploads/avatar/user1.png");
        user1.setRole("USER");
        user1.setEnabled(true);
        user1.setCreateTime(LocalDateTime.of(2026, 2, 15, 9, 30, 0));
        user1.setUpdateTime(LocalDateTime.of(2026, 6, 28, 14, 20, 0));
        users.add(user1);
        
        // 普通用户2
        User user2 = new User();
        user2.setId(3L);
        user2.setUsername("lisi");
        user2.setPassword("user456");
        user2.setEmail("lisi@example.com");
        user2.setPhone("13800003333");
        user2.setNickname("李四");
        user2.setAvatar("/uploads/avatar/user2.png");
        user2.setRole("USER");
        user2.setEnabled(true);
        user2.setCreateTime(LocalDateTime.of(2026, 3, 20, 11, 15, 0));
        user2.setUpdateTime(LocalDateTime.of(2026, 6, 25, 10, 45, 0));
        users.add(user2);
        
        return users;
    }

    /**
     * 创建 Mock News 数据列表
     */
    private List<News> createMockNews() {
        List<News> newsList = new ArrayList<>();
        
        // 新闻1 - VR全景技术
        News news1 = new News();
        news1.setId(1L);
        news1.setTitle("VR全景技术引领未来，沉浸式体验成为新趋势");
        news1.setContent("随着VR全景技术的不断发展，越来越多的行业开始采用沉浸式体验来展示产品和服务。从房地产到旅游业，从教育到医疗，VR全景正在改变我们与世界互动的方式...");
        news1.setCoverImage("/uploads/news/vr-technology.jpg");
        news1.setAuthor("技术编辑");
        news1.setCategory("科技");
        news1.setViewCount(1256);
        news1.setPublished(true);
        news1.setPublishTime(LocalDateTime.of(2026, 6, 15, 10, 0, 0));
        news1.setCreateTime(LocalDateTime.of(2026, 6, 14, 15, 30, 0));
        news1.setUpdateTime(LocalDateTime.of(2026, 6, 30, 9, 0, 0));
        newsList.add(news1);
        
        // 新闻2 - 体育场馆设计
        News news2 = new News();
        news2.setId(2L);
        news2.setTitle("最新体育场馆设计方案发布，创新设计理念获好评");
        news2.setContent("最新发布的体育场馆设计方案融合了现代建筑美学与功能实用性，采用环保材料和智能管理系统，为观众提供更舒适的观赛体验...");
        news2.setCoverImage("/uploads/news/stadium-design.jpg");
        news2.setAuthor("建筑记者");
        news2.setCategory("建筑");
        news2.setViewCount(856);
        news2.setPublished(true);
        news2.setPublishTime(LocalDateTime.of(2026, 6, 20, 14, 0, 0));
        news2.setCreateTime(LocalDateTime.of(2026, 6, 19, 16, 45, 0));
        news2.setUpdateTime(LocalDateTime.of(2026, 6, 28, 11, 30, 0));
        newsList.add(news2);
        
        // 新闻3 - 公司动态
        News news3 = new News();
        news3.setId(3L);
        news3.setTitle("VRpano公司荣获年度最佳创新企业奖");
        news3.setContent("在近日举办的年度科技创新大会上，VRpano公司凭借其在VR全景领域的卓越贡献，荣获年度最佳创新企业奖...");
        news3.setCoverImage("/uploads/news/company-award.jpg");
        news3.setAuthor("公关部门");
        news3.setCategory("公司动态");
        news3.setViewCount(2345);
        news3.setPublished(true);
        news3.setPublishTime(LocalDateTime.of(2026, 6, 25, 18, 0, 0));
        news3.setCreateTime(LocalDateTime.of(2026, 6, 24, 20, 15, 0));
        news3.setUpdateTime(LocalDateTime.of(2026, 6, 30, 16, 40, 0));
        newsList.add(news3);
        
        return newsList;
    }
}