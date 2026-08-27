package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.servlet.http.HttpSession;

@Controller
public class IndexController {
    @GetMapping({"/", "/index"})
    public String index(HttpSession session, Model model) {
        Object currentUser = session.getAttribute("currentUser");
        if (currentUser != null) {
            model.addAttribute("loggedIn", true);
            model.addAttribute("username", session.getAttribute("username"));
        } else {
            model.addAttribute("loggedIn", false);
        }
        return "index";
    }

}