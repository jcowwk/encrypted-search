package com.example.encsearch.member;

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
public class MemberSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MemberSeeder.class);
    private static final int BATCH_SIZE = 1000;

    private final JdbcTemplate jdbcTemplate;
    private final String key;
    private final int count;

    public MemberSeeder(
            JdbcTemplate jdbcTemplate,
            @Value("${app.crypto.key}") String key,
            @Value("${app.seed.count}") int count) {
        this.jdbcTemplate = jdbcTemplate;
        this.key = key;
        this.count = count;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        long existing = jdbcTemplate.queryForObject("select count(*) from member_pgcrypto", Long.class);
        if (existing > 0) {
            log.info("회원이 이미 {}명 있어 가짜 데이터를 넣지 않습니다.", existing);
            return;
        }
        jdbcTemplate.batchUpdate(
                "insert into member_pgcrypto (id, name, birth_date_enc) values (?, ?, pgp_sym_encrypt(?, ?))",
                FakeMembers.create(count),
                BATCH_SIZE,
                (ps, member) -> {
                    ps.setLong(1, member.id());
                    ps.setString(2, member.name());
                    ps.setString(3, member.birthDate().toString());
                    ps.setString(4, key);
                });
        log.info("가짜 회원 {}명을 넣었습니다.", count);
    }
}
