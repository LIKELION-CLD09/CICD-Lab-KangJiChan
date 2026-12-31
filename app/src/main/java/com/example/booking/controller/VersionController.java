package com.example.booking.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class VersionController {

    @Value("${app.version:v1}")
    private String appVersion;

    @Value("${app.color:blue}")
    private String appColor;

    @GetMapping("/api/version")
    public Map<String, Object> version() {
        String hostname = "unknown";
        try {
            hostname = InetAddress.getLocalHost().getHostName();
        } catch (Exception ignored) {
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("version", appVersion);
        response.put("color", appColor);
        response.put("message", "나는 문어~ 꿈을 꾸는 문어~ 꿈속에서는 무엇이든지 될 수 있어~~");
        response.put("message2", "높은 산에 올라 가면~");
        response.put("hostname", hostname);
        response.put("timestamp", LocalDateTime.now().toString());
        return response;
    }
}