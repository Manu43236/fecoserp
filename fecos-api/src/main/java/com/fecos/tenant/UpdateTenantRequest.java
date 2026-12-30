package com.fecos.tenant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;

@Getter
public class UpdateTenantRequest {

    private static final String HEX = "^#[0-9a-fA-F]{6}$";
    private static final String HEX_MSG = "Colour must be a 6-digit hex like #1E3A8A";

    @NotBlank
    private String companyName;

    private String ownerName;
    private String contactPhone;
    private String contactEmail;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String primaryColor;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String darkColor;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String accentColor;

    @Pattern(regexp = HEX, message = HEX_MSG)
    private String backgroundColor;

    private String plan;

    @Size(max = 512, message = "Logo URL is too long")
    @Pattern(regexp = "^https?://.+", message = "Logo URL must start with http:// or https://")
    private String logoUrl;
}
