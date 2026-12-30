package com.fecos.tenant;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;

/**
 * Tenant-admin self-service settings edit (PUT /tenant/branding). Carries ONLY the
 * tenant details Super Admin captures at onboarding that a tenant may change about
 * itself — company name, owner, contact phone/email, logo URL and the three brand
 * colours. It deliberately has NO subdomain/domain, tenant id, plan or ownership-flag
 * field, so a caller can never change tenant identity through this payload (any such
 * JSON keys are ignored by Jackson). The tenant acted on is always resolved from the
 * authenticated JWT, never from the body. There is no background colour (fixed neutral).
 *
 * Blank handling (full-resource PUT): company name and owner name are required and are
 * always trimmed-and-set. The optional fields (contactPhone, contactEmail, logoUrl) are
 * cleared when sent blank and updated when sent non-blank — see TenantService.updateBranding.
 */
@Getter
public class UpdateBrandingRequest {

    private static final String HEX = "^#[0-9a-fA-F]{6}$";
    private static final String HEX_MSG = "Colour must be a 6-digit hex like #1E3A8A";

    @NotBlank(message = "Company name is required")
    @Size(max = 80, message = "Company name is too long")
    private String companyName;

    @NotBlank(message = "Owner name is required")
    @Size(max = 120, message = "Owner name is too long")
    private String ownerName;

    // Optional. Blank clears; non-blank must look like a phone number (digits and
    // common separators). Matches the onboarding phone capture, length-bounded.
    @Pattern(regexp = "^$|^[0-9()+\\-\\s]{7,20}$", message = "Enter a valid phone number")
    private String contactPhone;

    // Optional. @Email treats null and blank as valid, so blank clears the field.
    @Email(message = "Enter a valid email")
    @Size(max = 255, message = "Email is too long")
    private String contactEmail;

    // Optional. Blank clears the logo; non-blank must be an http(s) URL within length.
    @Size(max = 512, message = "Logo URL is too long")
    @Pattern(regexp = "^$|^https?://.+", message = "Logo URL must start with http:// or https://")
    private String logoUrl;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String primaryColor;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String darkColor;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String accentColor;
}
