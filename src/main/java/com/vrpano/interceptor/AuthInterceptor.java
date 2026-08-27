package com.vrpano.interceptor;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.util.Set;
import java.util.HashSet;

@Slf4j
@Component
public class AuthInterceptor implements HandlerInterceptor {
    
    private static final Set<String> PUBLIC_PAGES = Set.of(
            "/",
            "/index",
            "/index.html",
            "/Login",
            "/Register",
            "/RegisterResult",
            "/MockTest"
    );
    
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String uri = request.getRequestURI();
        String method = request.getMethod();
        
        log.debug("请求拦截 - URI: {}, Method: {}", uri, method);
        
        if (isStaticResource(uri)) {
            return true;
        }
        
        if (isPublicPage(uri)) {
            return true;
        }
        
        if (isAuthApi(uri, method)) {
            return true;
        }
        
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute("currentUser") != null) {
            log.debug("用户已登录，允许访问: {}", uri);
            return true;
        }
        
        log.warn("未登录用户尝试访问受限资源: {}", uri);
        // 对 /api/** 请求返回 401 JSON，避免前端 fetch 跟随 302 重定向拿到 HTML
        // 后用 r.json() 解析失败报"Unexpected token '<'"误导为网络错误
        if (uri.startsWith("/api/")) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(
                "{\"success\":false,\"message\":\"用户未登录或会话已过期\",\"errorCode\":\"UNAUTHORIZED\"}");
            return false;
        }
        // 页面请求仍走重定向（保留用户体验）
        response.sendRedirect("/Login");
        return false;
    }
    
    private boolean isPublicPage(String uri) {
        return PUBLIC_PAGES.contains(uri);
    }
    
    private boolean isStaticResource(String uri) {
        return uri.startsWith("/mu-plugins/") ||
               uri.startsWith("/plugins/") ||
               uri.startsWith("/themes/") ||
               uri.startsWith("/css/") ||
               uri.startsWith("/js/") ||
               uri.startsWith("/uploads/") ||
               uri.startsWith("/VRimage/") ||
               uri.startsWith("/VRvideo/") ||
               uri.startsWith("/VRphoto/") ||
               uri.startsWith("/favicon.ico") ||
               uri.startsWith("/robots.txt");
    }
    
    private boolean isAuthApi(String uri, String method) {
        if ("OPTIONS".equalsIgnoreCase(method)) {
            return true;
        }
        
        return uri.startsWith("/api/auth/login") ||
               uri.startsWith("/api/auth/register") ||
               uri.startsWith("/api/auth/status") ||
               uri.startsWith("/api/progress/") ||
               uri.startsWith("/api/mock/");
    }
}
