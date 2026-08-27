package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ContactController {

    @GetMapping("/contact")
    public String Contact() {
        return "contact";
    }

    @GetMapping("/contact-1")
    public String Contact1() {
        return "contact-1";
    }

    @GetMapping("/contact-2")
    public String Contact2() {
        return "contact-2";
    }

    @GetMapping("/contact-3")
    public String Contact3() {
        return "contact-3";
    }

    @GetMapping("/contact-4")
    public String Contact4() {
        return "contact-4";
    }

    @GetMapping("/contact-5")
    public String Contact5() {
        return "contact-5";
    }

    @GetMapping("/contact-6")
    public String Contact6() {
        return "contact-6";
    }

    @GetMapping("/contact-7")
    public String Contact7() {
        return "contact-7";
    }
}
