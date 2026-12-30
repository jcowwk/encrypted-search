package com.example.encsearch.batch;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.crypto.BirthYearHasher;
import com.example.encsearch.member.FakeMembers;
import com.example.encsearch.member.Member;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobExecution;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(
        classes = BirthYearHashJobTest.TestConfig.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.datasource.url=jdbc:h2:mem:batch;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
                "spring.datasource.hikari.connection-init-sql=select 1",
                "spring.sql.init.mode=never"})
class BirthYearHashJobTest {

    private static final int MEMBER_COUNT = 2500;
    private static final long BROKEN_ID = 1500;

    @Autowired
    private JobLauncher jobLauncher;

    @Autowired
    private Job birthYearHashJob;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private AesCipher aesCipher;

    @Autowired
    private BirthYearHasher birthYearHasher;

    private final List<Member> members = FakeMembers.create(MEMBER_COUNT);

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("drop table if exists member_aes");
        jdbcTemplate.execute("""
                create table member_aes (
                    id bigint primary key, name varchar(50), birth_date_enc bytea, birth_year_hmac bytea)
                """);
        jdbcTemplate.batchUpdate("insert into member_aes (id, name, birth_date_enc) values (?, ?, ?)",
                members, 1000, (ps, member) -> {
                    ps.setLong(1, member.id());
                    ps.setString(2, member.name());
                    ps.setBytes(3, aesCipher.encrypt(member.birthDate().toString()));
                });
    }

    @Test
    void 모든_회원의_출생_연도_지문을_채운다() throws Exception {
        JobExecution execution = run("모두 채우기");

        assertThat(execution.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertAllHashesAreCorrect();
    }

    @Test
    void 중간에_실패하면_끝난_청크만_남고_다시_실행하면_이어서_채운다() throws Exception {
        byte[] original = aesCipher.encrypt(members.get((int) BROKEN_ID - 1).birthDate().toString());
        byte[] broken = original.clone();
        broken[broken.length - 1] ^= 1;
        updateBirthDate(broken);

        assertThat(run("재시작").getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(filledIds()).hasSize(1000).last().isEqualTo(1000L);

        updateBirthDate(original);
        JobExecution restarted = run("재시작");

        assertThat(restarted.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(restarted.getStepExecutions()).singleElement()
                .satisfies(step -> assertThat(step.getReadCount()).isEqualTo(1500));
        assertAllHashesAreCorrect();
    }

    private JobExecution run(String name) throws Exception {
        return jobLauncher.run(birthYearHashJob, new JobParametersBuilder().addString("name", name).toJobParameters());
    }

    private void updateBirthDate(byte[] encrypted) {
        jdbcTemplate.update("update member_aes set birth_date_enc = ? where id = ?", encrypted, BROKEN_ID);
    }

    private List<Long> filledIds() {
        return jdbcTemplate.queryForList(
                "select id from member_aes where birth_year_hmac is not null order by id", Long.class);
    }

    private void assertAllHashesAreCorrect() {
        List<byte[]> hashes = jdbcTemplate.queryForList(
                "select birth_year_hmac from member_aes order by id", byte[].class);
        assertThat(hashes).hasSize(MEMBER_COUNT);
        for (int i = 0; i < MEMBER_COUNT; i++) {
            assertThat(hashes.get(i)).isEqualTo(birthYearHasher.hash(members.get(i).birthDate().getYear()));
        }
    }

    @Configuration
    @EnableAutoConfiguration
    @Import(BirthYearHashJobConfig.class)
    static class TestConfig {

        @Bean
        AesCipher aesCipher() {
            return new AesCipher(Base64.getEncoder().encodeToString(new byte[32]));
        }

        @Bean
        BirthYearHasher birthYearHasher() {
            return new BirthYearHasher(Base64.getEncoder().encodeToString(new byte[32]));
        }
    }
}
