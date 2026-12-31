package com.polar.hrms.search.controller;

import com.polar.hrms.search.dto.GlobalSearchResponse;
import com.polar.hrms.search.service.GlobalSearchService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GAP-M8-05: header global search over permitted employees and requests.
 */
@RestController
@RequestMapping("/api/v1/search")
public class GlobalSearchController {

    private final GlobalSearchService service;

    public GlobalSearchController(GlobalSearchService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public GlobalSearchResponse search(
            @RequestParam(name = "q", required = false) String query,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return service.search(query, principal);
    }
}
