package com.example.booking.controller;

import org.springframework.boot.autoconfigure.web.servlet.error.ErrorViewResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

@Controller
public class ErrorPageController {
    // 공통 오류 페이지 표시
    @GetMapping({"/error/401", "/error/403", "/error/404", "/error/500"})
    public String errorPage() {
        return "forward:/booking-error.html";
    }

    @Bean
    ErrorViewResolver missingPage() {
        return (request, status, model) -> {
            if (status != HttpStatus.NOT_FOUND || !"GET".equals(request.getMethod())) {
                return null;
            }
            ModelAndView view = new ModelAndView("redirect:/error/404");
            view.setStatus(HttpStatus.FOUND);
            return view;
        };
    }
}
