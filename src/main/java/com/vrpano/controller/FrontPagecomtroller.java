package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class FrontPagecomtroller {

    @GetMapping("/front-page")
    public String FrontPage() {
        return "front-page";
    }
}
