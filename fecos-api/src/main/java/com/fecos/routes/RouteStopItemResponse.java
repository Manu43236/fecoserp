package com.fecos.routes;

import java.math.BigDecimal;
import java.util.UUID;

public record RouteStopItemResponse(
        UUID id,
        UUID stopId,
        UUID productId,
        String productName,
        BigDecimal quantity,
        BigDecimal loadedQty,
        BigDecimal actualQtyDelivered,
        String unit,
        String notes,
        BigDecimal ratePerGallon,
        BigDecimal lineTotal,
        String rateSource,
        boolean specialTreat,
        boolean billingLocked
) {
    public static RouteStopItemResponse from(RouteStopItemEntity e, String productName) {
        return new RouteStopItemResponse(
                e.getId(), e.getStopId(), e.getProductId(),
                productName, e.getQuantity(), e.getLoadedQty(), e.getActualQtyDelivered(),
                e.getUnit(), e.getNotes(),
                e.getRatePerGallon(), e.getLineTotal(), e.getRateSource(),
                e.isSpecialTreat(), e.getBillingLockedAt() != null
        );
    }
}
