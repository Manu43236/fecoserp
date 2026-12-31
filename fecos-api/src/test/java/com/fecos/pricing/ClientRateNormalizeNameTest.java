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

    @Test
    @DisplayName("looseKey drops punctuation and trailing legal suffixes so variants collapse together")
    void looseKey_dropsSuffixAndPunctuation() {
        // the real straggler: sheet omits the ", LLC" the master carries (and master mis-cases "OIl")
        assertThat(ClientRateService.looseKey("W.B. Rusk Oil & Gas"))
                .isEqualTo(ClientRateService.looseKey("W.B. Rusk OIl & Gas, LLC"))
                .isEqualTo("w b rusk oil gas");
        assertThat(ClientRateService.looseKey("Acme Oil Co., Inc.")).isEqualTo("acme oil");
        // a name that is nothing but a suffix collapses to "" and must never match
        assertThat(ClientRateService.looseKey("LLC")).isEmpty();
        assertThat(ClientRateService.looseKey(null)).isEmpty();
        // "NM"/"OK" style region tags are not suffixes — kept so distinct accounts stay distinct
        assertThat(ClientRateService.looseKey("Energy Works Operating LLC NM")).isEqualTo("energy works operating llc nm");
    }
}
