package com.example.encsearch.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.member.FakeMembers;
import com.example.encsearch.member.Member;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

class ChunkSearchTest {

    private static final int MEMBER_COUNT = 300;
    private static final List<BirthRange> RANGES = List.of(
            AgeGroup.TWENTIES.toBirthRange(FakeMembers.BASE_DATE),
            AgeGroup.FORTIES.toBirthRange(FakeMembers.BASE_DATE));

    private final JdbcTemplate jdbcTemplate = new JdbcTemplate(
            new SingleConnectionDataSource("jdbc:h2:mem:;MODE=PostgreSQL", true));
    private final AesCipher aesCipher = spy(new AesCipher(Base64.getEncoder().encodeToString(new byte[32])));
    private final List<Member> matched = FakeMembers.create(MEMBER_COUNT).stream()
            .filter(member -> BirthRange.anyContains(RANGES, member.birthDate()))
            .toList();

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("create table member_aes (id bigint primary key, name varchar(50), birth_date_enc bytea)");
        for (Member member : FakeMembers.create(MEMBER_COUNT)) {
            jdbcTemplate.update("insert into member_aes values (?, ?, ?)",
                    member.id(), member.name(), aesCipher.encrypt(member.birthDate().toString()));
        }
        clearInvocations(aesCipher);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 7, 100, 299, 300, 301})
    void 청크_크기가_달라도_빠지거나_겹치는_회원이_없다(int chunkSize) {
        for (MemberSearch search : searches(chunkSize)) {
            assertThat(search.findPage(RANGES, 1000, 0)).isEqualTo(matched);
            assertThat(search.findPage(RANGES, 10, 20)).isEqualTo(matched.subList(20, 30));
            assertThat(search.findPage(RANGES, 10, matched.size() - 3)).isEqualTo(
                    matched.subList(matched.size() - 3, matched.size()));
            assertThat(search.findPage(RANGES, 10, matched.size())).isEmpty();
            assertThat(search.count(RANGES)).isEqualTo(matched.size());
        }
    }

    @Test
    void 중간에_삭제된_id가_있어도_나머지를_모두_찾는다() {
        jdbcTemplate.update("delete from member_aes where id between 50 and 120");
        List<Member> remaining = matched.stream().filter(member -> member.id() < 50 || member.id() > 120).toList();

        for (MemberSearch search : searches(10)) {
            assertThat(search.findPage(RANGES, 1000, 0)).isEqualTo(remaining);
        }
    }

    @Test
    void 페이지가_차면_복호화를_멈춘다() {
        int readUntilFull = Math.toIntExact(matched.get(4).id());

        for (MemberSearch search : searches(100)) {
            search.findPage(RANGES, 5, 0);
            verify(aesCipher, times(readUntilFull)).decrypt(any());
            clearInvocations(aesCipher);
        }
    }

    @Test
    void 청크_크기는_1_이상이어야_한다() {
        assertThatThrownBy(() -> searches(0)).isInstanceOf(IllegalArgumentException.class);
    }

    private List<MemberSearch> searches(int chunkSize) {
        return List.of(
                new OffsetChunkSearch(jdbcTemplate, aesCipher, chunkSize),
                new KeysetChunkSearch(jdbcTemplate, aesCipher, chunkSize));
    }
}
