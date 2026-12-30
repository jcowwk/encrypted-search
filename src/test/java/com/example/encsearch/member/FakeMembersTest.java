package com.example.encsearch.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.example.encsearch.search.AgeGroup;
import com.example.encsearch.search.BirthRange;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FakeMembersTest {

    @Test
    void 매번_같은_회원을_만든다() {
        assertThat(FakeMembers.create(100)).hasSize(100).isEqualTo(FakeMembers.create(100));
    }

    @ParameterizedTest
    @CsvSource({
            "TEENS, 8", "TWENTIES, 12", "THIRTIES, 17", "FORTIES, 22", "FIFTIES, 18",
            "SIXTIES, 12", "SEVENTIES, 7", "EIGHTIES, 3", "NINETIES_AND_OVER, 1"})
    void 정한_연령대_비율에_가깝게_만든다(AgeGroup ageGroup, double percent) {
        List<Member> members = FakeMembers.create(10_000);
        BirthRange range = ageGroup.toBirthRange(FakeMembers.BASE_DATE);

        long count = members.stream().filter(member -> range.contains(member.birthDate())).count();

        assertThat(count / 100.0).isCloseTo(percent, within(1.0));
    }
}
