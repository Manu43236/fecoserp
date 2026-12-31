package com.fecos.pricing;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ClientProductRateResponse(
        UUID id,
        UUID clientId,
        String clientName,
        UUID productId,
        String productName,
        BigDecimal ratePerGallon,
        Instant updatedAt
) {
    public static ClientProductRateResponse from(
            ClientProductRateEntity e, String clientName, String productName) {
        return new ClientProductRateResponse(
                e.getId(), e.getClientId(), clientName,
                e.getProductId(), productName, e.getRatePerGallon(), e.getUpdatedAt());
    }
}
