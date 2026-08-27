package com.vrpano.controller;

import com.vrpano.model.Portfolio;
import com.vrpano.service.PortfolioService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;

@Controller
@RequiredArgsConstructor
public class PortfolioController {
    
    private final PortfolioService portfolioService;
    
    @GetMapping("/portfolio")
    public String portfolioList(@RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "12") int size,
                                Model model) {
        Page<Portfolio> portfolios = portfolioService.getPublishedPortfolios(page, size);
        model.addAttribute("portfolios", portfolios.getContent());
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", portfolios.getTotalPages());
        return "portfolio";
    }
    
    @GetMapping("/portfolio/{id:[0-9]+}")
    public String portfolioDetail(@PathVariable String id, HttpServletRequest request, Model model) {
        if (request.getRequestURI().endsWith(".html")) {
            return null;
        }
        Long longId = Long.parseLong(id);
        return portfolioService.getPortfolioById(longId)
                .map(portfolio -> {
                    portfolioService.incrementViewCount(longId);
                    model.addAttribute("portfolio", portfolio);
                    return "portfolio-detail";
                })
                .orElse("error/404");
    }
    
    @GetMapping("/api/portfolio")
    @ResponseBody
    public Page<Portfolio> apiPortfolioList(@RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "12") int size) {
        return portfolioService.getPublishedPortfolios(page, size);
    }
    
    @GetMapping("/api/portfolio/{id}")
    @ResponseBody
    public Portfolio apiPortfolioDetail(@PathVariable Long id) {
        return portfolioService.getPortfolioById(id).orElse(null);
    }

    @GetMapping("/portfolio-1")
    public String Portfolio1() {
        return "portfolio-1";
    }

    @GetMapping("/portfolio-2")
    public String Portfolio2() {
        return "portfolio-2";
    }

    @GetMapping("/portfolio-3")
    public String Portfolio3() {
        return "portfolio-3";
    }

    @GetMapping("/portfolio-4")
    public String Portfolio4() {
        return "portfolio-5";
    }

    @GetMapping("/portfolio-5")
    public String Portfolio5() {
        return "portfolio-5";
    }

    @GetMapping("/portfolio-6")
    public String Portfolio6() {
        return "portfolio-6";
    }

    @GetMapping("/portfolio-7")
    public String Portfolio7() {
        return "portfolio-7";
    }

    @GetMapping("/portfolio-8")
    public String Portfolio8() {
        return "portfolio-8";
    }

    @GetMapping("/portfolio-9")
    public String Portfolio9() {
        return "portfolio-9";
    }

    @GetMapping("/portfolio-10")
    public String Portfolio10() {
        return "portfolio-10";
    }

    @GetMapping("/portfolio-11")
    public String Portfolio11() {
        return "portfolio-11";
    }

    @GetMapping("/portfolio-12")
    public String Portfolio12() {
        return "portfolio-12";
    }

    @GetMapping("/portfolio-13")
    public String Portfolio13() {
        return "portfolio-13";
    }

    @GetMapping("/portfolio-14")
    public String Portfolio14() {
        return "portfolio-14";
    }

    @GetMapping("/portfolio-15")
    public String Portfolio15() {
        return "portfolio-15";
    }

    @GetMapping("/portfolio-16")
    public String Portfolio16() {
        return "portfolio-16";
    }

    @GetMapping("/portfolio-17")
    public String Portfolio17() {
        return "portfolio-17";
    }

    @GetMapping("/portfolio-18")
    public String Portfolio18() {
        return "portfolio-18";
    }

    @GetMapping("/portfolio-19")
    public String Portfolio19() {
        return "portfolio-19";
    }

    @GetMapping("/portfolio-20")
    public String Portfolio20() {
        return "portfolio-20";
    }

    @GetMapping("/portfolio-21")
    public String Portfolio21() {
        return "portfolio-21";
    }

    @GetMapping("/portfolio-22")
    public String Portfolio22() {
        return "portfolio-22";
    }

    @GetMapping("/portfolio-23")
    public String Portfolio23() {
        return "portfolio-23";
    }

    @GetMapping("/portfolio-24")
    public String Portfolio24() {
        return "portfolio-24";
    }

    @GetMapping("/portfolio-25")
    public String Portfolio25() {
        return "portfolio-25";
    }

    @GetMapping("/portfolio-26")
    public String Portfolio26() {
        return "portfolio-26";
    }

    @GetMapping("/portfolio-27")
    public String Portfolio27() {
        return "portfolio-27";
    }

    @GetMapping("/portfolio-28")
    public String Portfolio28() {
        return "portfolio-28";
    }

    @GetMapping("/portfolio-29")
    public String Portfolio29() {
        return "portfolio-29";
    }

    @GetMapping("/portfolio-30")
    public String Portfolio30() {
        return "portfolio-30";
    }

    @GetMapping("/portfolio-31")
    public String Portfolio31() {
        return "portfolio-31";
    }

    @GetMapping("/portfolio-32")
    public String Portfolio32() {
        return "portfolio-32";
    }

    @GetMapping("/portfolio-33")
    public String Portfolio33() {
        return "portfolio-33";
    }

    @GetMapping("/portfolio-34")
    public String Portfolio34() {
        return "portfolio-34";
    }
}
