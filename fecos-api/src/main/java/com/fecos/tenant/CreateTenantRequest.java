package com.fecos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;

@Getter
public class CreateTenantRequest {

    @NotBlank
    private String companyName;

    @NotBlank
    @Pattern(regexp = "^[a-z0-9-]+$", message = "Subdomain must be lowercase alphanumeric with hyphens")
    private String subdomain;

    private String ownerName;
    private String contactPhone;
    private String contactEmail;

    @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Colour must be a 6-digit hex like #1E3A8A")
    private String primaryColor;

    @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Colour must be a 6-digit hex like #1E3A8A")
    private String darkColor;

    @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Colour must be a 6-digit hex like #1E3A8A")
    private String accentColor;

    @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "Colour must be a 6-digit hex like #1E3A8A")
    private String backgroundColor;

    private String plan;

    // Initial ADMIN user credentials
    @NotBlank
    private String adminFullName;

    @NotBlank
    @Pattern(regexp = "^[2-9]\\d{9}$", message = "Enter a valid US 10-digit mobile number")
    private String adminMobileNumber;

    @NotBlank
    @Pattern(regexp = "^\\d{4}$", message = "PIN must be exactly 4 digits")
    private String adminPin;
}
