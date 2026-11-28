package com.fecos.dashboard;

import java.util.UUID;

public record ClientHealthResponse(
        UUID   id,
        String name,
        boolean isActive,
        long tankCritical,
        long tankWarning,
        long tankHealthy,
        long labPending
) {}
