package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class CollectionsController {
    @GetMapping("/collections")
    public String Collections() {
        return "collections";
    }

    @GetMapping("/collections-1")
    public String Collections1() {
        return "collections-1";
    }

    @GetMapping("/collections-2")
    public String Collections2() {
        return "collections-2";
    }

    @GetMapping("/collections-3")
    public String Collections3() {
        return "collections-3";
    }

    @GetMapping("/collections-4")
    public String Collections4() {
        return "collections-4";
    }

    @GetMapping("/collections-5")
    public String Collections5() {
        return "collections-5";
    }

    @GetMapping("/collections-6")
    public String Collections6() {
        return "collections-6";
    }

    @GetMapping("/collections-7")
    public String Collections7() {
        return "collections-7";
    }
}
