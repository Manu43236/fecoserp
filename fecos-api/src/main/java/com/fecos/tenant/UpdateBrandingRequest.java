package com.fecos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;

/**
 * Tenant-admin self-service branding edit. Deliberately carries ONLY the company
 * name and the four brand colours — there is no subdomain, domain, tenant id, plan
 * or ownership field, so a caller can never change tenant identity through this
 * payload (any such JSON keys are simply ignored by Jackson). The tenant acted on
 * is always resolved from the authenticated JWT, never from the body.
 */
@Getter
public class UpdateBrandingRequest {

    private static final String HEX = "^#[0-9a-fA-F]{6}$";
    private static final String HEX_MSG = "Colour must be a 6-digit hex like #1E3A8A";

    @NotBlank(message = "Company name is required")
    @Size(max = 80, message = "Company name is too long")
    private String companyName;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String primaryColor;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String darkColor;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String accentColor;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String backgroundColor;
}
