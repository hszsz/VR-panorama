package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class DigitalFutureController {
    @GetMapping("/digital-future")
    public String DigitalFuture() {
        return "digital-future";
    }

    @GetMapping("/digital-future-1")
    public String DigitalFuture1() {
        return "digital-future-1";
    }

    @GetMapping("/digital-future-2")
    public String DigitalFuture2() {
        return "digital-future-2";
    }

    @GetMapping("/digital-future-3")
    public String DigitalFuture3() {
        return "digital-future-3";
    }

    @GetMapping("/digital-future-4")
    public String DigitalFuture4() {
        return "digital-future-4";
    }

    @GetMapping("/digital-future-5")
    public String DigitalFuture5() {
        return "digital-future-5";
    }

    @GetMapping("/digital-future-6")
    public String DigitalFuture6() {
        return "digital-future-6";
    }

    @GetMapping("/digital-future-7")
    public String DigitalFuture7() {
        return "digital-future-7";
    }
}
