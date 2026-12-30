package com.example.encsearch.member;

import com.example.encsearch.search.BirthRange;
import java.time.LocalDate;
import java.util.List;
import java.util.Random;
import java.util.stream.LongStream;

public class FakeMembers {

    public static final LocalDate BASE_DATE = LocalDate.of(2026, 12, 31);

    private static final long RANDOM_SEED = 42;
    private static final List<AgeRatio> AGE_RATIOS = List.of(
            new AgeRatio(10, 19, 8),
            new AgeRatio(20, 29, 12),
            new AgeRatio(30, 39, 17),
            new AgeRatio(40, 49, 22),
            new AgeRatio(50, 59, 18),
            new AgeRatio(60, 69, 12),
            new AgeRatio(70, 79, 7),
            new AgeRatio(80, 89, 3),
            new AgeRatio(90, 104, 1));

    private FakeMembers() {
    }

    public static List<Member> create(int count) {
        Random random = new Random(RANDOM_SEED);
        return LongStream.rangeClosed(1, count)
                .mapToObj(id -> new Member(id, "회원" + id, randomBirthDate(random)))
                .toList();
    }

    private static LocalDate randomBirthDate(Random random) {
        AgeRatio ages = randomAges(random);
        BirthRange range = BirthRange.ofAges(ages.minAge(), ages.maxAge(), BASE_DATE);
        long day = random.nextLong(range.from().toEpochDay(), range.to().toEpochDay() + 1);
        return LocalDate.ofEpochDay(day);
    }

    private static AgeRatio randomAges(Random random) {
        int number = random.nextInt(100);
        for (AgeRatio ages : AGE_RATIOS) {
            if (number < ages.percent()) {
                return ages;
            }
            number -= ages.percent();
        }
        throw new IllegalStateException("연령대 비율의 합이 100이 아닙니다.");
    }

    private record AgeRatio(int minAge, int maxAge, int percent) {
    }
}
