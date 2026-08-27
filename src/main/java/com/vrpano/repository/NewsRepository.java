package com.vrpano.repository;

import com.vrpano.model.News;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NewsRepository extends JpaRepository<News, Long> {
    
    Page<News> findByPublishedTrueOrderByPublishTimeDesc(Pageable pageable);
    
    List<News> findByCategoryAndPublishedTrue(String category);
    
    Optional<News> findByIdAndPublishedTrue(Long id);
    
    Page<News> findByTitleContainingIgnoreCaseAndPublishedTrue(String keyword, Pageable pageable);
}
