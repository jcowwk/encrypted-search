package com.example.encsearch.search;

import com.example.encsearch.member.Member;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class MemberSearchController {

    private static final int MAX_PAGE_SIZE = 1000;

    private final Map<String, MemberSearch> searches;

    public MemberSearchController(
            PgcryptoSearch pgcryptoSearch,
            InMemorySearch inMemorySearch,
            OffsetChunkSearch offsetChunkSearch,
            KeysetChunkSearch keysetChunkSearch,
            BlindIndexSearch blindIndexSearch) {
        this.searches = Map.of(
                "pgcrypto", pgcryptoSearch,
                "memory", inMemorySearch,
                "offset", offsetChunkSearch,
                "keyset", keysetChunkSearch,
                "hmac", blindIndexSearch);
    }

    @GetMapping("/{method}/members")
    public List<Member> findPage(
            @PathVariable String method,
            @RequestParam List<AgeGroup> ageGroups,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "100") int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return findSearch(method).findPage(toBirthRanges(ageGroups), size, (page - 1L) * size);
    }

    @GetMapping("/{method}/members/count")
    public long count(@PathVariable String method, @RequestParam List<AgeGroup> ageGroups) {
        return findSearch(method).count(toBirthRanges(ageGroups));
    }

    private MemberSearch findSearch(String method) {
        MemberSearch search = searches.get(method);
        if (search == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return search;
    }

    private static List<BirthRange> toBirthRanges(List<AgeGroup> ageGroups) {
        if (ageGroups.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        LocalDate today = LocalDate.now();
        return ageGroups.stream()
                .distinct()
                .map(ageGroup -> ageGroup.toBirthRange(today))
                .toList();
    }
}
