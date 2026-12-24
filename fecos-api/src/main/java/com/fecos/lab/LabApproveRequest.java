package com.fecos.lab;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class LabApproveRequest {
    private boolean requiresTreatmentChange;
    private String approvalNotes;

    /** How to apply the change when requiresTreatmentChange is true. */
    public enum ApplyMode { IN_PLACE, NEW_PROGRAM }

    /** Defaults to NEW_PROGRAM (legacy behaviour) when null. */
    private ApplyMode applyMode;

    /** Recommended product/rate override; falls back to the stored lab result recommendation. */
    private java.util.UUID recProductId;
    private java.math.BigDecimal recRate;
}
