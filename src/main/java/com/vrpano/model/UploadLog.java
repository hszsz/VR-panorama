package com.vrpano.model;

import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "upload_log", 
       indexes = {
           @Index(name = "idx_upload_log_user_id", columnList = "user_id"),
           @Index(name = "idx_upload_log_media_type", columnList = "media_type"),
           @Index(name = "idx_upload_log_folder_name", columnList = "folder_name"),
           @Index(name = "idx_upload_log_status", columnList = "status"),
           @Index(name = "idx_upload_log_upload_time", columnList = "upload_time")
       })
public class UploadLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "media_type", nullable = false, length = 10)
    private MediaType mediaType;

    @Column(name = "folder_name", nullable = false, length = 100)
    private String folderName;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "file_size")
    private Long fileSize;

    @Column(name = "file_path", length = 500)
    private String filePath;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private UploadStatus status;

    @Column(name = "upload_time", nullable = false)
    private LocalDateTime uploadTime;

    @Column(name = "complete_time")
    private LocalDateTime completeTime;

    @Column(name = "error_message", length = 500)
    private String errorMessage;

    @Column(name = "retry_count")
    private Integer retryCount = 0;

    @Column(name = "checksum", length = 64)
    private String checksum;

    @PrePersist
    protected void onCreate() {
        if (uploadTime == null) {
            uploadTime = LocalDateTime.now();
        }
    }

    public enum MediaType {
        IMAGE, VIDEO
    }

    public enum UploadStatus {
        PENDING, UPLOADING, COMPLETED, FAILED, CANCELLED
    }
}