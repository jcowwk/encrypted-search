package com.example.encsearch.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class BirthRangeTest {

    private final BirthRange thirties = BirthRange.ofAges(30, 39, LocalDate.of(2026, 12, 31));

    @Test
    void 오늘_서른이_된_사람은_포함하고_내일_되는_사람은_뺀다() {
        assertThat(thirties.contains(LocalDate.of(1996, 12, 31))).isTrue();
        assertThat(thirties.contains(LocalDate.of(1997, 1, 1))).isFalse();
    }

    @Test
    void 오늘_마흔이_된_사람은_빼고_내일_되는_사람은_포함한다() {
        assertThat(thirties.contains(LocalDate.of(1986, 12, 31))).isFalse();
        assertThat(thirties.contains(LocalDate.of(1987, 1, 1))).isTrue();
    }
}
