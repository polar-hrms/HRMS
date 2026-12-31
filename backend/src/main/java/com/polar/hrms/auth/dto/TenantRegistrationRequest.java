package com.polar.hrms.auth.dto;

import com.polar.hrms.tenant.dto.RegistrationRequest;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record TenantRegistrationRequest(
        @NotBlank(message = "Organization name is required")
        @Size(max = 255, message = "Organization name must be at most 255 characters")
        String organizationName,

        @NotBlank(message = "Slug is required")
        @Size(min = 3, max = 60, message = "Slug must be between 3 and 60 characters")
        @Pattern(
                regexp = "^[a-zA-Z0-9]([a-zA-Z0-9-]*[a-zA-Z0-9])?$",
                message = "Slug may contain letters, numbers, and hyphens, and must start and end with a letter or number")
        String slug,

        @NotBlank(message = "Business email is required")
        @Email(message = "Business email must be valid")
        @Size(max = 255, message = "Business email must be at most 255 characters")
        String businessEmail,

        @NotBlank(message = "Contact person is required")
        @Size(max = 150, message = "Contact person must be at most 150 characters")
        String contactPerson,

        @NotBlank(message = "Contact number is required")
        @Size(max = 30, message = "Contact number must be at most 30 characters")
        String contactNumber,

        @NotBlank(message = "Administrator name is required")
        @Size(max = 150, message = "Administrator name must be at most 150 characters")
        String adminFullName,

        @NotBlank(message = "Administrator email is required")
        @Email(message = "Administrator email must be valid")
        @Size(max = 255, message = "Administrator email must be at most 255 characters")
        String adminEmail,

        @NotBlank(message = "Password is required")
        @Size(min = 12, max = 72, message = "Password must be between 12 and 72 characters")
        @Pattern(
                regexp = "^(?=.*[A-Za-z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{12,}$",
                message = "Password must contain at least one letter, one number, and one symbol")
        String adminPassword
) {

    public RegistrationRequest toCommand() {
        return new RegistrationRequest(
                organizationName,
                slug,
                businessEmail,
                contactPerson,
                contactNumber,
                adminFullName,
                adminEmail,
                adminPassword);
    }
}
