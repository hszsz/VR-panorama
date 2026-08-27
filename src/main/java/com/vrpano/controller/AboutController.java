package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;



@Controller
public class AboutController {

    @GetMapping("/about")
    public String About() {
        return "about";
    }

    @GetMapping("/about-1")
    public String About1() {
        return "about-1";
    }

    @GetMapping("/about-2")
    public String About2() {
        return "about-2";
    }

    @GetMapping("/about-3")
    public String About3() {
        return "about-3";
    }

    @GetMapping("/about-4")
    public String About4() {
        return "about-4";
    }

    @GetMapping("/about-5")
    public String About5() {
        return "about-5";
    }

    @GetMapping("/about-6")
    public String About6() {
        return "about-6";
    }

    @GetMapping("/about-7")
    public String About7() {
        return "about-7";
        
    }
}
