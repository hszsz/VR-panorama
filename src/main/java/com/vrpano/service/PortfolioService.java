package com.vrpano.service;

import com.vrpano.model.Portfolio;
import com.vrpano.repository.PortfolioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PortfolioService {
    
    private final PortfolioRepository portfolioRepository;
    
    public Page<Portfolio> getPublishedPortfolios(int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createTime"));
        return portfolioRepository.findByPublishedTrueOrderByCreateTimeDesc(pageRequest);
    }
    
    public List<Portfolio> getPortfoliosByCategory(String category) {
        return portfolioRepository.findByCategoryAndPublishedTrue(category);
    }
    
    public Optional<Portfolio> getPortfolioById(Long id) {
        return portfolioRepository.findByIdAndPublishedTrue(id);
    }
    
    public Page<Portfolio> searchPortfolios(String keyword, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createTime"));
        return portfolioRepository.findByTitleContainingIgnoreCaseAndPublishedTrue(keyword, pageRequest);
    }
    
    public List<Portfolio> getUserPortfoliosByCategory(Long userId, String category) {
        return portfolioRepository.findByUserIdAndCategoryAndPublishedTrue(userId, category);
    }
    
    public List<Portfolio> getUserAllPortfolios(Long userId) {
        return portfolioRepository.findByUserIdAndPublishedTrue(userId);
    }
    
    public long countUserPortfoliosByCategory(Long userId, String category) {
        return portfolioRepository.countByUserIdAndCategoryAndPublishedTrue(userId, category);
    }
    
    public long countUserAllPortfolios(Long userId) {
        return portfolioRepository.countByUserIdAndPublishedTrue(userId);
    }
    
    @Transactional
    public Portfolio savePortfolio(Portfolio portfolio) {
        return portfolioRepository.save(portfolio);
    }
    
    @Transactional
    public void incrementViewCount(Long id) {
        portfolioRepository.findById(id).ifPresent(portfolio -> {
            portfolio.setViewCount(portfolio.getViewCount() + 1);
            portfolioRepository.save(portfolio);
        });
    }
}
