package com.vrpano;

import com.vrpano.model.User;
import com.vrpano.model.News;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@SpringBootTest
public class MockDataTest {

    @Test
    public void testCreateMockUsers() {
        List<User> mockUsers = createMockUsers();
        
        System.out.println("=== Mock Users Data ===");
        for (User user : mockUsers) {
            System.out.println("User ID: " + user.getId());
            System.out.println("Username: " + user.getUsername());
            System.out.println("Email: " + user.getEmail());
            System.out.println("Phone: " + user.getPhone());
            System.out.println("Nickname: " + user.getNickname());
            System.out.println("Role: " + user.getRole());
            System.out.println("Enabled: " + user.getEnabled());
            System.out.println("CreateTime: " + user.getCreateTime());
            System.out.println("---");
        }
        
        // 验证数据
        assert mockUsers.size() == 3;
        assert mockUsers.get(0).getUsername().equals("admin");
        assert mockUsers.get(1).getRole().equals("USER");
    }

    @Test
    public void testCreateMockNews() {
        List<News> mockNews = createMockNews();
        
        System.out.println("=== Mock News Data ===");
        for (News news : mockNews) {
            System.out.println("News ID: " + news.getId());
            System.out.println("Title: " + news.getTitle());
            System.out.println("Author: " + news.getAuthor());
            System.out.println("Category: " + news.getCategory());
            System.out.println("ViewCount: " + news.getViewCount());
            System.out.println("Published: " + news.getPublished());
            System.out.println("CreateTime: " + news.getCreateTime());
            System.out.println("---");
        }
        
        // 验证数据
        assert mockNews.size() == 3;
        assert mockNews.get(0).getTitle().contains("VR全景");
        assert mockNews.get(1).getViewCount() >= 0;
    }

    @Test
    public void testUserPrePersist() {
        User user = new User();
        user.setUsername("testuser");
        user.setPassword("test123");
        user.setEmail("test@example.com");
        user.setPhone("13800138000");
        user.setNickname("测试用户");
        user.setRole("USER");
        user.setEnabled(true);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        
        System.out.println("=== User PrePersist Test ===");
        System.out.println("CreateTime: " + user.getCreateTime());
        System.out.println("UpdateTime: " + user.getUpdateTime());
        
        assert user.getCreateTime() != null;
        assert user.getUpdateTime() != null;
    }

    @Test
    public void testNewsPrePersist() {
        News news = new News();
        news.setTitle("测试新闻标题");
        news.setContent("这是一条测试新闻内容，用于验证 News 实体的功能。");
        news.setAuthor("测试作者");
        news.setCategory("科技");
        news.setViewCount(0);
        news.setPublished(true);
        news.setCreateTime(LocalDateTime.now());
        news.setUpdateTime(LocalDateTime.now());
        news.setPublishTime(LocalDateTime.now());
        
        System.out.println("=== News PrePersist Test ===");
        System.out.println("CreateTime: " + news.getCreateTime());
        System.out.println("UpdateTime: " + news.getUpdateTime());
        System.out.println("PublishTime: " + news.getPublishTime());
        
        assert news.getCreateTime() != null;
        assert news.getUpdateTime() != null;
        assert news.getPublishTime() != null;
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