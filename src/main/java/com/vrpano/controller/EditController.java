package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class EditController {
    @GetMapping("/Edit")
    public String Edit() {
        return "Edit";
    }
}
