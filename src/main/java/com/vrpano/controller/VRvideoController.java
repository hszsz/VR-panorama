package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class VRvideoController {
    @GetMapping("/VRvideo")
    public String VRvideo() {
        return "VRvideo";
    }
}

