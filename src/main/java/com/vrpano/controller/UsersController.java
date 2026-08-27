package com.vrpano.controller;

import jakarta.servlet.http.HttpSession;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Slf4j
@Controller
public class UsersController {
    @GetMapping("/Users")
    public String Users(HttpSession session, Model model) {
        Object username = session.getAttribute("username");
        if (username != null) {
            model.addAttribute("username", username);
            log.info("用户已登录 - username: {}", username);
        } else {
            model.addAttribute("username", "用户");
            log.info("用户未登录，使用默认名称");
        }
        return "Users";
    }
}
