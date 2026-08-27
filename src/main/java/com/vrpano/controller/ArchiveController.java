package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;



@Controller
public class ArchiveController {
    @GetMapping("/archive-app_article")
    public String Archive() {
        return "archive-app_article";
    }

    @GetMapping("/archive-app_discipline")
    public String Archive2() {
        return "archive-app_discipline";
    }

    @GetMapping("/archive-app_office")
    public String Archive3() {
        return "archive-app_office";
    }

    @GetMapping("/archive-app_project")
    public String Archive4() {
        return "archive-app_project";
    }

    @GetMapping("/archive-app_team_member")
    public String Archive5() {
        return "archive-app_team_member";
    }
}
