package com.example.encsearch.benchmark;

import com.example.encsearch.benchmark.BenchmarkRunner.Condition;
import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.crypto.BirthYearHasher;
import com.example.encsearch.member.FakeMembers;
import com.example.encsearch.member.Member;
import com.example.encsearch.search.BirthRange;
import com.example.encsearch.search.BlindIndexSearch;
import com.example.encsearch.search.InMemorySearch;
import com.example.encsearch.search.KeysetChunkSearch;
import com.example.encsearch.search.MemberSearch;
import com.example.encsearch.search.OffsetChunkSearch;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
@Order(2)
@Profile("benchmark-app")
class AppDecryptionBenchmarkRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AppDecryptionBenchmarkRunner.class);
    private static final int[] CHUNK_SIZES = {100, 500, 1000};
    private static final int MIN_ITERATIONS = 3;
    private static final int MAX_ITERATIONS = 100;
    private static final long WARMUP_NANOS = 3_000_000_000L;
    private static final long BUDGET_NANOS = 1_500_000_000L;
    private static final double MB = 1024.0 * 1024.0;

    private final ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    private final JdbcTemplate jdbcTemplate;
    private final CountingAesCipher cipher;
    private final List<Method> methods = new ArrayList<>();
    private final int memberCount;

    AppDecryptionBenchmarkRunner(
            JdbcTemplate jdbcTemplate,
            JdbcClient jdbcClient,
            BirthYearHasher birthYearHasher,
            @Value("${app.crypto.key}") String key,
            @Value("${app.benchmark.methods:}") List<String> selectedMethods,
            @Value("${app.seed.count}") int memberCount) {
        this.jdbcTemplate = jdbcTemplate;
        this.cipher = new CountingAesCipher(key);
        methods.add(new Method("전부 메모리", new InMemorySearch(jdbcTemplate, cipher)));
        for (int chunkSize : CHUNK_SIZES) {
            methods.add(new Method("OFFSET " + chunkSize, new OffsetChunkSearch(jdbcTemplate, cipher, chunkSize)));
        }
        for (int chunkSize : CHUNK_SIZES) {
            methods.add(new Method("Keyset " + chunkSize, new KeysetChunkSearch(jdbcTemplate, cipher, chunkSize)));
        }
        methods.add(new Method("HMAC 1000", new BlindIndexSearch(jdbcClient, cipher, birthYearHasher, 1000)));
        if (!selectedMethods.isEmpty()) {
            methods.removeIf(method -> !selectedMethods.contains(method.name()));
        }
        this.memberCount = memberCount;
    }

    @Override
    public void run(ApplicationArguments args) {
        long stored = jdbcTemplate.queryForObject("select count(*) from member_aes", Long.class);
        if (stored != memberCount) {
            throw new IllegalStateException("DB에는 " + stored + "명이 있는데 " + memberCount + "명으로 측정하려고 합니다.");
        }
        jdbcTemplate.execute("vacuum analyze member_aes");
        jdbcTemplate.execute("checkpoint");

        List<Member> allMembers = FakeMembers.create(memberCount);
        StringBuilder rows = new StringBuilder();
        for (Method method : methods) {
            log.info("측정: {}", method.name());
            long startedAt = System.nanoTime();
            while (System.nanoTime() - startedAt < WARMUP_NANOS) {
                method.search().count(BenchmarkRunner.CONDITIONS.get(0).birthRanges());
            }
            for (Condition condition : BenchmarkRunner.CONDITIONS) {
                measureCondition(method, condition, allMembers, rows);
            }
        }
        System.out.println("""

                앱에서 복호화, 회원 %d명, 최대 힙 %.0fMB

                | 방식 | 조건 | 인원 | 조회 | 측정 횟수 | 중앙값(ms) | p95(ms) | 최댓값(ms) | 할당 메모리(MB) | 최대 힙 증가(MB) | 복호화 횟수 | DB가 읽은 행 | 앱 CPU(ms) | DB CPU(ms) |
                |---|---|---|---|---|---|---|---|---|---|---|---|---|---|
                %s""".formatted(memberCount, Runtime.getRuntime().maxMemory() / MB, rows));
    }

    private void measureCondition(Method method, Condition condition, List<Member> allMembers, StringBuilder rows) {
        List<BirthRange> ranges = condition.birthRanges();
        List<Member> matched = allMembers.stream()
                .filter(member -> BirthRange.anyContains(ranges, member.birthDate()))
                .toList();
        MemberSearch search = method.search();
        String label = "| %s | %s | %d ".formatted(method.name(), condition.name(), matched.size());

        rows.append(label).append(measure("전체 인원수", () -> search.count(ranges), (long) matched.size()));
        int pageSize = BenchmarkRunner.PAGE_SIZE;
        int lastOffset = (matched.size() - 1) / pageSize * pageSize;
        rows.append(label).append(measurePage(search, "첫 페이지", ranges, matched, pageSize, 0));
        if (lastOffset > pageSize) {
            rows.append(label).append(measurePage(search, "다음 페이지", ranges, matched, pageSize, pageSize));
        }
        if (lastOffset > 0) {
            rows.append(label).append(measurePage(search, "마지막 페이지", ranges, matched, pageSize, lastOffset));
        }
    }

    private String measurePage(
            MemberSearch search, String name,
            List<BirthRange> ranges, List<Member> matched, int pageSize, int offset) {
        List<Member> expected = matched.subList(offset, Math.min(offset + pageSize, matched.size()));
        return measure(name, () -> search.findPage(ranges, pageSize, offset), expected);
    }

    private <T> String measure(String name, Supplier<T> query, T expected) {
        List<Sample> samples = new ArrayList<>();
        long decryptionsBefore = cipher.decryptions;
        long dbRowsBefore = readDbRows();
        long startedAt = System.nanoTime();
        while (samples.size() < MIN_ITERATIONS
                || (samples.size() < MAX_ITERATIONS && System.nanoTime() - startedAt < BUDGET_NANOS)) {
            samples.add(sample(name, query, expected));
        }
        long decryptions = (cipher.decryptions - decryptionsBefore) / samples.size();
        long dbRows = (readDbRows() - dbRowsBefore) / samples.size();
        double heapMb = HeapUsage.measurePeakIncreaseMb(query::get);

        double[] millis = samples.stream().mapToDouble(Sample::millis).toArray();
        double[] allocated = samples.stream().mapToDouble(Sample::allocatedMb).toArray();
        double appCpuMillis = samples.stream().mapToDouble(Sample::appCpuMillis).average().orElseThrow();
        double dbCpuMillis = samples.stream().mapToDouble(Sample::dbCpuMillis).average().orElseThrow();
        String p95 = millis.length < 20 ? "-" : "%.1f".formatted(BenchmarkRunner.percentile(millis, 95));
        return "| %s | %d | %.1f | %s | %.1f | %.1f | %.1f | %d | %d | %.1f | %.1f |%n".formatted(
                name, millis.length, BenchmarkRunner.percentile(millis, 50), p95,
                BenchmarkRunner.percentile(millis, 100), BenchmarkRunner.percentile(allocated, 50), heapMb,
                decryptions, dbRows, appCpuMillis, dbCpuMillis);
    }

    private <T> Sample sample(String name, Supplier<T> query, T expected) {
        long dbCpuBefore = BenchmarkRunner.readDbCpuMicros(jdbcTemplate);
        long bytesBefore = threads.getCurrentThreadAllocatedBytes();
        long appCpuBefore = threads.getCurrentThreadCpuTime();
        long startedAt = System.nanoTime();
        T actual = query.get();
        double millis = (System.nanoTime() - startedAt) / 1_000_000.0;
        double appCpuMillis = (threads.getCurrentThreadCpuTime() - appCpuBefore) / 1_000_000.0;
        double allocatedMb = (threads.getCurrentThreadAllocatedBytes() - bytesBefore) / MB;
        double dbCpuMillis = (BenchmarkRunner.readDbCpuMicros(jdbcTemplate) - dbCpuBefore) / 1000.0;
        if (!actual.equals(expected)) {
            throw new IllegalStateException(name + " 결과가 정답과 다릅니다.");
        }
        return new Sample(millis, allocatedMb, appCpuMillis, dbCpuMillis);
    }

    private long readDbRows() {
        jdbcTemplate.execute("select pg_stat_force_next_flush()");
        return jdbcTemplate.queryForObject(
                "select seq_tup_read + idx_tup_fetch from pg_stat_user_tables where relname = 'member_aes'", Long.class);
    }

    private static class CountingAesCipher extends AesCipher {

        private long decryptions;

        CountingAesCipher(String key) {
            super(key);
        }

        @Override
        public String decrypt(byte[] cipherText) {
            decryptions++;
            return super.decrypt(cipherText);
        }
    }

    private record Method(String name, MemberSearch search) {
    }

    private record Sample(double millis, double allocatedMb, double appCpuMillis, double dbCpuMillis) {
    }
}
