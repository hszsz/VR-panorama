package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class MultimediaController {
    @GetMapping("/Image")
    public String Image() {
        return "Image";
    }

    @GetMapping("/Video")
    public String Video() {
        return "Video";
    }
}
