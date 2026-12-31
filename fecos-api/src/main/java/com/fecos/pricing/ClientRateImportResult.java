package com.fecos.pricing;

import java.math.BigDecimal;
import java.util.List;

/**
 * Report for an Excel import — used for both the dry-run preview and the committed result.
 * On preview, created/updated are 0 and each row's status says what WOULD happen with the
 * chosen resolution. Nothing is overwritten silently: the caller sees conflicts first.
 */
public record ClientRateImportResult(
        boolean preview,
        int total,
        int created,
        int updated,
        int skipped,
        Summary summary,
        List<Row> rows
) {
    /** Counts by classification, so the UI can show "19 conflicting rates, 480 zero-rate…". */
    public record Summary(
            int newRates,
            int sameRate,
            int conflictingRate,
            int duplicateInFile,
            int zeroRate,
            int blankProduct,
            int unknownClient,
            int unknownProduct,
            int invalidRate
    ) {}

    public record Row(
            int rowNum,
            String clientName,
            String productName,
            BigDecimal rate,
            Status status,
            String message
    ) {}

    public enum Status {
        NEW, SAME_RATE, CONFLICT, DUPLICATE_IN_FILE, ZERO_RATE,
        BLANK_PRODUCT, UNKNOWN_CLIENT, UNKNOWN_PRODUCT, INVALID_RATE,
        CREATED, UPDATED, SKIPPED
    }
}
