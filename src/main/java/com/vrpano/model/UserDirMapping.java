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
@Table(name = "user_dir_mapping", 
       indexes = {
           @Index(name = "idx_user_dir_user_id", columnList = "user_id"),
           @Index(name = "idx_user_dir_media_type", columnList = "media_type"),
           @Index(name = "idx_user_dir_current_dir", columnList = "current_dir_name"),
           @Index(name = "idx_user_dir_is_renamed", columnList = "is_renamed")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_user_dir_user_media", columnNames = {"user_id", "media_type"})
       })
public class UserDirMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "media_type", nullable = false, length = 10)
    private MediaType mediaType;

    @Column(name = "original_dir_name", nullable = false, length = 100)
    private String originalDirName;

    @Column(name = "current_dir_name", nullable = false, length = 100)
    private String currentDirName;

    @Column(name = "is_renamed", nullable = false)
    private Boolean isRenamed = false;

    @Column(name = "create_time", nullable = false, updatable = false)
    private LocalDateTime createTime;

    @Column(name = "rename_time")
    private LocalDateTime renameTime;

    @PrePersist
    protected void onCreate() {
        createTime = LocalDateTime.now();
    }

    public enum MediaType {
        IMAGE, VIDEO
    }
}