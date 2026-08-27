package com.vrpano.service;

import com.vrpano.model.News;
import com.vrpano.repository.NewsRepository;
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
public class NewsService {
    
    private final NewsRepository newsRepository;
    
    public Page<News> getPublishedNews(int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "publishTime"));
        return newsRepository.findByPublishedTrueOrderByPublishTimeDesc(pageRequest);
    }
    
    public List<News> getNewsByCategory(String category) {
        return newsRepository.findByCategoryAndPublishedTrue(category);
    }
    
    public Optional<News> getNewsById(Long id) {
        return newsRepository.findByIdAndPublishedTrue(id);
    }
    
    public Page<News> searchNews(String keyword, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "publishTime"));
        return newsRepository.findByTitleContainingIgnoreCaseAndPublishedTrue(keyword, pageRequest);
    }
    
    @Transactional
    public News saveNews(News news) {
        return newsRepository.save(news);
    }
    
    @Transactional
    public void incrementViewCount(Long id) {
        newsRepository.findById(id).ifPresent(news -> {
            news.setViewCount(news.getViewCount() + 1);
            newsRepository.save(news);
        });
    }
}
