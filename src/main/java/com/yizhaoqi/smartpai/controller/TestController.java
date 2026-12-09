package com.yizhaoqi.smartpai.controller;




import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/test")
public class TestController {
    @Value("${DEMO_HELLO:未配置}")
    private String demoHello;

    @GetMapping("/hello")
    public ResponseEntity<?> hello(){
        return ResponseEntity.ok(Map.of("code", 200, "message", demoHello));
    }

}
