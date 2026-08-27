package com.vrpano.controller;

import com.vrpano.model.User;
import com.vrpano.service.AuthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.net.ConnectException;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@Controller
@RequiredArgsConstructor
public class RegisterController {
    
    private final AuthService authService;
    
    @GetMapping("/Register")
    public String registerPage() {
        return "Register";
    }
    
    @GetMapping("/RegisterResult")
    public String registerResultPage(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String message,
            @RequestParam(required = false) String username,
            Model model) {
        
        log.info("访问注册结果页面 - status: {}, message: {}, username: {}", status, message, username);
        
        String resultStatus = status != null ? status : "success";
        String resultMessage = message != null ? message : "恭喜您，账号注册成功！";
        
        model.addAttribute("status", resultStatus);
        model.addAttribute("message", resultMessage);
        model.addAttribute("username", username);
        
        return "RegisterResult";
    }
    
    @PostMapping("/api/auth/register")
    public Object register(@RequestParam String username,
                          @RequestParam String password,
                          @RequestParam(required = false) String email,
                          @RequestParam(required = false) String phone,
                          @RequestHeader(value = "X-Requested-With", required = false) String requestedWith,
                          RedirectAttributes redirectAttributes) {
        
        log.info("=== 注册请求开始 ===");
        log.info("接收到的参数 - username: {}, email: {}, phone: {}", username, email, phone);
        
        boolean isAjax = "XMLHttpRequest".equals(requestedWith);
        
        try {
            // 参数验证
            if (username == null || username.trim().isEmpty()) {
                log.warn("参数验证失败：用户名为空");
                if (isAjax) {
                    return ResponseEntity.badRequest().body(Map.of(
                        "success", false,
                        "message", "用户名不能为空"
                    ));
                }
                redirectAttributes.addFlashAttribute("status", "error");
                redirectAttributes.addFlashAttribute("message", "用户名不能为空");
                return "redirect:/RegisterResult";
            }
            
            if (username.length() < 3 || username.length() > 50) {
                log.warn("参数验证失败：用户名长度不符合要求 - length: {}", username.length());
                if (isAjax) {
                    return ResponseEntity.badRequest().body(Map.of(
                        "success", false,
                        "message", "用户名长度必须在3-50个字符之间"
                    ));
                }
                redirectAttributes.addFlashAttribute("status", "error");
                redirectAttributes.addFlashAttribute("message", "用户名长度必须在3-50个字符之间");
                return "redirect:/RegisterResult";
            }
            
            if (password == null || password.length() < 6) {
                log.warn("参数验证失败：密码长度不足 - length: {}", password != null ? password.length() : 0);
                if (isAjax) {
                    return ResponseEntity.badRequest().body(Map.of(
                        "success", false,
                        "message", "密码长度至少为6位"
                    ));
                }
                redirectAttributes.addFlashAttribute("status", "error");
                redirectAttributes.addFlashAttribute("message", "密码长度至少为6位");
                return "redirect:/RegisterResult";
            }
            
            log.info("参数验证通过，准备调用Service层");
            
            // 调用业务层进行注册
            User user = authService.register(username, password, email, phone);
            
            log.info("=== 注册成功 ===");
            log.info("用户ID: {}, 用户名: {}", user.getId(), user.getUsername());
            log.info("创建时间: {}", user.getCreateTime());
            
            // 注册成功，跳转到结果页面
            if (isAjax) {
                return ResponseEntity.ok(Map.of(
                    "success", true,
                    "message", "恭喜您，账号注册成功！"
                ));
            }
            redirectAttributes.addFlashAttribute("status", "success");
            redirectAttributes.addFlashAttribute("message", "恭喜您，账号注册成功！");
            return "redirect:/RegisterResult";
            
        } catch (RuntimeException e) {
            // 业务异常（如用户名已存在）
            log.error("=== 注册失败：业务异常 ===");
            log.error("异常类型: {}", e.getClass().getName());
            log.error("异常消息: {}", e.getMessage());
            log.error("异常堆栈:", e);
            
            String errorMessage = e.getMessage();
            if (errorMessage.contains("用户名已存在")) {
                errorMessage = "用户名已被注册，请更换用户名";
            } else {
                errorMessage = "注册失败：" + errorMessage;
            }
            
            if (isAjax) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "success", false,
                    "message", errorMessage
                ));
            }
            
            redirectAttributes.addFlashAttribute("status", "error");
            redirectAttributes.addFlashAttribute("message", errorMessage);
            return "redirect:/RegisterResult";
            
        } catch (Exception e) {
            // 其他异常（包括 DataIntegrityViolationException 和 TransactionSystemException）
            log.error("=== 注册失败：异常 ===");
            log.error("异常类型: {}", e.getClass().getName());
            log.error("异常消息: {}", e.getMessage());
            log.error("异常堆栈:", e);
            
            // 获取根本原因
            Throwable rootCause = getRootCause(e);
            String rootCauseMessage = rootCause.getMessage();
            log.error("根本原因: {}", rootCauseMessage);
            
            String errorMessage;
            
            // 根据异常类型和消息判断具体原因
            if (e.getClass().getName().contains("DataIntegrityViolationException")) {
                // 数据库约束冲突
                if (rootCauseMessage.contains("Duplicate entry") || rootCauseMessage.contains("unique constraint")) {
                    errorMessage = "用户名或邮箱已被注册，请更换";
                } else if (rootCauseMessage.contains("cannot be null") || rootCauseMessage.contains("NULL")) {
                    errorMessage = "必填字段不能为空";
                } else if (rootCauseMessage.contains("Data too long")) {
                    errorMessage = "输入数据长度超出限制";
                } else {
                    errorMessage = "数据库约束冲突：" + rootCauseMessage;
                }
            } else if (e.getClass().getName().contains("TransactionSystemException")) {
                // 事务异常
                errorMessage = "事务处理失败，请稍后重试";
            } else if (rootCause instanceof ConnectException || rootCauseMessage.contains("Connection refused")) {
                // 数据库连接失败
                errorMessage = "数据库连接失败，请检查数据库服务是否启动";
            } else if (rootCauseMessage.contains("Access denied")) {
                // 数据库权限不足
                errorMessage = "数据库权限不足，请联系管理员";
            } else if (rootCauseMessage.contains("Unknown database")) {
                // 数据库不存在
                errorMessage = "数据库不存在，请先创建数据库";
            } else if (rootCauseMessage.contains("Communications link failure")) {
                // 通信链路失败
                errorMessage = "无法连接到数据库服务器，请检查网络连接";
            } else {
                // 其他未知异常
                errorMessage = "注册过程中出现错误：" + rootCauseMessage;
            }
            
            if (isAjax) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of(
                    "success", false,
                    "message", errorMessage
                ));
            }
            
            redirectAttributes.addFlashAttribute("status", "error");
            redirectAttributes.addFlashAttribute("message", errorMessage);
            return "redirect:/RegisterResult";
        }
    }
    
    /**
     * 获取异常的根本原因
     */
    private Throwable getRootCause(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }
}
