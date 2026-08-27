package com.vrpano.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class DisciplinesController {
    @GetMapping("/disciplines")
    public String Disciplines() {
        return "disciplines";
    }

    @GetMapping("/disciplines-1")
    public String Disciplines1() {
        return "disciplines-1";
    }

    @GetMapping("/disciplines-2")
    public String Disciplines2() {
        return "disciplines-2";
    }

    @GetMapping("/disciplines-3")
    public String Disciplines3() {
        return "disciplines-3";
    }

    @GetMapping("/disciplines-4")
    public String Disciplines4() {
        return "disciplines-4";
    }

    @GetMapping("/disciplines-5")
    public String Disciplines5() {
        return "disciplines-5";
    }

    @GetMapping("/disciplines-6")
    public String Disciplines6() {
        return "disciplines-6";
    }

    @GetMapping("/disciplines-7")
    public String Disciplines7() {
        return "disciplines-7";
    }
}
