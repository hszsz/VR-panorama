package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;



@Controller
public class CareersController {
    @GetMapping("/careers")
    public String Careers() {
        return "careers";
    }

    @GetMapping("/careers-1")
    public String Careers1() {
        return "careers-1";
    }

    @GetMapping("/careers-2")
    public String Careers2() {
        return "careers-2";
    }

    @GetMapping("/careers-3")
    public String Careers3() {
        return "careers-3";
    }

    @GetMapping("/careers-4")
    public String Careers4() {
        return "careers-4";
    }

    @GetMapping("/careers-5")
    public String Careers5() {
        return "careers-5";
    }

    @GetMapping("/careers-6")
    public String Careers6() {
        return "careers-6";
    }

    @GetMapping("/careers-7")
    public String Careers7() {
        return "careers-7";
    }
}
