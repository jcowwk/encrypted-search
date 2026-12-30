package com.example.encsearch.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.member.Member;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class InMemorySearchTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 31);
    private static final BirthRange TWENTIES = AgeGroup.TWENTIES.toBirthRange(TODAY);
    private static final BirthRange THIRTIES = AgeGroup.THIRTIES.toBirthRange(TODAY);

    private final JdbcTemplate jdbcTemplate = new JdbcTemplate(
            new DriverManagerDataSource("jdbc:h2:mem:search;MODE=PostgreSQL;DB_CLOSE_DELAY=-1"));
    private final AesCipher aesCipher = spy(new AesCipher(randomKey()));
    private final InMemorySearch search = new InMemorySearch(jdbcTemplate, aesCipher);

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("drop table if exists member_aes");
        jdbcTemplate.execute("create table member_aes (id bigint primary key, name varchar(50), birth_date_enc bytea)");
        insert(4, "1996-12-31");
        insert(1, "1960-05-05");
        insert(3, "1990-03-03");
        insert(2, "1987-01-01");
        insert(5, "2001-09-09");
    }

    @Test
    void 선택한_연령대만_id_순서로_찾는다() {
        assertThat(search.findPage(List.of(THIRTIES), 100, 0)).containsExactly(
                new Member(2, "회원2", LocalDate.of(1987, 1, 1)),
                new Member(3, "회원3", LocalDate.of(1990, 3, 3)),
                new Member(4, "회원4", LocalDate.of(1996, 12, 31)));
    }

    @Test
    void 여러_연령대를_함께_찾는다() {
        assertThat(search.findPage(List.of(TWENTIES, THIRTIES), 100, 0))
                .extracting(Member::id).containsExactly(2L, 3L, 4L, 5L);
        assertThat(search.count(List.of(TWENTIES, THIRTIES))).isEqualTo(4);
    }

    @Test
    void 앞_페이지를_건너뛰고_다음_페이지를_찾는다() {
        assertThat(search.findPage(List.of(THIRTIES), 2, 2)).extracting(Member::id).containsExactly(4L);
        assertThat(search.findPage(List.of(THIRTIES), 2, 4)).isEmpty();
    }

    @Test
    void 한_명만_필요해도_모든_회원을_복호화한다() {
        search.findPage(List.of(THIRTIES), 1, 0);

        verify(aesCipher, times(5)).decrypt(any());
    }

    private void insert(long id, String birthDate) {
        jdbcTemplate.update("insert into member_aes values (?, ?, ?)", id, "회원" + id, aesCipher.encrypt(birthDate));
    }

    private static String randomKey() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
