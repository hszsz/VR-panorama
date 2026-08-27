package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SustainabilityController {
    @GetMapping("/sustainability")
    public String Sustainability() {
        return "sustainability";
    }

    @GetMapping("/sustainability-1")
    public String Sustainability1() {
        return "sustainability-1";
    }

    @GetMapping("/sustainability-2")
    public String Sustainability2() {
        return "sustainability-2";
    }

    @GetMapping("/sustainability-3")
    public String Sustainability3() {
        return "sustainability-3";
    }

    @GetMapping("/sustainability-4")
    public String Sustainability4() {
        return "sustainability-4";
    }

    @GetMapping("/sustainability-5")
    public String Sustainability5() {
        return "sustainability-5";
    }

    @GetMapping("/sustainability-6")
    public String Sustainability6() {
        return "sustainability-6";
    }

    @GetMapping("/sustainability-7")
    public String Sustainability7() {
        return "sustainability-7";
    }
}
