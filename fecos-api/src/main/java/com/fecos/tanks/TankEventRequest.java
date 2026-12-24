package com.fecos.tanks;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
public class TankEventRequest {

    @NotNull(message = "Event type is required")
    private TankEventType eventType;

    private BigDecimal amountGallons;

    private BigDecimal recRate;

    private BigDecimal levelPct;

    @NotNull(message = "Event timestamp is required")
    private Instant eventAt;

    private String notes;

    // Leftover-chemical disposition — required on REMOVED when the tank still holds chemical.
    private TankDispositionType dispositionType;
    private BigDecimal dispositionQty;
    private UUID dispositionTargetId;   // warehouseId (RETURN) or tankId (TRANSFER)
    private String dispositionReason;   // required for SCRAP
    private Boolean dispositionAck;      // required for CLIENT_HANDOVER
}
