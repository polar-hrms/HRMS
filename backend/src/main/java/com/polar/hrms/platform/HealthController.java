package com.polar.hrms.platform;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class HealthController {

    private final boolean disposable;

    public HealthController(
            @Value("${app.test.disposable:false}") boolean disposable) {
        this.disposable = disposable;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        // The disposable marker proves this process is an isolated test stack.
        // It is only true when the operator starts the backend with
        // DISPOSABLE_STACK=true; the Playwright guard refuses any other stack.
        return Map.of(
                "status", "UP",
                "service", "polar-hrms",
                "disposable", Boolean.toString(disposable)
        );
    }
}
