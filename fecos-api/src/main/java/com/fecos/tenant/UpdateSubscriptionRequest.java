package com.fecos.tenant;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Getter;

import java.time.LocalDate;

/**
 * Super-Admin-only subscription change. Drives enable-trial, enable-subscription, extend
 * (a later endDate) and disable/reactivate (the {@code disabled} flag) through one endpoint —
 * the derived status handles the rest. Deliberately carries NO tenant-identity or branding
 * fields, and there is no tenant-facing counterpart, so tenant users can never change it.
 */
@Getter
public class UpdateSubscriptionRequest {

    /** "TRIAL", "SUBSCRIPTION", or null/blank to clear the subscription entirely. */
    private String type;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;

    private boolean disabled;
}
