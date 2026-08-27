package com.vrpano.repository;

import com.vrpano.model.UploadLog;
import com.vrpano.model.UploadLog.MediaType;
import com.vrpano.model.UploadLog.UploadStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UploadLogRepository extends JpaRepository<UploadLog, Long> {

    List<UploadLog> findByUserId(Long userId);

    List<UploadLog> findByUserIdAndMediaType(Long userId, MediaType mediaType);

    List<UploadLog> findByUserIdAndMediaTypeAndStatus(Long userId, MediaType mediaType, UploadStatus status);

    List<UploadLog> findByUserIdAndFolderName(Long userId, String folderName);

    List<UploadLog> findByUserIdAndMediaTypeAndFolderName(Long userId, MediaType mediaType, String folderName);

    Optional<UploadLog> findByUserIdAndFolderNameAndFileName(Long userId, String folderName, String fileName);

    boolean existsByUserIdAndMediaTypeAndFolderName(Long userId, MediaType mediaType, String folderName);

    long countByUserIdAndMediaTypeAndFolderName(Long userId, MediaType mediaType, String folderName);

    long countByUserIdAndMediaTypeAndFolderNameAndStatus(Long userId, MediaType mediaType, String folderName, UploadStatus status);

    List<UploadLog> findByUserIdAndUploadTimeBetween(Long userId, LocalDateTime startTime, LocalDateTime endTime);

    void deleteByUserIdAndFolderName(Long userId, String folderName);
}