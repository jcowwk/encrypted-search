package com.example.encsearch.search;

import com.example.encsearch.member.Member;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class PgcryptoSearch implements MemberSearch {

    private final JdbcClient jdbcClient;
    private final String key;

    public PgcryptoSearch(JdbcClient jdbcClient, @Value("${app.crypto.key}") String key) {
        this.jdbcClient = jdbcClient;
        this.key = key;
    }

    @Override
    public List<Member> findPage(List<BirthRange> ranges, int pageSize, long offset) {
        return jdbcClient.sql("""
                        select id, name, pgp_sym_decrypt(birth_date_enc, :key)::date as birth_date
                        from member_pgcrypto
                        where %s
                        order by id
                        limit :pageSize offset :offset
                        """.formatted(birthDateCondition(ranges)))
                .param("key", key)
                .params(birthDateParams(ranges))
                .param("pageSize", pageSize)
                .param("offset", offset)
                .query(Member.class)
                .list();
    }

    @Override
    public long count(List<BirthRange> ranges) {
        return jdbcClient.sql("""
                        select count(*)
                        from member_pgcrypto
                        where %s
                        """.formatted(birthDateCondition(ranges)))
                .param("key", key)
                .params(birthDateParams(ranges))
                .query(Long.class)
                .single();
    }

    private static String birthDateCondition(List<BirthRange> ranges) {
        if (ranges.isEmpty()) {
            throw new IllegalArgumentException("연령대를 하나 이상 선택해야 합니다.");
        }
        return IntStream.range(0, ranges.size())
                .mapToObj(i -> "pgp_sym_decrypt(birth_date_enc, :key)::date between :from%d and :to%d".formatted(i, i))
                .collect(Collectors.joining(" or "));
    }

    private static Map<String, Object> birthDateParams(List<BirthRange> ranges) {
        Map<String, Object> params = new HashMap<>();
        for (int i = 0; i < ranges.size(); i++) {
            params.put("from" + i, ranges.get(i).from());
            params.put("to" + i, ranges.get(i).to());
        }
        return params;
    }
}
