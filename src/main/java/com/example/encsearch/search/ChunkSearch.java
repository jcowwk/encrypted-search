package com.example.encsearch.search;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.member.Member;
import java.util.ArrayList;
import java.util.List;

abstract class ChunkSearch implements MemberSearch {

    private final AesCipher aesCipher;
    private final int chunkSize;

    ChunkSearch(AesCipher aesCipher, int chunkSize) {
        if (chunkSize < 1) {
            throw new IllegalArgumentException("청크 크기는 1 이상이어야 합니다. 현재: " + chunkSize);
        }
        this.aesCipher = aesCipher;
        this.chunkSize = chunkSize;
    }

    abstract List<EncryptedMember> readChunk(List<BirthRange> ranges, long lastId, long readCount, int chunkSize);

    @Override
    public List<Member> findPage(List<BirthRange> ranges, int pageSize, long offset) {
        List<Member> page = new ArrayList<>();
        long skipped = 0;
        long lastId = Long.MIN_VALUE;
        long readCount = 0;
        while (true) {
            List<EncryptedMember> chunk = readChunk(ranges, lastId, readCount, chunkSize);
            for (EncryptedMember encrypted : chunk) {
                Member member = encrypted.decrypt(aesCipher);
                if (!BirthRange.anyContains(ranges, member.birthDate())) {
                    continue;
                }
                if (skipped < offset) {
                    skipped++;
                    continue;
                }
                page.add(member);
                if (page.size() == pageSize) {
                    return page;
                }
            }
            if (chunk.size() < chunkSize) {
                return page;
            }
            lastId = chunk.getLast().id();
            readCount += chunk.size();
        }
    }

    @Override
    public long count(List<BirthRange> ranges) {
        long count = 0;
        long lastId = Long.MIN_VALUE;
        long readCount = 0;
        while (true) {
            List<EncryptedMember> chunk = readChunk(ranges, lastId, readCount, chunkSize);
            for (EncryptedMember encrypted : chunk) {
                if (BirthRange.anyContains(ranges, encrypted.decrypt(aesCipher).birthDate())) {
                    count++;
                }
            }
            if (chunk.size() < chunkSize) {
                return count;
            }
            lastId = chunk.getLast().id();
            readCount += chunk.size();
        }
    }
}
