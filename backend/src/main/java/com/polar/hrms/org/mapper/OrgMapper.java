package com.polar.hrms.org.mapper;

import com.polar.hrms.org.dto.BranchResponse;
import com.polar.hrms.org.dto.DepartmentResponse;
import com.polar.hrms.org.dto.DesignationResponse;
import com.polar.hrms.org.dto.EmploymentTypeResponse;
import com.polar.hrms.org.dto.OrganizationProfileResponse;
import com.polar.hrms.org.dto.WorkLocationResponse;
import com.polar.hrms.org.entity.Branch;
import com.polar.hrms.org.entity.Department;
import com.polar.hrms.org.entity.Designation;
import com.polar.hrms.org.entity.EmploymentType;
import com.polar.hrms.org.entity.OrganizationProfile;
import com.polar.hrms.org.entity.WorkLocation;

public final class OrgMapper {

    private OrgMapper() {
    }

    public static OrganizationProfileResponse toResponse(OrganizationProfile profile) {
        return new OrganizationProfileResponse(
                profile.getOrganizationProfileId(),
                profile.getTenantId(),
                profile.getLegalName(),
                profile.getLogoUrl(),
                profile.getWebsite(),
                profile.getBusinessEmail(),
                profile.getContactNumber(),
                profile.getAddressLine1(),
                profile.getAddressLine2(),
                profile.getCity(),
                profile.getState(),
                profile.getPinCode(),
                profile.getCountry(),
                profile.getCountryId(),
                profile.getStateId(),
                profile.getCityId(),
                profile.getCurrency(),
                profile.getTimezone(),
                profile.getDateFormat(),
                profile.getWeekStart(),
                profile.getFinancialYearStartMonth(),
                profile.getDefaultWorkingDays(),
                profile.getEmployeeCodePrefix(),
                profile.getCreatedAt(),
                profile.getUpdatedAt());
    }

    public static DepartmentResponse toResponse(Department department, String parentDepartmentName) {
        return new DepartmentResponse(
                department.getDepartmentId(),
                department.getDepartmentCode(),
                department.getDepartmentName(),
                department.getParentDepartmentId(),
                parentDepartmentName,
                department.getDescription(),
                department.isActive(),
                department.getCreatedAt(),
                department.getUpdatedAt());
    }

    public static DesignationResponse toResponse(Designation designation) {
        return new DesignationResponse(
                designation.getDesignationId(),
                designation.getDesignationCode(),
                designation.getDesignationName(),
                designation.getDescription(),
                designation.isActive(),
                designation.getCreatedAt(),
                designation.getUpdatedAt());
    }

    public static BranchResponse toResponse(Branch branch) {
        return new BranchResponse(
                branch.getBranchId(),
                branch.getBranchCode(),
                branch.getBranchName(),
                branch.getAddressLine1(),
                branch.getAddressLine2(),
                branch.getCity(),
                branch.getState(),
                branch.getPinCode(),
                branch.getCountry(),
                branch.getTimezone(),
                branch.getCountryId(),
                branch.getStateId(),
                branch.getCityId(),
                branch.getEstablishmentTypeId(),
                branch.getWorkingConditions(),
                branch.getExemptionFlags(),
                branch.isActive(),
                branch.getCreatedAt(),
                branch.getUpdatedAt());
    }

    public static WorkLocationResponse toResponse(WorkLocation workLocation, String branchName) {
        return new WorkLocationResponse(
                workLocation.getWorkLocationId(),
                workLocation.getBranchId(),
                branchName,
                workLocation.getWorkLocationCode(),
                workLocation.getWorkLocationName(),
                workLocation.getAddressLine1(),
                workLocation.getAddressLine2(),
                workLocation.getCity(),
                workLocation.getState(),
                workLocation.getPinCode(),
                workLocation.getCountryId(),
                workLocation.getStateId(),
                workLocation.getCityId(),
                workLocation.getIpAllowlist(),
                workLocation.isActive(),
                workLocation.getCreatedAt(),
                workLocation.getUpdatedAt());
    }

    public static EmploymentTypeResponse toResponse(EmploymentType employmentType) {
        return new EmploymentTypeResponse(
                employmentType.getEmploymentTypeId(),
                employmentType.getEmploymentTypeCode(),
                employmentType.getEmploymentTypeName(),
                employmentType.getDescription(),
                employmentType.getProbationPeriodMonths(),
                employmentType.isAutoConfirmEnabled(),
                employmentType.isActive(),
                employmentType.getCreatedAt(),
                employmentType.getUpdatedAt());
    }
}
