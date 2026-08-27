package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PanoController {
    @GetMapping("/Pano")
    public String Pano() {
        return "Pano";
    }
}
