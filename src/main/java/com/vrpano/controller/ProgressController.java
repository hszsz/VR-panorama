package com.vrpano.controller;

import com.vrpano.service.ProgressTrackingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@RestController
@RequestMapping("/api/progress")
public class ProgressController {

    @Autowired
    private ProgressTrackingService progressTrackingService;

    @GetMapping(value = "/subscribe/{taskId}", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter subscribe(@PathVariable String taskId) {
        log.info("SSE订阅请求 - taskId: {}", taskId);
        return progressTrackingService.subscribe(taskId);
    }

    @GetMapping(value = "/{taskId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> getProgress(@PathVariable String taskId) {
        log.debug("查询进度请求 - taskId: {}", taskId);
        ProgressTrackingService.ProgressInfo info = progressTrackingService.getProgress(taskId);
        if (info == null) {
            log.warn("进度查询 - 任务不存在: {}", taskId);
            return ResponseEntity.notFound().build();
        }
        log.debug("进度查询结果 - taskId: {}, progress: {}, status: {}", 
                taskId, info.getProgress(), info.getStatus());
        return ResponseEntity.ok(info);
    }
}