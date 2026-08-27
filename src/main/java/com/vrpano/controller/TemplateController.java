package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class TemplateController {
    @GetMapping("/template-about")
    public String TemplateAbout() {
        return "template-about";
    }

    @GetMapping("/template-explore")
    public String TemplateExplore() {
        return "template-explore";
    }

    @GetMapping("/template-founders")
    public String TemplateFounders() {
        return "template-founders";
    }

    @GetMapping("/template-leadership")
    public String TemplateLeadership() {
        return "template-leadership";
    }

    @GetMapping("/template-sustainability")
    public String TemplateSustainability() {
        return "template-sustainability";
    }
}
