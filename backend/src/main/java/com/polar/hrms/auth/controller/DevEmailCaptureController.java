package com.polar.hrms.auth.controller;

import com.polar.hrms.auth.service.EmailCaptureService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.util.List;

/**
 * Development/test-only endpoint used by the Playwright login smoke test to
 * retrieve captured email links. It is disabled by default, never enabled in
 * prod, and only answers loopback callers.
 */
@RestController
@Profile("!prod")
@RequestMapping("/api/v1/auth/dev")
public class DevEmailCaptureController {

    private final EmailCaptureService captureService;

    public DevEmailCaptureController(EmailCaptureService captureService) {
        this.captureService = captureService;
    }

    @GetMapping("/email-links")
    public List<EmailCaptureService.CapturedEmail> emailLinks(
            @RequestParam String email,
            HttpServletRequest request) {
        if (!captureService.isEnabled() || !isLoopback(request.getRemoteAddr())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return captureService.find(email);
    }

    private boolean isLoopback(String remoteAddress) {
        if (remoteAddress == null || remoteAddress.isBlank()) {
            return false;
        }
        try {
            return InetAddress.getByName(remoteAddress).isLoopbackAddress();
        } catch (Exception ex) {
            return false;
        }
    }
}
