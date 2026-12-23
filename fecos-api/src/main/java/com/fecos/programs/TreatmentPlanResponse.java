package com.fecos.programs;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record TreatmentPlanResponse(
        UUID id,
        String refNumber,
        UUID wellId,
        String wellName,
        String leaseName,
        String clientName,
        UUID accountRepId,
        String accountRepName,
        TreatmentPlanStatus status,
        String notes,
        TreatmentPlanSchedule visitSchedule,
        LocalDate startDate,
        LocalDate endDate,
        Instant startedAt,
        Instant pausedAt,
        Instant resumedAt,
        List<TreatmentPlanLineResponse> lines,
        long lineCount,
        Instant createdAt,
        LabRecommendation labRecommendation   // latest APPROVED lab rec for this well; null if none
) {
    public record LabRecommendation(
            String severity,
            String treatmentType,
            String productName,
            java.math.BigDecimal rate,
            String notes,
            Instant approvedAt
    ) {}

    public static TreatmentPlanResponse from(
            TreatmentPlanEntity p,
            String wellName,
            String leaseName,
            String clientName,
            String accountRepName,
            List<TreatmentPlanLineResponse> lines,
            long lineCount) {
        return from(p, wellName, leaseName, clientName, accountRepName, lines, lineCount, null);
    }

    public static TreatmentPlanResponse from(
            TreatmentPlanEntity p,
            String wellName,
            String leaseName,
            String clientName,
            String accountRepName,
            List<TreatmentPlanLineResponse> lines,
            long lineCount,
            LabRecommendation labRecommendation) {
        return new TreatmentPlanResponse(
                p.getId(),
                p.getRefNumber(),
                p.getWellId(),
                wellName,
                leaseName,
                clientName,
                p.getAccountRepId(),
                accountRepName,
                p.getStatus(),
                p.getNotes(),
                p.getVisitSchedule(),
                p.getStartDate(),
                p.getEndDate(),
                p.getStartedAt(),
                p.getPausedAt(),
                p.getResumedAt(),
                lines,
                lineCount,
                p.getCreatedAt(),
                labRecommendation
        );
    }
}
