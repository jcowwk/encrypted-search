package com.example.encsearch.search;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.member.Member;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;

record EncryptedMember(long id, String name, byte[] birthDateEnc) {

    static EncryptedMember from(ResultSet rs, int rowNum) throws SQLException {
        return new EncryptedMember(rs.getLong("id"), rs.getString("name"), rs.getBytes("birth_date_enc"));
    }

    Member decrypt(AesCipher aesCipher) {
        return new Member(id, name, LocalDate.parse(aesCipher.decrypt(birthDateEnc)));
    }
}
