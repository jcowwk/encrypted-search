package com.example.encsearch.member;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.crypto.BirthYearHasher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(1)
@ConditionalOnProperty("app.seed.count")
public class AesMemberSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AesMemberSeeder.class);
    private static final int BATCH_SIZE = 1000;

    private final JdbcTemplate jdbcTemplate;
    private final AesCipher aesCipher;
    private final BirthYearHasher birthYearHasher;
    private final int count;

    public AesMemberSeeder(
            JdbcTemplate jdbcTemplate,
            AesCipher aesCipher,
            BirthYearHasher birthYearHasher,
            @Value("${app.seed.count}") int count) {
        this.jdbcTemplate = jdbcTemplate;
        this.aesCipher = aesCipher;
        this.birthYearHasher = birthYearHasher;
        this.count = count;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        long existing = jdbcTemplate.queryForObject("select count(*) from member_aes", Long.class);
        if (existing > 0) {
            log.info("member_aes에 회원이 이미 {}명 있어 가짜 데이터를 넣지 않습니다.", existing);
            return;
        }
        jdbcTemplate.batchUpdate(
                "insert into member_aes (id, name, birth_date_enc, birth_year_hmac) values (?, ?, ?, ?)",
                FakeMembers.create(count),
                BATCH_SIZE,
                (ps, member) -> {
                    ps.setLong(1, member.id());
                    ps.setString(2, member.name());
                    ps.setBytes(3, aesCipher.encrypt(member.birthDate().toString()));
                    ps.setBytes(4, birthYearHasher.hash(member.birthDate().getYear()));
                });
        log.info("member_aes에 가짜 회원 {}명을 넣었습니다.", count);
    }
}
