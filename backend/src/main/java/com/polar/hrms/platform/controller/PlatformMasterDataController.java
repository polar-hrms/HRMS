package com.polar.hrms.platform.controller;

import com.polar.hrms.security.PlatformRoles;
import com.polar.hrms.common.dto.PageResponse;
import com.polar.hrms.platform.dto.PlatformMasterDtos.CityRequest;
import com.polar.hrms.platform.dto.PlatformMasterDtos.CityResponse;
import com.polar.hrms.platform.dto.PlatformMasterDtos.CountryRequest;
import com.polar.hrms.platform.dto.PlatformMasterDtos.CountryResponse;
import com.polar.hrms.platform.dto.PlatformMasterDtos.CurrencyResponse;
import com.polar.hrms.platform.dto.PlatformMasterDtos.DateFormatResponse;
import com.polar.hrms.platform.dto.PlatformMasterDtos.LeaveCategoryRequest;
import com.polar.hrms.platform.dto.PlatformMasterDtos.MasterRequest;
import com.polar.hrms.platform.dto.PlatformMasterDtos.MasterResponse;
import com.polar.hrms.platform.dto.PlatformMasterDtos.StateRequest;
import com.polar.hrms.platform.dto.PlatformMasterDtos.StateResponse;
import com.polar.hrms.platform.dto.PlatformMasterDtos.TimezoneResponse;
import com.polar.hrms.platform.service.PlatformMasterDataService;
import com.polar.hrms.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Global master-data endpoints.
 *
 * <p>Writes are restricted to PLATFORM_ADMIN. Reads are shared: the platform
 * console and tenant administrators both consume the same global reference
 * data, so reads additionally accept the tenant permission documented in
 * Phase 11.3. Tenant administrators can never write here.</p>
 */
@RestController
@RequestMapping("/api/v1/platform")
public class PlatformMasterDataController {

    private static final int MAX_PAGE_SIZE = 300;
    private static final String PLATFORM = PlatformRoles.HAS_ANY_PLATFORM_ROLE;

    private final PlatformMasterDataService masterDataService;

    public PlatformMasterDataController(PlatformMasterDataService masterDataService) {
        this.masterDataService = masterDataService;
    }

    // ------------------------------------------------------------------
    // Countries
    // ------------------------------------------------------------------

    @GetMapping("/countries")
    @PreAuthorize(PLATFORM + " or hasAuthority('ORG_PROFILE_READ')")
    public PageResponse<CountryResponse> listCountries(
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        return PageResponse.from(masterDataService.searchCountries(
                q, PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "name"))));
    }

    @PostMapping("/countries")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public CountryResponse createCountry(
            @Valid @RequestBody CountryRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createCountry(request, principal.userId());
    }

    @PutMapping("/countries/{countryId}")
    @PreAuthorize(PLATFORM)
    public CountryResponse updateCountry(
            @PathVariable UUID countryId,
            @Valid @RequestBody CountryRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updateCountry(countryId, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // States and cities
    // ------------------------------------------------------------------

    @GetMapping("/states")
    @PreAuthorize(PLATFORM + " or hasAuthority('ORG_PROFILE_READ')")
    public List<StateResponse> listStates(@RequestParam(required = false) String countryCode) {
        return masterDataService.listStates(countryCode);
    }

    @PostMapping("/states")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public StateResponse createState(
            @Valid @RequestBody StateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createState(request, principal.userId());
    }

    @PutMapping("/states/{stateId}")
    @PreAuthorize(PLATFORM)
    public StateResponse updateState(
            @PathVariable UUID stateId,
            @Valid @RequestBody StateRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updateState(stateId, request, principal.userId());
    }

    @GetMapping("/cities")
    @PreAuthorize(PLATFORM + " or hasAuthority('ORG_PROFILE_READ')")
    public List<CityResponse> listCities(@RequestParam(required = false) UUID stateId) {
        return masterDataService.listCities(stateId);
    }

    @PostMapping("/cities")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public CityResponse createCity(
            @Valid @RequestBody CityRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createCity(request, principal.userId());
    }

    @PutMapping("/cities/{cityId}")
    @PreAuthorize(PLATFORM)
    public CityResponse updateCity(
            @PathVariable UUID cityId,
            @Valid @RequestBody CityRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updateCity(cityId, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Read-only reference lists
    // ------------------------------------------------------------------

    @GetMapping("/currencies")
    @PreAuthorize(PLATFORM + " or hasAuthority('ORG_PROFILE_READ')")
    public List<CurrencyResponse> listCurrencies() {
        return masterDataService.listCurrencies();
    }

    @GetMapping("/timezones")
    @PreAuthorize(PLATFORM + " or hasAuthority('ORG_PROFILE_READ')")
    public List<TimezoneResponse> listTimezones() {
        return masterDataService.listTimezones();
    }

    @GetMapping("/date-formats")
    @PreAuthorize(PLATFORM + " or hasAuthority('ORG_PROFILE_READ')")
    public List<DateFormatResponse> listDateFormats() {
        return masterDataService.listDateFormats();
    }

    // ------------------------------------------------------------------
    // Employment types
    // ------------------------------------------------------------------

    @GetMapping("/employment-types")
    @PreAuthorize(PLATFORM + " or hasAuthority('ORG_EMPLOYMENT_TYPE_READ')")
    public List<MasterResponse> listEmploymentTypes() {
        return masterDataService.listEmploymentTypes();
    }

    @PostMapping("/employment-types")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public MasterResponse createEmploymentType(
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createEmploymentType(request, principal.userId());
    }

    @PutMapping("/employment-types/{id}")
    @PreAuthorize(PLATFORM)
    public MasterResponse updateEmploymentType(
            @PathVariable UUID id,
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updateEmploymentType(id, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Document categories
    // ------------------------------------------------------------------

    @GetMapping("/document-categories")
    @PreAuthorize(PLATFORM + " or hasAuthority('EMPLOYEE_READ')")
    public List<MasterResponse> listDocumentCategories() {
        return masterDataService.listDocumentCategories();
    }

    @PostMapping("/document-categories")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public MasterResponse createDocumentCategory(
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createDocumentCategory(request, principal.userId());
    }

    @PutMapping("/document-categories/{id}")
    @PreAuthorize(PLATFORM)
    public MasterResponse updateDocumentCategory(
            @PathVariable UUID id,
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updateDocumentCategory(id, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Genders
    // ------------------------------------------------------------------

    @GetMapping("/genders")
    @PreAuthorize(PLATFORM + " or hasAuthority('EMPLOYEE_READ')")
    public List<MasterResponse> listGenders() {
        return masterDataService.listGenders();
    }

    @PostMapping("/genders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public MasterResponse createGender(
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createGender(request, principal.userId());
    }

    @PutMapping("/genders/{id}")
    @PreAuthorize(PLATFORM)
    public MasterResponse updateGender(
            @PathVariable UUID id,
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updateGender(id, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Marital statuses
    // ------------------------------------------------------------------

    @GetMapping("/marital-statuses")
    @PreAuthorize(PLATFORM + " or hasAuthority('EMPLOYEE_READ')")
    public List<MasterResponse> listMaritalStatuses() {
        return masterDataService.listMaritalStatuses();
    }

    @PostMapping("/marital-statuses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public MasterResponse createMaritalStatus(
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createMaritalStatus(request, principal.userId());
    }

    @PutMapping("/marital-statuses/{id}")
    @PreAuthorize(PLATFORM)
    public MasterResponse updateMaritalStatus(
            @PathVariable UUID id,
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updateMaritalStatus(id, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Leave categories
    // ------------------------------------------------------------------

    @GetMapping("/leave-categories")
    @PreAuthorize(PLATFORM + " or hasAuthority('LEAVE_POLICY_READ')")
    public List<MasterResponse> listLeaveCategories() {
        return masterDataService.listLeaveCategories();
    }

    @PostMapping("/leave-categories")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public MasterResponse createLeaveCategory(
            @Valid @RequestBody LeaveCategoryRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createLeaveCategory(request, principal.userId());
    }

    @PutMapping("/leave-categories/{id}")
    @PreAuthorize(PLATFORM)
    public MasterResponse updateLeaveCategory(
            @PathVariable UUID id,
            @Valid @RequestBody LeaveCategoryRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updateLeaveCategory(id, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Punch types
    // ------------------------------------------------------------------

    @GetMapping("/punch-types")
    @PreAuthorize(PLATFORM + " or hasAuthority('ATTENDANCE_POLICY_READ')")
    public List<MasterResponse> listPunchTypes() {
        return masterDataService.listPunchTypes();
    }

    @PostMapping("/punch-types")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(PLATFORM)
    public MasterResponse createPunchType(
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.createPunchType(request, principal.userId());
    }

    @PutMapping("/punch-types/{id}")
    @PreAuthorize(PLATFORM)
    public MasterResponse updatePunchType(
            @PathVariable UUID id,
            @Valid @RequestBody MasterRequest request,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return masterDataService.updatePunchType(id, request, principal.userId());
    }

    // ------------------------------------------------------------------
    // Attendance statuses
    // ------------------------------------------------------------------

    @GetMapping("/attendance-statuses")
    @PreAuthorize(PLATFORM + " or hasAuthority('ATTENDANCE_POLICY_READ')")
    public List<MasterResponse> listAttendanceStatuses() {
        return masterDataService.listAttendanceStatuses();
    }
}
