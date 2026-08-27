package com.vrpano.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据库诊断控制器
 * 用于检查数据库连接和数据状态
 */
@Slf4j
@RestController
@RequestMapping("/api/diagnostic")
@RequiredArgsConstructor
public class DatabaseDiagnosticController {
    
    private final DataSource dataSource;
    
    /**
     * 测试数据库连接
     */
    @GetMapping("/db-connection")
    public Map<String, Object> testConnection() {
        Map<String, Object> result = new HashMap<>();
        
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();
            
            result.put("status", "success");
            result.put("database", metaData.getDatabaseProductName());
            result.put("version", metaData.getDatabaseProductVersion());
            result.put("url", metaData.getURL());
            result.put("username", metaData.getUserName());
            result.put("connectionValid", connection.isValid(5));
            
            log.info("数据库连接测试成功: {}", result);
        } catch (Exception e) {
            result.put("status", "error");
            result.put("message", e.getMessage());
            log.error("数据库连接测试失败", e);
        }
        
        return result;
    }
    
    /**
     * 检查用户表结构和数据
     */
    @GetMapping("/user-table")
    public Map<String, Object> checkUserTable() {
        Map<String, Object> result = new HashMap<>();
        
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            
            // 检查表是否存在
            ResultSet tables = connection.getMetaData().getTables(null, null, "sys_user", null);
            boolean tableExists = tables.next();
            result.put("tableExists", tableExists);
            tables.close();
            
            if (tableExists) {
                // 查询用户数量
                ResultSet countRs = statement.executeQuery("SELECT COUNT(*) FROM sys_user");
                if (countRs.next()) {
                    result.put("userCount", countRs.getInt(1));
                }
                countRs.close();
                
                // 查询所有用户
                ResultSet userRs = statement.executeQuery(
                    "SELECT id, username, email, phone, nickname, role, enabled, create_time FROM sys_user"
                );
                List<Map<String, Object>> users = new ArrayList<>();
                while (userRs.next()) {
                    Map<String, Object> user = new HashMap<>();
                    user.put("id", userRs.getLong("id"));
                    user.put("username", userRs.getString("username"));
                    user.put("email", userRs.getString("email"));
                    user.put("phone", userRs.getString("phone"));
                    user.put("nickname", userRs.getString("nickname"));
                    user.put("role", userRs.getString("role"));
                    user.put("enabled", userRs.getBoolean("enabled"));
                    user.put("createTime", userRs.getTimestamp("create_time"));
                    users.add(user);
                }
                userRs.close();
                result.put("users", users);
            }
            
            result.put("status", "success");
            log.info("用户表检查完成: {}", result);
        } catch (Exception e) {
            result.put("status", "error");
            result.put("message", e.getMessage());
            log.error("用户表检查失败", e);
        }
        
        return result;
    }
    
    /**
     * 测试插入用户数据
     */
    @GetMapping("/test-insert")
    public Map<String, Object> testInsert() {
        Map<String, Object> result = new HashMap<>();
        
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            
            // 测试插入一条数据
            String testUsername = "test_" + System.currentTimeMillis();
            String sql = String.format(
                "INSERT INTO sys_user (username, password, email, nickname, role, enabled, create_time, update_time) " +
                "VALUES ('%s', '$2a$10$test', 'test@test.com', '测试用户', 'USER', TRUE, NOW(), NOW())",
                testUsername
            );
            
            int rows = statement.executeUpdate(sql);
            result.put("insertedRows", rows);
            result.put("testUsername", testUsername);
            
            // 查询刚插入的数据
            ResultSet rs = statement.executeQuery(
                "SELECT * FROM sys_user WHERE username = '" + testUsername + "'"
            );
            if (rs.next()) {
                result.put("insertedId", rs.getLong("id"));
                result.put("insertedUsername", rs.getString("username"));
            }
            rs.close();
            
            // 删除测试数据
            statement.executeUpdate("DELETE FROM sys_user WHERE username = '" + testUsername + "'");
            result.put("testDataCleaned", true);
            
            result.put("status", "success");
            result.put("message", "数据库读写测试成功");
            log.info("数据库插入测试成功: {}", result);
        } catch (Exception e) {
            result.put("status", "error");
            result.put("message", e.getMessage());
            log.error("数据库插入测试失败", e);
        }
        
        return result;
    }
}
