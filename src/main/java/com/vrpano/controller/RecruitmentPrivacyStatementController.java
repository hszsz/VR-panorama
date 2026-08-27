package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class RecruitmentPrivacyStatementController {
    @GetMapping("/recruitment-privacy-statement")
    public String RecruitmentPrivacyStatement() {
        return "recruitment-privacy-statement";
    }

        @GetMapping("/recruitment-fraud-alert")
    public String RecruitmentFraudAlert() {
        return "recruitment-fraud-alert";
    }
}
