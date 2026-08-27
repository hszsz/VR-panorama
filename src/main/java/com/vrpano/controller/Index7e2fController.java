package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class Index7e2fController {

    @GetMapping("/index7e2f")
    public String Index7e2f() {
        return "index7e2f";
    }
}
