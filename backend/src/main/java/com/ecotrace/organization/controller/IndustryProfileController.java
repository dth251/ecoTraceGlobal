package com.ecotrace.organization.controller;

import com.ecotrace.organization.dto.IndustryProfileDtos.IndustryProfileDto;
import com.ecotrace.organization.dto.IndustryProfileDtos.UpdateIndustryProfileRequest;
import com.ecotrace.organization.service.IndustryProfileService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Bước khai báo ngành và định mức trong Onboarding (B1). */
@Tag(name = "Organization, Facilities & Periods")
@RestController
public class IndustryProfileController {

    private final IndustryProfileService service;

    public IndustryProfileController(IndustryProfileService service) {
        this.service = service;
    }

    @GetMapping("/organizations/me/industry-profile")
    public IndustryProfileDto get() {
        return service.get();
    }

    @PutMapping("/organizations/me/industry-profile")
    @PreAuthorize("hasAnyRole('OWNER','EDITOR')")
    public IndustryProfileDto update(@Valid @RequestBody UpdateIndustryProfileRequest req) {
        return service.update(req);
    }
}
