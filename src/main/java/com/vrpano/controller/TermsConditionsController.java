package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class TermsConditionsController {
    @GetMapping("/terms-conditios")
    public String TermsConditios() {
        return "terms-conditios";
    }

    @GetMapping("/terms-conditios-1")
    public String TermsConditios1() {
        return "terms-conditios-1";
    }

    @GetMapping("/terms-conditios-2")
    public String TermsConditios2() {
        return "terms-conditios-2";
    }

    @GetMapping("/terms-conditios-3")
    public String TermsConditios3() {
        return "terms-conditios-3";
    }

    @GetMapping("/terms-conditions-4")
    public String TermsConditios4() {
        return "terms-conditios-4";
    }

    @GetMapping("/terms-conditios-5")
    public String TermsConditions5() {
        return "terms-conditions5";
    }

    @GetMapping("/terms-conditios-6")
    public String TermsConditios6() {
        return "terms-conditios-6";
    }

    @GetMapping("/terms-conditios-7")
    public String TermsConditios7() {
        return "terms-conditios-7";
    }
}
