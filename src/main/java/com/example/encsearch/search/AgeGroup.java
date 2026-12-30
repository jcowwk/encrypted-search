package com.example.encsearch.search;

import java.time.LocalDate;

public enum AgeGroup {
    TEENS(10, 19),
    TWENTIES(20, 29),
    THIRTIES(30, 39),
    FORTIES(40, 49),
    FIFTIES(50, 59),
    SIXTIES(60, 69),
    SEVENTIES(70, 79),
    EIGHTIES(80, 89),
    NINETIES_AND_OVER(90, 150);

    private final int minAge;
    private final int maxAge;

    AgeGroup(int minAge, int maxAge) {
        this.minAge = minAge;
        this.maxAge = maxAge;
    }

    public BirthRange toBirthRange(LocalDate today) {
        return BirthRange.ofAges(minAge, maxAge, today);
    }
}
