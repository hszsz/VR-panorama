package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class TransarencyStatemementController {
    @GetMapping("/transarency-statemement")
    public String TransarencyStatemement() {
        return "transarency-statemement";
    }

    @GetMapping("/transarency-statemement-1")
    public String TransarencyStatemement1() {
        return "transarency-statemement-1";
    }

    @GetMapping("/transarency-statemement-2")
    public String TransarencyStatemement2() {
        return "transarency-statemement-2";
    }

    @GetMapping("/transarency-statemement-3")
    public String TransarencyStatemement3() {
        return "transarency-statemement-3";
    }

    @GetMapping("/transarency-statemement-4")
    public String TransarencyStatemement4() {
        return "transarency-statemement-4";
    }

    @GetMapping("/transarency-statemement-5")
    public String TransarencyStatemement5() {
        return "transarency-statemement-5";
    }

    @GetMapping("/transarency-statemement-6")
    public String TransarencyStatemement6() {
        return "transarency-statemement-6";
    }

    @GetMapping("/transarency-statemement-7")
    public String TransarencyStatemement7() {
        return "transarency-statemement-7";
    }
}
