package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;


@Controller
public class ViewController {
    @GetMapping("/Check")
    public String Check() {
        return "Check";
    }

    @GetMapping("/View")
    public String View() {
        return "View";
    }

    @GetMapping("/MockTest")
    public String MockTest() {
        return "MockTest";
    }
}
