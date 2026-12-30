package com.example.encsearch.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class AgeGroupTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 31);

    @Test
    void 백세_이상도_90대_이상에_포함한다() {
        BirthRange ninetiesAndOver = AgeGroup.NINETIES_AND_OVER.toBirthRange(TODAY);

        assertThat(ninetiesAndOver.contains(TODAY.minusYears(90))).isTrue();
        assertThat(ninetiesAndOver.contains(TODAY.minusYears(100))).isTrue();
        assertThat(ninetiesAndOver.contains(TODAY.minusYears(110))).isTrue();
        assertThat(ninetiesAndOver.contains(TODAY.minusYears(90).plusDays(1))).isFalse();
    }

    @Test
    void 연령대_사이에_빈_날짜나_겹치는_날짜가_없다() {
        AgeGroup[] groups = AgeGroup.values();
        for (int i = 1; i < groups.length; i++) {
            BirthRange younger = groups[i - 1].toBirthRange(TODAY);
            BirthRange older = groups[i].toBirthRange(TODAY);
            assertThat(older.to().plusDays(1)).isEqualTo(younger.from());
        }
    }
}
