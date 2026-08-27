package com.vrpano.repository;

import com.vrpano.model.UserDirMapping;
import com.vrpano.model.UserDirMapping.MediaType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface UserDirMappingRepository extends JpaRepository<UserDirMapping, Long> {

    Optional<UserDirMapping> findByUserIdAndMediaType(Long userId, MediaType mediaType);

    boolean existsByUserIdAndMediaType(Long userId, MediaType mediaType);

    boolean existsByUserIdAndMediaTypeAndIsRenamedTrue(Long userId, MediaType mediaType);
}