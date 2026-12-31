package com.polar.hrms.platform.controller;

import com.polar.hrms.platform.service.CodeSetLabelResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Shared code-set labels for frontend presentation. These are non-secret
 * reference data; any authenticated user may read them.
 */
@RestController
@RequestMapping("/api/v1/reference/code-sets")
public class CodeSetController {

    public record CodeLabel(String code, String label) {
    }

    public record CodeSetResponse(String codeSet, List<CodeLabel> codes) {
    }

    private final CodeSetLabelResolver labelResolver;

    public CodeSetController(CodeSetLabelResolver labelResolver) {
        this.labelResolver = labelResolver;
    }

    @GetMapping("/{codeSetCode}")
    public CodeSetResponse get(@PathVariable String codeSetCode) {
        Map<String, String> labels = labelResolver.labels(codeSetCode);
        return new CodeSetResponse(
                codeSetCode.toUpperCase(java.util.Locale.ROOT),
                labels.entrySet().stream()
                        .map(entry -> new CodeLabel(entry.getKey(), entry.getValue()))
                        .toList());
    }
}
