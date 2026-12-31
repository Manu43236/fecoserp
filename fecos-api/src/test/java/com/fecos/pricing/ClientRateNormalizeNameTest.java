package com.fecos.pricing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Pure-logic checks for the import name matcher (no Spring/Mockito). */
class ClientRateNormalizeNameTest {

    @Test
    @DisplayName("strips leading '*', collapses whitespace, trims and lowercases")
    void normalizeName_rules() {
        assertThat(ClientRateService.normalizeName("*XTO ENERGY, INC.")).isEqualTo("xto energy, inc.");
        assertThat(ClientRateService.normalizeName("LOGOS RESOURCES,  LLC")).isEqualTo("logos resources, llc");
        assertThat(ClientRateService.normalizeName("  * *  Acme  ")).isEqualTo("acme");
        assertThat(ClientRateService.normalizeName(null)).isEmpty();
        assertThat(ClientRateService.normalizeName("Biosuite 510")).isEqualTo("biosuite 510");
    }
}
