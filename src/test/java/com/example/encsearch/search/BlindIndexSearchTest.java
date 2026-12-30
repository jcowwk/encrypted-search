package com.example.encsearch.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.crypto.BirthYearHasher;
import com.example.encsearch.member.FakeMembers;
import com.example.encsearch.member.Member;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

class BlindIndexSearchTest {

    private static final LocalDate MIDDLE_OF_YEAR = LocalDate.of(2026, 7, 1);
    private static final BirthRange THIRTIES = AgeGroup.THIRTIES.toBirthRange(MIDDLE_OF_YEAR);
    private static final BirthRange FORTIES = AgeGroup.FORTIES.toBirthRange(MIDDLE_OF_YEAR);
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);

    private final JdbcTemplate jdbcTemplate = new JdbcTemplate(
            new SingleConnectionDataSource("jdbc:h2:mem:;MODE=PostgreSQL", true));
    private final AesCipher aesCipher = spy(new AesCipher(KEY));
    private final BirthYearHasher birthYearHasher = new BirthYearHasher(KEY);
    private final List<Member> members = FakeMembers.create(300);

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("""
                create table member_aes (
                    id bigint primary key, name varchar(50), birth_date_enc bytea, birth_year_hmac bytea)
                """);
        for (Member member : members) {
            jdbcTemplate.update("insert into member_aes values (?, ?, ?, ?)",
                    member.id(), member.name(), aesCipher.encrypt(member.birthDate().toString()),
                    birthYearHasher.hash(member.birthDate().getYear()));
        }
        clearInvocations(aesCipher);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 7, 1000})
    void 빠지거나_겹치는_회원이_없다(int chunkSize) {
        BlindIndexSearch search = search(chunkSize);
        List<BirthRange> ranges = List.of(THIRTIES, FORTIES);
        List<Member> matched = matched(ranges);

        assertThat(search.findPage(ranges, 1000, 0)).isEqualTo(matched);
        assertThat(search.findPage(ranges, 10, 20)).isEqualTo(matched.subList(20, 30));
        assertThat(search.count(ranges)).isEqualTo(matched.size());
    }

    @Test
    void 출생_연도가_맞는_후보만_복호화하고_경계_연도에서_나이가_다른_회원은_뺀다() {
        List<BirthRange> ranges = List.of(FORTIES);
        long candidates = members.stream()
                .filter(member -> member.birthDate().getYear() >= 1976 && member.birthDate().getYear() <= 1986)
                .count();

        long count = search(1000).count(ranges);

        assertThat(count).isEqualTo(matched(ranges).size()).isLessThan(candidates);
        verify(aesCipher, times((int) candidates)).decrypt(any());
    }

    @Test
    void 지문이_없는_회원은_찾지_못한다() {
        jdbcTemplate.update("update member_aes set birth_year_hmac = null");

        assertThat(search(1000).count(List.of(FORTIES))).isZero();
    }

    private BlindIndexSearch search(int chunkSize) {
        return new BlindIndexSearch(JdbcClient.create(jdbcTemplate), aesCipher, birthYearHasher, chunkSize);
    }

    private List<Member> matched(List<BirthRange> ranges) {
        return members.stream().filter(member -> BirthRange.anyContains(ranges, member.birthDate())).toList();
    }
}
