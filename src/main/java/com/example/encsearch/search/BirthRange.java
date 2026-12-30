package com.example.encsearch.search;

import java.time.LocalDate;
import java.util.List;

public record BirthRange(LocalDate from, LocalDate to) {

    public static BirthRange ofAges(int minAge, int maxAge, LocalDate today) {
        return new BirthRange(today.minusYears(maxAge + 1L).plusDays(1), today.minusYears(minAge));
    }

    public static boolean anyContains(List<BirthRange> ranges, LocalDate birthDate) {
        return ranges.stream().anyMatch(range -> range.contains(birthDate));
    }

    public boolean contains(LocalDate birthDate) {
        return !birthDate.isBefore(from) && !birthDate.isAfter(to);
    }
}
