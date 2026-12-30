package com.example.encsearch.search;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.member.Member;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class InMemorySearch implements MemberSearch {

    private final JdbcTemplate jdbcTemplate;
    private final AesCipher aesCipher;

    public InMemorySearch(JdbcTemplate jdbcTemplate, AesCipher aesCipher) {
        this.jdbcTemplate = jdbcTemplate;
        this.aesCipher = aesCipher;
    }

    @Override
    public List<Member> findPage(List<BirthRange> ranges, int pageSize, long offset) {
        return findAllMembers().stream()
                .filter(member -> BirthRange.anyContains(ranges, member.birthDate()))
                .skip(offset)
                .limit(pageSize)
                .toList();
    }

    @Override
    public long count(List<BirthRange> ranges) {
        return findAllMembers().stream()
                .filter(member -> BirthRange.anyContains(ranges, member.birthDate()))
                .count();
    }

    private List<Member> findAllMembers() {
        List<EncryptedMember> encryptedMembers = jdbcTemplate.query(
                "select id, name, birth_date_enc from member_aes order by id",
                EncryptedMember::from);

        List<Member> members = new ArrayList<>(encryptedMembers.size());
        for (EncryptedMember encrypted : encryptedMembers) {
            members.add(encrypted.decrypt(aesCipher));
        }
        return members;
    }
}
