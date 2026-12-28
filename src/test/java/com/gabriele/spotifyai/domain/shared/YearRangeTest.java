package com.gabriele.spotifyai.domain.shared;

import org.junit.jupiter.api.Test;

import java.time.Year;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class YearRangeTest {

    @Test
    void rejectsYearsOutsideSupportedCatalogRange() {
        assertThatThrownBy(() -> new YearRange(1899, 1900))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new YearRange(2020, Year.now().getValue() + 1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
