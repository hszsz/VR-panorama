package com.vrpano.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Map<String, Object>> handleNoResourceFoundException(NoResourceFoundException e, HttpServletRequest request) {
        log.warn("静态资源未找到: {}", e.getMessage());
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", "请求的资源不存在");
        response.put("resourcePath", e.getResourcePath());
        // 始终返回 JSON（前端 fetch 期望 JSON，避免 r.json() 解析 HTML 失败）
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(response);
    }

    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleHttpMessageNotReadable(
            org.springframework.http.converter.HttpMessageNotReadableException e, HttpServletRequest request) {
        // 请求体 JSON 解析失败（@RequestBody 反序列化异常），发生在 Controller 方法进入前，
        // 不会被 Controller 内部 try-catch 接住。若不在此处兜底，会落入 handleException 返回 HTML 错误页，
        // 导致前端 r.json() 报 "Unexpected token '<'"。
        String uri = request.getRequestURI();
        log.error("请求体解析失败 - URI: {}, 客户端: {}, 原因: {}", uri, getClientIp(request), e.getMessage());
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", "请求体格式错误：JSON 解析失败");
        response.put("errorCode", "BAD_REQUEST_BODY");
        response.put("timestamp", LocalDateTime.now().format(FORMATTER));
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }

    @ExceptionHandler(SocketTimeoutException.class)
    public ResponseEntity<Map<String, Object>> handleSocketTimeoutException(SocketTimeoutException e, HttpServletRequest request) {
        log.error("请求超时 - URI: {}, 客户端: {}", request.getRequestURI(), getClientIp(request));
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", "请求超时，请稍后重试");
        response.put("errorCode", "REQUEST_TIMEOUT");
        response.put("timestamp", LocalDateTime.now().format(FORMATTER));
        return ResponseEntity.status(HttpStatus.REQUEST_TIMEOUT).body(response);
    }

    @ExceptionHandler(InterruptedIOException.class)
    public ResponseEntity<Map<String, Object>> handleInterruptedIOException(InterruptedIOException e, HttpServletRequest request) {
        log.error("IO操作被中断 - URI: {}, 客户端: {}, 原因: {}", request.getRequestURI(), getClientIp(request), e.getMessage());
        Map<String, Object> response = new HashMap<>();
        response.put("success", false);
        response.put("message", "连接中断，请检查网络连接");
        response.put("errorCode", "CONNECTION_INTERRUPTED");
        response.put("timestamp", LocalDateTime.now().format(FORMATTER));
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(response);
    }

    @ExceptionHandler(SocketException.class)
    public ResponseEntity<Map<String, Object>> handleSocketException(SocketException e, HttpServletRequest request) {
        String message = e.getMessage();
        log.error("Socket异常 - URI: {}, 客户端: {}, 原因: {}", request.getRequestURI(), getClientIp(request), message);

        Map<String, Object> response = new HashMap<>();
        
        if (message != null && message.contains("中止了一个已建立的连接")) {
            response.put("success", false);
            response.put("message", "连接已断开，可能是客户端异常关闭或网络中断");
            response.put("errorCode", "CONNECTION_ABORTED");
            response.put("timestamp", LocalDateTime.now().format(FORMATTER));
            return ResponseEntity.status(HttpStatus.GONE).body(response);
        }

        response.put("success", false);
        response.put("message", "网络连接异常");
        response.put("errorCode", "NETWORK_ERROR");
        response.put("timestamp", LocalDateTime.now().format(FORMATTER));
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(response);
    }

    @ExceptionHandler(IOException.class)
    public ResponseEntity<Map<String, Object>> handleIOException(IOException e, HttpServletRequest request) {
        String message = e.getMessage();
        log.error("IO异常 - URI: {}, 客户端: {}, 原因: {}", request.getRequestURI(), getClientIp(request), message);

        Map<String, Object> response = new HashMap<>();

        if (message != null && (message.contains("中止") || message.contains("abort") || message.contains("reset"))) {
            response.put("success", false);
            response.put("message", "连接已断开，请重新上传");
            response.put("errorCode", "CONNECTION_ABORTED");
            response.put("timestamp", LocalDateTime.now().format(FORMATTER));
            return ResponseEntity.status(HttpStatus.GONE).body(response);
        }

        response.put("success", false);
        response.put("message", "文件操作失败：" + e.getMessage());
        response.put("errorCode", "FILE_IO_ERROR");
        response.put("timestamp", LocalDateTime.now().format(FORMATTER));
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }

    @ExceptionHandler(RuntimeException.class)
    public Object handleRuntimeException(RuntimeException e, HttpServletRequest request, Model model) {
        log.error("运行时异常: {}", e.getMessage(), e);
        // /api/** 路径返回 JSON，避免前端 fetch 用 r.json() 解析 HTML 报 "Unexpected token '<'"
        if (request.getRequestURI().startsWith("/api/")) {
            Map<String, Object> body = new HashMap<>();
            body.put("success", false);
            body.put("message", e.getMessage() != null ? e.getMessage() : "运行时异常");
            body.put("errorCode", "RUNTIME_ERROR");
            body.put("timestamp", LocalDateTime.now().format(FORMATTER));
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
        }
        model.addAttribute("errorMessage", e.getMessage());
        model.addAttribute("errorCode", "RUNTIME_ERROR");
        model.addAttribute("timestamp", LocalDateTime.now().format(FORMATTER));
        return "error/400";
    }

    @ExceptionHandler(Exception.class)
    public Object handleException(Exception e, HttpServletRequest request, Model model) {
        log.error("系统异常: {}", e.getMessage(), e);
        // /api/** 路径返回 JSON，避免前端 fetch 用 r.json() 解析 HTML 报 "Unexpected token '<'"
        if (request.getRequestURI().startsWith("/api/")) {
            Map<String, Object> body = new HashMap<>();
            body.put("success", false);
            body.put("message", e.getMessage() != null ? e.getMessage() : "系统异常");
            body.put("errorCode", "SYSTEM_ERROR");
            body.put("timestamp", LocalDateTime.now().format(FORMATTER));
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
        }
        model.addAttribute("errorMessage", e.getMessage());
        model.addAttribute("errorCode", "SYSTEM_ERROR");
        model.addAttribute("timestamp", LocalDateTime.now().format(FORMATTER));
        return "error/500";
    }

    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("WL-Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("X-Real-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip;
    }
}
