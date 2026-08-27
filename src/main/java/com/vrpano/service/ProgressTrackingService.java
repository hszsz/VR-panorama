package com.vrpano.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
public class ProgressTrackingService {

    private static final long MIN_ESTIMATED_MS = 1000L;
    private static final long MAX_ESTIMATED_MS = 3600000L;
    private static final double SMOOTHING_FACTOR = 0.3;

    private final Map<String, ProgressInfo> progressMap = new ConcurrentHashMap<>();
    private final Map<String, CopyOnWriteArrayList<SseEmitter>> emitterMap = new ConcurrentHashMap<>();
    private final Map<String, AtomicBoolean> cleanupScheduledMap = new ConcurrentHashMap<>();

    public static class ProgressInfo {
        private String taskId;
        private int progress;
        private String status;
        private String message;
        private long startTime;
        private long estimatedTimeRemaining;
        private long lastSmoothedEstimate;
        private int lastProgress;
        private long lastUpdateTime;
        private Map<String, Object> result;

        public ProgressInfo(String taskId) {
            this.taskId = taskId;
            this.progress = 0;
            this.status = "running";
            this.message = "";
            this.startTime = System.currentTimeMillis();
            this.estimatedTimeRemaining = 0;
            this.lastSmoothedEstimate = 0;
            this.lastProgress = 0;
            this.lastUpdateTime = System.currentTimeMillis();
            this.result = null;
        }

        public String getTaskId() {
            return taskId;
        }

        public int getProgress() {
            return progress;
        }

        public String getStatus() {
            return status;
        }

        public String getMessage() {
            return message;
        }

        public long getStartTime() {
            return startTime;
        }

        public long getEstimatedTimeRemaining() {
            return estimatedTimeRemaining;
        }

        public Map<String, Object> getResult() {
            return result;
        }

        public void update(int newProgress, String message) {
            int clampedProgress = Math.min(100, Math.max(0, newProgress));
            long now = System.currentTimeMillis();
            long elapsed = now - startTime;

            this.message = message;

            if (clampedProgress >= 100) {
                this.progress = 100;
                this.status = "completed";
                this.estimatedTimeRemaining = 0;
                this.lastSmoothedEstimate = 0;
            } else if (clampedProgress > 0 && clampedProgress > this.lastProgress) {
                long rawEstimate = (elapsed * (100L - clampedProgress)) / clampedProgress;

                rawEstimate = Math.max(MIN_ESTIMATED_MS, Math.min(MAX_ESTIMATED_MS, rawEstimate));

                if (this.lastSmoothedEstimate > 0) {
                    long smoothed = (long) (this.lastSmoothedEstimate * (1 - SMOOTHING_FACTOR) 
                                           + rawEstimate * SMOOTHING_FACTOR);
                    
                    long maxChange = (long) (this.lastSmoothedEstimate * 0.5);
                    if (Math.abs(smoothed - this.lastSmoothedEstimate) > maxChange) {
                        if (smoothed > this.lastSmoothedEstimate) {
                            smoothed = this.lastSmoothedEstimate + maxChange;
                        } else {
                            smoothed = Math.max(0, this.lastSmoothedEstimate - maxChange);
                        }
                    }
                    this.lastSmoothedEstimate = smoothed;
                } else {
                    this.lastSmoothedEstimate = rawEstimate;
                }

                long timeSinceLastUpdate = now - this.lastUpdateTime;
                long adjustedEstimate = Math.max(0, this.lastSmoothedEstimate - timeSinceLastUpdate);
                
                this.estimatedTimeRemaining = adjustedEstimate;
                this.progress = clampedProgress;
                this.lastProgress = clampedProgress;
                this.lastUpdateTime = now;
            } else {
                long timeSinceLastUpdate = now - this.lastUpdateTime;
                if (this.lastSmoothedEstimate > 0) {
                    long adjustedEstimate = Math.max(0, this.lastSmoothedEstimate - timeSinceLastUpdate);
                    this.estimatedTimeRemaining = adjustedEstimate;
                }
                this.progress = clampedProgress;
                this.lastUpdateTime = now;
            }
        }

        public void fail(String message) {
            this.status = "failed";
            this.message = message;
            this.estimatedTimeRemaining = 0;
        }

        public void setResult(Map<String, Object> result) {
            this.result = result;
        }
    }

    public String createTask(String taskType) {
        String taskId = taskType + "_" + System.currentTimeMillis() + "_" + System.nanoTime();
        progressMap.put(taskId, new ProgressInfo(taskId));
        emitterMap.put(taskId, new CopyOnWriteArrayList<>());
        cleanupScheduledMap.put(taskId, new AtomicBoolean(false));
        log.info("创建进度任务 - taskId: {}, type: {}", taskId, taskType);
        return taskId;
    }

    public void updateProgress(String taskId, int progress, String message) {
        ProgressInfo info = progressMap.get(taskId);
        if (info != null) {
            info.update(progress, message);
            log.debug("更新进度 - taskId: {}, progress: {}, status: {}, message: {}", 
                    taskId, progress, info.getStatus(), message);
            notifyListeners(taskId);
        } else {
            log.warn("更新进度失败 - 任务不存在: {}", taskId);
        }
    }

    public void markFailed(String taskId, String message) {
        ProgressInfo info = progressMap.get(taskId);
        if (info != null) {
            info.fail(message);
            log.info("标记任务失败 - taskId: {}, message: {}", taskId, message);
            notifyListeners(taskId);
        } else {
            log.warn("标记任务失败失败 - 任务不存在: {}", taskId);
        }
    }

    public void markCompleted(String taskId) {
        ProgressInfo info = progressMap.get(taskId);
        if (info != null) {
            info.update(100, "完成");
            log.info("标记任务完成 - taskId: {}", taskId);
            notifyListeners(taskId);
        } else {
            log.warn("标记任务完成失败 - 任务不存在: {}", taskId);
        }
    }

    public void setTaskResult(String taskId, Map<String, Object> result) {
        ProgressInfo info = progressMap.get(taskId);
        if (info != null) {
            info.setResult(result);
            log.info("设置任务结果 - taskId: {}", taskId);
        }
    }

    public ProgressInfo getProgress(String taskId) {
        ProgressInfo info = progressMap.get(taskId);
        if (info == null) {
            log.debug("查询进度 - 任务不存在: {}", taskId);
        }
        return info;
    }

    public SseEmitter subscribe(String taskId) {
        SseEmitter emitter = new SseEmitter(300000L);
        CopyOnWriteArrayList<SseEmitter> emitters = emitterMap.get(taskId);
        if (emitters != null) {
            emitters.add(emitter);

            emitter.onCompletion(() -> {
                emitters.remove(emitter);
                log.debug("SSE连接完成 - taskId: {}", taskId);
            });

            emitter.onTimeout(() -> {
                emitters.remove(emitter);
                log.debug("SSE连接超时 - taskId: {}", taskId);
            });

            emitter.onError(e -> {
                emitters.remove(emitter);
                log.warn("SSE连接错误 - taskId: {}", taskId, e);
            });

            ProgressInfo currentProgress = progressMap.get(taskId);
            if (currentProgress != null) {
                try {
                    emitter.send(SseEmitter.event()
                            .name("progress")
                            .data(currentProgress));
                } catch (IOException e) {
                    emitters.remove(emitter);
                    log.warn("发送SSE初始进度失败 - taskId: {}", taskId, e);
                }
            }
        }
        log.info("订阅进度SSE - taskId: {}", taskId);
        return emitter;
    }

    private void notifyListeners(String taskId) {
        ProgressInfo info = progressMap.get(taskId);
        CopyOnWriteArrayList<SseEmitter> emitters = emitterMap.get(taskId);

        if (info == null || emitters == null) {
            return;
        }

        // 发送SSE通知
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("progress")
                        .data(info));
            } catch (IOException e) {
                emitters.remove(emitter);
                log.debug("发送SSE通知失败 - taskId: {}", taskId);
            }
        }

        // 检查是否需要调度清理任务
        if ("completed".equals(info.status) || "failed".equals(info.status)) {
            AtomicBoolean cleanupScheduled = cleanupScheduledMap.get(taskId);
            if (cleanupScheduled != null && cleanupScheduled.compareAndSet(false, true)) {
                log.info("调度任务清理 - taskId: {}, status: {}", taskId, info.getStatus());
                new Thread(() -> {
                    try {
                        Thread.sleep(30000);
                        log.info("执行任务清理 - taskId: {}", taskId);
                        cleanupTask(taskId);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }, "progress-cleanup-" + taskId).start();
            }
        }
    }

    public void cleanupTask(String taskId) {
        progressMap.remove(taskId);
        CopyOnWriteArrayList<SseEmitter> emitters = emitterMap.remove(taskId);
        cleanupScheduledMap.remove(taskId);
        if (emitters != null) {
            for (SseEmitter emitter : emitters) {
                emitter.complete();
            }
        }
        log.info("任务已清理 - taskId: {}", taskId);
    }
}