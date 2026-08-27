package com.vrpano.controller;

import com.vrpano.model.Portfolio;
import com.vrpano.service.PortfolioService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequiredArgsConstructor
@RequestMapping("/vrpano")
public class VRpanoDisplayController {
    
    private final PortfolioService portfolioService;
    
    @GetMapping
    public String vrpanoList(@RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "12") int size,
                             Model model) {
        var portfolios = portfolioService.getPublishedPortfolios(page, size);
        model.addAttribute("portfolios", portfolios.getContent());
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", portfolios.getTotalPages());
        return "VRpano";
    }
    
    @GetMapping("/{id}")
    public String vrpanoDetail(@PathVariable Long id, Model model) {
        return portfolioService.getPortfolioById(id)
                .map(portfolio -> {
                    portfolioService.incrementViewCount(id);
                    model.addAttribute("portfolio", portfolio);
                    return "VRpano-detail";
                })
                .orElse("error/404");
    }
    
    @GetMapping("/image/{id}")
    public String vrpanoImage(@PathVariable Long id, Model model) {
        return portfolioService.getPortfolioById(id)
                .map(portfolio -> {
                    portfolioService.incrementViewCount(id);
                    model.addAttribute("portfolio", portfolio);
                    return "VRpano-中国-图片漫游";
                })
                .orElse("error/404");
    }
    
    @GetMapping("/video/{id}")
    public String vrpanoVideo(@PathVariable Long id, Model model) {
        return portfolioService.getPortfolioById(id)
                .map(portfolio -> {
                    portfolioService.incrementViewCount(id);
                    model.addAttribute("portfolio", portfolio);
                    return "VRpano-中国-视频漫游";
                })
                .orElse("error/404");
    }
}
