package com.vrpano.repository;

import com.vrpano.model.Portfolio;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PortfolioRepository extends JpaRepository<Portfolio, Long> {
    
    Page<Portfolio> findByPublishedTrueOrderByCreateTimeDesc(Pageable pageable);
    
    List<Portfolio> findByCategoryAndPublishedTrue(String category);
    
    Optional<Portfolio> findByIdAndPublishedTrue(Long id);
    
    Page<Portfolio> findByTitleContainingIgnoreCaseAndPublishedTrue(String keyword, Pageable pageable);
    
    List<Portfolio> findByUserIdAndCategoryAndPublishedTrue(Long userId, String category);
    
    List<Portfolio> findByUserIdAndPublishedTrue(Long userId);
    
    long countByUserIdAndCategoryAndPublishedTrue(Long userId, String category);
    
    long countByUserIdAndPublishedTrue(Long userId);
}
