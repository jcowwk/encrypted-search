package com.example.encsearch.search;

import com.example.encsearch.crypto.AesCipher;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class KeysetChunkSearch extends ChunkSearch {

    private final JdbcTemplate jdbcTemplate;

    public KeysetChunkSearch(
            JdbcTemplate jdbcTemplate,
            AesCipher aesCipher,
            @Value("${app.search.chunk-size:1000}") int chunkSize) {
        super(aesCipher, chunkSize);
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    List<EncryptedMember> readChunk(List<BirthRange> ranges, long lastId, long readCount, int chunkSize) {
        return jdbcTemplate.query("""
                        select id, name, birth_date_enc
                        from member_aes
                        where id > ?
                        order by id
                        limit ?
                        """,
                EncryptedMember::from,
                lastId, chunkSize);
    }
}
