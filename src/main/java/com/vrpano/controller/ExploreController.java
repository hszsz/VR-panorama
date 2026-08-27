package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ExploreController {
    @GetMapping("/explore")
    public String Explore() {
        return "explore";
    }

    @GetMapping("/explore-1")
    public String Explore1() {
        return "explore-1";
    }

    @GetMapping("/explore-2")
    public String Explore2() {
        return "explore-2";
    }

    @GetMapping("/explore-3")
    public String Explore3() {
        return "explore-3";
    }

    @GetMapping("/explore-4")
    public String Explore4() {
        return "explore-4";
    }

    @GetMapping("/explore-5")
    public String Explore5() {
        return "explore-5";
    }

    @GetMapping("/explore-6")
    public String Explore6() {
        return "explore-6";
    }

    @GetMapping("/explorer")
    public String Explorer() {
        return "explorer";
    }
}
