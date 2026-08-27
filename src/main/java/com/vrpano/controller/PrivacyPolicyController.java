package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PrivacyPolicyController {
    @GetMapping("/privacy-policy")
    public String PrivacyPolicy() {
        return "privacy-policy";
    }

    @GetMapping("/privacy-policy-1")
    public String PrivacyPolicy1() {
        return "privacy-policy-1";
    }

    @GetMapping("/privacy-policy-2")
    public String PrivacyPolicy2() {
        return "privacy-policy-2";
    }

    @GetMapping("/privacy-policy-3")
    public String PrivacyPolicy3() {
        return "privacy-policy-3";
    }

    @GetMapping("/privacy-policy-4")
    public String PrivacyPolicy4() {
        return "privacy-policy-4";
    }

    @GetMapping("/privacy-policy-5")
    public String PrivacyPolicy5() {
        return "privacy-policy-5";
    }

    @GetMapping("/privacy-policy-6")
    public String PrivacyPolicy6() {
        return "privacy-policy-6";
    }

    @GetMapping("/privacy-policy-7")
    public String PrivacyPolicy7() {
        return "privacy-policy-7";
    }
}
