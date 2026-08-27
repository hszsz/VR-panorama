package com.vrpano.controller;

import com.vrpano.model.News;
import com.vrpano.service.NewsService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequiredArgsConstructor
public class NewsController {
    
    private final NewsService newsService;
    
    @GetMapping("/news")
    public String newsList(@RequestParam(defaultValue = "0") int page,
                          @RequestParam(defaultValue = "10") int size,
                          Model model) {
        Page<News> news = newsService.getPublishedNews(page, size);
        model.addAttribute("newsList", news.getContent());
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", news.getTotalPages());
        return "news";
    }
    
    @GetMapping("/news/{id:[0-9]+}")
    public String newsDetail(@PathVariable Long id, Model model) {
        return newsService.getNewsById(id)
                .map(item -> {
                    newsService.incrementViewCount(id);
                    model.addAttribute("newsItem", item);
                    return "news-detail";
                })
                .orElse("error/404");
    }
    
    @GetMapping("/api/news")
    @ResponseBody
    public Page<News> apiNewsList(@RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "10") int size) {
        return newsService.getPublishedNews(page, size);
    }
    
    @GetMapping("/api/news/{id}")
    @ResponseBody
    public News apiNewsDetail(@PathVariable Long id) {
        return newsService.getNewsById(id).orElse(null);
    }

    @GetMapping("/news-1")
    public String News1() {
        return "news-1";
    }

    @GetMapping("/news-2")
    public String News2() {
        return "news-2";
    }

    @GetMapping("/news-3")
    public String News3() {
        return "news-3";
    }

    @GetMapping("/news-4")
    public String News4() {
        return "news-4";
    }

    @GetMapping("/news-5")
    public String News5() {
        return "news-5";
    }

    @GetMapping("/news-6")
    public String News6() {
        return "news-6";
    }

    @GetMapping("/news-7")
    public String News7() {
        return "news-7";
    }
}
