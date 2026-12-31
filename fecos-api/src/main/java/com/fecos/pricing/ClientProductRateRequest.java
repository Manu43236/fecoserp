package com.fecos.pricing;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.UUID;

@Getter
@Setter
public class ClientProductRateRequest {

    @NotNull(message = "Client is required")
    private UUID clientId;

    @NotNull(message = "Product is required")
    private UUID productId;

    @NotNull(message = "Rate is required")
    @DecimalMin(value = "0.0", inclusive = true, message = "Rate cannot be negative")
    private BigDecimal ratePerGallon;
}
