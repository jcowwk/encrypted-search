package com.example.encsearch.search;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.crypto.BirthYearHasher;
import java.util.List;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class BlindIndexSearch extends ChunkSearch {

    private final JdbcClient jdbcClient;
    private final BirthYearHasher birthYearHasher;

    public BlindIndexSearch(
            JdbcClient jdbcClient,
            AesCipher aesCipher,
            BirthYearHasher birthYearHasher,
            @Value("${app.search.chunk-size:1000}") int chunkSize) {
        super(aesCipher, chunkSize);
        this.jdbcClient = jdbcClient;
        this.birthYearHasher = birthYearHasher;
    }

    @Override
    List<EncryptedMember> readChunk(List<BirthRange> ranges, long lastId, long readCount, int chunkSize) {
        return jdbcClient.sql("""
                        select id, name, birth_date_enc
                        from member_aes
                        where birth_year_hmac in (:hashes)
                          and id > :lastId
                        order by id
                        limit :chunkSize
                        """)
                .param("hashes", hashBirthYears(ranges))
                .param("lastId", lastId)
                .param("chunkSize", chunkSize)
                .query(EncryptedMember::from)
                .list();
    }

    private List<byte[]> hashBirthYears(List<BirthRange> ranges) {
        return ranges.stream()
                .flatMapToInt(range -> IntStream.rangeClosed(range.from().getYear(), range.to().getYear()))
                .distinct()
                .mapToObj(birthYearHasher::hash)
                .toList();
    }
}
