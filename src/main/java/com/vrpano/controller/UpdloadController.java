package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class UpdloadController {
    @GetMapping("/Upload-VR-Image")
    public String Upload(
            @RequestParam(value = "username", required = false) String username,
            @RequestParam(value = "folder", required = false) String folder,
            Model model) {
        model.addAttribute("username", username);
        model.addAttribute("folder", folder);
        return "Upload-VR-Image";
    }

    @GetMapping("/Upload-VR-Video")
    public String Upload2(
            @RequestParam(value = "username", required = false) String username,
            @RequestParam(value = "folder", required = false) String folder,
            Model model) {
        model.addAttribute("username", username);
        model.addAttribute("folder", folder);
        return "Upload-VR-Video";
    }
}
