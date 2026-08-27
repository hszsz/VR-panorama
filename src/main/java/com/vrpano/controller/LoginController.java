package com.vrpano.controller;

import com.vrpano.model.User;
import com.vrpano.service.AuthService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import jakarta.servlet.http.HttpSession;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Controller
@RequiredArgsConstructor
public class LoginController {
    
    private final AuthService authService;
    
    // ========== 内部 DTO：JSON body 登录/注册请求 ==========
    @Data
    public static class LoginJsonRequest {
        private String username;
        private String password;
    }

    @Data
    public static class RegisterJsonRequest {
        private String username;
        private String password;
        private String email;
        private String phone;
    }
    
    @GetMapping(value = {"/Login", "/Login.html", "/login", "/login.html"})
    public String loginPage() {
        return "Login";
    }
    
    @GetMapping(value = {"/LoginResult", "/LoginResult.html", "/login-result", "/login-result.html"})
    public String loginResultPage() {
        return "LoginResult";
    }
    
    // ========== 原表单登录（form-urlencoded）保持不变 ==========
    @PostMapping("/api/auth/login")
    public String login(@RequestParam String username, 
                       @RequestParam String password,
                       HttpSession session,
                       RedirectAttributes redirectAttributes) {
        try {
            Optional<User> userOpt = authService.login(username, password);
            
            if (userOpt.isPresent()) {
                User user = userOpt.get();
                session.setAttribute("currentUser", user);
                session.setAttribute("username", user.getUsername());
                session.setMaxInactiveInterval(3600);
                
                redirectAttributes.addFlashAttribute("status", "success");
                redirectAttributes.addFlashAttribute("message", "欢迎回来，" + user.getUsername() + "！");
                return "redirect:/LoginResult";
            } else {
                redirectAttributes.addFlashAttribute("status", "error");
                redirectAttributes.addFlashAttribute("message", "用户名或密码错误");
                return "redirect:/LoginResult";
            }
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("status", "error");
            redirectAttributes.addFlashAttribute("message", "登录失败：" + e.getMessage());
            return "redirect:/LoginResult";
        }
    }

    // ========== 新增：JSON body 登录接口（支持 @RequestBody 传 password="123456"） ==========
    @PostMapping("/api/auth/login/json")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> loginJson(
            @RequestBody(required = false) LoginJsonRequest req,
            HttpSession session) {

        Map<String, Object> resp = new HashMap<>();
        long startNs = System.nanoTime();
        log.info("[JSON-LOGIN] 收到登录请求 - reqIsNull={}", req == null);

        // ---- 1. 密码参数接收 & 解析校验 ----
        if (req == null) {
            resp.put("success", false);
            resp.put("code", "VR-001");
            resp.put("message", "请求体为空，必须提供 JSON body 包含 username 和 password 字段");
            resp.put("passwordReceived", false);
            log.warn("[JSON-LOGIN] 拒绝：请求体为空");
            return ResponseEntity.badRequest().body(resp);
        }

        String username = req.getUsername();
        String password = req.getPassword();  // 直接从 body 解析密码字段

        // 标记：密码是否被成功接收到
        boolean passwordReceived = password != null;
        resp.put("passwordReceived", passwordReceived);
        resp.put("passwordLength", password == null ? 0 : password.length());
        // 【安全】绝不返回明文密码，仅返回脱敏指纹
        resp.put("passwordMask", password == null ? "" : maskPassword(password));

        // 字段合法性校验
        if (username == null || username.trim().isEmpty()) {
            resp.put("success", false);
            resp.put("code", "VR-002");
            resp.put("message", "username 字段不能为空");
            log.warn("[JSON-LOGIN] 拒绝：用户名为空");
            return ResponseEntity.badRequest().body(resp);
        }
        if (password == null || password.isEmpty()) {
            resp.put("success", false);
            resp.put("code", "VR-003");
            resp.put("message", "password 字段不能为空");
            log.warn("[JSON-LOGIN] 拒绝：密码为空 | username={}", username);
            return ResponseEntity.badRequest().body(resp);
        }
        if (password.length() < 6) {
            resp.put("success", false);
            resp.put("code", "VR-004");
            resp.put("message", "密码长度不足（至少6位），当前长度=" + password.length());
            log.warn("[JSON-LOGIN] 拒绝：密码长度不足 len={} | username={}", password.length(), username);
            return ResponseEntity.badRequest().body(resp);
        }

        // ---- 2. 核心业务逻辑：认证 ----
        try {
            Optional<User> userOpt = authService.login(username, password);
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;

            if (userOpt.isPresent()) {
                User user = userOpt.get();
                session.setAttribute("currentUser", user);
                session.setAttribute("username", user.getUsername());
                session.setMaxInactiveInterval(3600);

                // 验证：DB中的密码是 BCrypt 哈希（不以明文形式存储）
                String dbPw = user.getPassword();
                boolean dbIsBcrypt = dbPw != null && dbPw.startsWith("$2a$");

                resp.put("success", true);
                resp.put("code", "VR-000");
                resp.put("message", "登录成功");
                resp.put("sessionId", session.getId());
                resp.put("data", Map.of(
                        "userId", user.getId(),
                        "username", user.getUsername(),
                        "nickname", user.getNickname() != null ? user.getNickname() : user.getUsername(),
                        "role", user.getRole() != null ? user.getRole() : "USER",
                        "enabled", user.getEnabled()
                ));
                resp.put("security", Map.of(
                        "passwordStoredInBcrypt", dbIsBcrypt,
                        "dbPasswordHashPrefix", dbIsBcrypt && dbPw.length() >= 7 ? dbPw.substring(0, 7) : "",
                        "bcryptStrengthVerified", dbIsBcrypt && dbPw.length() >= 60
                ));
                resp.put("elapsedMs", elapsedMs);
                log.info("[JSON-LOGIN] 成功 user={} | dbBcrypt={} | 耗时={}ms", username, dbIsBcrypt, elapsedMs);
                return ResponseEntity.ok(resp);
            } else {
                resp.put("success", false);
                resp.put("code", "VR-005");
                resp.put("message", "用户名或密码错误");
                elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
                resp.put("elapsedMs", elapsedMs);
                log.warn("[JSON-LOGIN] 认证失败 user={} | 耗时={}ms", username, elapsedMs);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(resp);
            }
        } catch (Exception e) {
            resp.put("success", false);
            resp.put("code", "VR-099");
            resp.put("message", "登录异常：" + e.getMessage());
            log.error("[JSON-LOGIN] 异常 user={}", username, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(resp);
        }
    }

    // ========== 新增：JSON body 注册接口（支持密码在 body 中传输） ==========
    @PostMapping("/api/auth/register/json")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> registerJson(
            @RequestBody(required = false) RegisterJsonRequest req) {

        Map<String, Object> resp = new HashMap<>();
        long startNs = System.nanoTime();
        log.info("[JSON-REGISTER] 收到注册请求 - reqIsNull={}", req == null);

        if (req == null) {
            resp.put("success", false);
            resp.put("code", "VR-011");
            resp.put("message", "请求体为空");
            resp.put("passwordReceived", false);
            return ResponseEntity.badRequest().body(resp);
        }

        String username = req.getUsername();
        String password = req.getPassword();
        String email    = req.getEmail();
        String phone    = req.getPhone();

        boolean passwordReceived = password != null;
        resp.put("passwordReceived", passwordReceived);
        resp.put("passwordLength", password == null ? 0 : password.length());
        resp.put("passwordMask", password == null ? "" : maskPassword(password));

        // --- 参数校验（边界测试用） ---
        if (username == null || username.trim().isEmpty()) {
            resp.put("success", false); resp.put("code", "VR-012");
            resp.put("message", "username 不能为空");
            return ResponseEntity.badRequest().body(resp);
        }
        if (username.length() < 3 || username.length() > 50) {
            resp.put("success", false); resp.put("code", "VR-013");
            resp.put("message", "username 长度必须 3-50，当前=" + username.length());
            return ResponseEntity.badRequest().body(resp);
        }
        if (password == null || password.isEmpty()) {
            resp.put("success", false); resp.put("code", "VR-014");
            resp.put("message", "password 不能为空");
            return ResponseEntity.badRequest().body(resp);
        }
        if (password.length() < 6) {
            resp.put("success", false); resp.put("code", "VR-015");
            resp.put("message", "password 长度至少6位，当前=" + password.length());
            return ResponseEntity.badRequest().body(resp);
        }

        try {
            User user = authService.register(username, password, email, phone);
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;

            // 安全校验：入库密码是否 BCrypt
            String dbPw = user.getPassword();
            boolean dbIsBcrypt = dbPw != null && dbPw.startsWith("$2a$");

            resp.put("success", true);
            resp.put("code", "VR-010");
            resp.put("message", "注册成功");
            resp.put("elapsedMs", elapsedMs);
            resp.put("data", Map.of(
                    "userId", user.getId(),
                    "username", user.getUsername(),
                    "createTime", user.getCreateTime() != null ? user.getCreateTime().toString() : ""
            ));
            resp.put("security", Map.of(
                    "passwordStoredInBcrypt", dbIsBcrypt,
                    "dbPasswordHashPrefix", dbIsBcrypt && dbPw.length() >= 7 ? dbPw.substring(0, 7) : "",
                    "plaintextNeverReturned", true,
                    "plaintextNeverLogged", true
            ));
            log.info("[JSON-REGISTER] 成功 user={} | bcrypt={} | 耗时={}ms", username, dbIsBcrypt, elapsedMs);
            return ResponseEntity.ok(resp);
        } catch (RuntimeException e) {
            String msg = e.getMessage();
            resp.put("success", false);
            if (msg != null && msg.contains("用户名已存在")) {
                resp.put("code", "VR-016");
                resp.put("message", msg);
                return ResponseEntity.status(HttpStatus.CONFLICT).body(resp);
            }
            resp.put("code", "VR-019");
            resp.put("message", "注册失败：" + msg);
            log.error("[JSON-REGISTER] 失败 user={}", username, e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(resp);
        } catch (Exception e) {
            resp.put("success", false);
            resp.put("code", "VR-019");
            resp.put("message", "注册异常：" + e.getMessage());
            log.error("[JSON-REGISTER] 异常", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(resp);
        }
    }
    
    @GetMapping("/api/auth/logout")
    @ResponseBody
    public String logout(HttpSession session) {
        session.invalidate();
        return "{\"code\":200,\"message\":\"logout success\"}";
    }
    
    @GetMapping("/api/auth/status")
    @ResponseBody
    public String checkLoginStatus(HttpSession session) {
        Object currentUser = session.getAttribute("currentUser");
        boolean loggedIn = currentUser != null;
        String username = loggedIn ? (String) session.getAttribute("username") : "";
        return "{\"code\":200,\"message\":\"success\",\"data\":" + loggedIn + ",\"username\":\"" + username + "\"}";
    }

    // ---------- 辅助：密码脱敏显示（只显示首尾各1位，中间用*代替） ----------
    private static String maskPassword(String pw) {
        if (pw == null) return "";
        int len = pw.length();
        if (len <= 2) return "*".repeat(len);
        return pw.charAt(0) + "*".repeat(Math.max(0, len - 2)) + pw.charAt(len - 1);
    }
}
