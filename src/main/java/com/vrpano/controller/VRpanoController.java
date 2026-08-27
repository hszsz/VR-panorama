package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class VRpanoController {
    @GetMapping("/VRpano")
    public String VRpano() {
        return "VRpano";
    }

        @GetMapping("/VRpano-中国-图片漫游")
    public String VRpano1() {
        return "VRpano-中国-图片漫游";
    }

        @GetMapping("/VRpano-中国-视频漫游")
    public String VRpano2() {
        return "VRpano-中国-视频漫游";
    }
}
