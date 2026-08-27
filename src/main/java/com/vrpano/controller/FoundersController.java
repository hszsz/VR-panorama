package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class FoundersController {
    @GetMapping("/founders")
    public String Founders() {
        return "founders";
    }

    @GetMapping("/founders-1")
    public String Founders1() {
        return "founders-1";
    }

    @GetMapping("/founders-2")
    public String Founders2() {
        return "founders-2";
    }

    @GetMapping("/founders-3")
    public String Founders3() {
        return "founders-3";
    }

    @GetMapping("/founders-4")
    public String Founders4() {
        return "founders-4";
    }

    @GetMapping("/founders-5")
    public String Founders5() {
        return "founders-5";
    }

    @GetMapping("/founders-6")
    public String Founders6() {
        return "founders-6";
    }

    @GetMapping("/founders-7")
    public String Founders7() {
        return "founders-7";
    }
}
