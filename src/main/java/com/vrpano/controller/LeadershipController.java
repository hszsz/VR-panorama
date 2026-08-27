package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class LeadershipController {
    @GetMapping("/leadership")
    public String Leadership() {
        return "leadership";
    }

    @GetMapping("/leadership-1")
    public String Leadership1() {
        return "leadership-1";
    }

    @GetMapping("/leadership-2")
    public String Leadership2() {
        return "leadership-2";
    }

    @GetMapping("/leadership-3")
    public String Leadership3() {
        return "leadership-3";
    }

    @GetMapping("/leadership-4")
    public String Leadership4() {
        return "leadership-4";
    }

    @GetMapping("/leadership-5")
    public String Leadership5() {
        return "leadership-5";
    }

    @GetMapping("/leadership-6")
    public String Leadership6() {
        return "leadership-6";
    }

    @GetMapping("/leadership-7")
    public String LLeadership7() {
        return "leadership-7";
    }
}
