package com.polar.hrms.org.controller;

import com.polar.hrms.org.dto.OrgDepthDtos.OrgChartNode;
import com.polar.hrms.org.service.OrgChartService;
import com.polar.hrms.security.AuthenticatedUser;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/org/chart")
public class OrgChartController {

    private final OrgChartService orgChartService;

    public OrgChartController(OrgChartService orgChartService) {
        this.orgChartService = orgChartService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_CHART_READ')")
    public List<OrgChartNode> chart(@RequestParam(required = false) UUID rootEmployeeId,
                                    @AuthenticationPrincipal AuthenticatedUser principal) {
        return orgChartService.chart(rootEmployeeId, principal);
    }
}
