package com.example.encsearch.benchmark;

import com.example.encsearch.member.FakeMembers;
import com.example.encsearch.member.Member;
import com.example.encsearch.search.AgeGroup;
import com.example.encsearch.search.BirthRange;
import com.example.encsearch.search.PgcryptoSearch;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.stereotype.Component;

@Component
@Order(2)
@Profile("benchmark")
class BenchmarkRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BenchmarkRunner.class);
    static final List<Condition> CONDITIONS = List.of(
            new Condition("40대 (12월 31일)", AgeGroup.FORTIES, LocalDate.of(2026, 12, 31)),
            new Condition("90대 이상 (12월 31일)", AgeGroup.NINETIES_AND_OVER, LocalDate.of(2026, 12, 31)),
            new Condition("40대 (6월 30일)", AgeGroup.FORTIES, LocalDate.of(2026, 6, 30)),
            new Condition("90대 이상 (6월 30일)", AgeGroup.NINETIES_AND_OVER, LocalDate.of(2026, 6, 30)));
    static final int PAGE_SIZE = 100;
    private static final int WARMUP = 20;
    private static final int NEW_CONNECTION_ITERATIONS = 3;
    private static final int MIN_ITERATIONS = 3;
    private static final int MAX_ITERATIONS = 100;
    private static final long BUDGET_NANOS = 5_000_000_000L;
    private static final double KB = 1024.0;

    private final ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    private final JdbcTemplate jdbcTemplate;
    private final PgcryptoSearch search;
    private final DataSourceProperties dataSourceProperties;
    private final String key;
    private final int memberCount;

    BenchmarkRunner(
            JdbcTemplate jdbcTemplate,
            PgcryptoSearch search,
            DataSourceProperties dataSourceProperties,
            @Value("${app.crypto.key}") String key,
            @Value("${app.seed.count}") int memberCount) {
        this.jdbcTemplate = jdbcTemplate;
        this.search = search;
        this.dataSourceProperties = dataSourceProperties;
        this.key = key;
        this.memberCount = memberCount;
    }

    @Override
    public void run(ApplicationArguments args) {
        long stored = jdbcTemplate.queryForObject("select count(*) from member_pgcrypto", Long.class);
        if (stored != memberCount) {
            throw new IllegalStateException("DB에는 " + stored + "명이 있는데 " + memberCount + "명으로 측정하려고 합니다.");
        }
        jdbcTemplate.execute("vacuum analyze member_pgcrypto");
        jdbcTemplate.execute("checkpoint");

        List<Member> allMembers = FakeMembers.create(memberCount);
        StringBuilder rows = new StringBuilder();
        for (Condition condition : CONDITIONS) {
            measureCondition(condition, allMembers, rows);
        }
        System.out.println("""

                pgcrypto 기본 설정, 회원 %d명

                | 조건 | 인원 | 조회 | 측정 횟수 | 중앙값(ms) | p95(ms) | 최댓값(ms) | 앱 할당 메모리(KB) | 앱 최대 힙 증가(MB) | 복호화 횟수 | DB CPU(ms) |
                |---|---|---|---|---|---|---|---|---|---|---|
                %s""".formatted(memberCount, rows));
    }

    private void measureCondition(Condition condition, List<Member> allMembers, StringBuilder rows) {
        List<BirthRange> ranges = condition.birthRanges();
        List<Member> matched = allMembers.stream()
                .filter(member -> ranges.stream().anyMatch(range -> range.contains(member.birthDate())))
                .toList();
        String label = "| %s | %d ".formatted(condition.name(), matched.size());
        log.info("측정: {}", condition.name());

        rows.append(label).append(measure("전체 인원수", false, 0, target -> target.count(ranges), (long) matched.size()));

        int lastOffset = (matched.size() - 1) / PAGE_SIZE * PAGE_SIZE;
        rows.append(label).append(measurePage("첫 페이지 (새 연결 첫 조회)", true, 0, ranges, matched, 0));
        rows.append(label).append(measurePage("첫 페이지", false, WARMUP, ranges, matched, 0));
        if (lastOffset > PAGE_SIZE) {
            rows.append(label).append(measurePage("다음 페이지", false, WARMUP, ranges, matched, PAGE_SIZE));
        }
        if (lastOffset > 0) {
            rows.append(label).append(measurePage("마지막 페이지", false, 0, ranges, matched, lastOffset));
        }
    }

    private String measurePage(
            String name, boolean newConnection, int warmup,
            List<BirthRange> ranges, List<Member> matched, int offset) {
        List<Member> expected = matched.subList(offset, Math.min(offset + PAGE_SIZE, matched.size()));
        return measure(name, newConnection, warmup, target -> target.findPage(ranges, PAGE_SIZE, offset), expected);
    }

    private <T> String measure(
            String name, boolean newConnection, int warmup, Function<PgcryptoSearch, T> query, T expected) {
        long warmupStartedAt = System.nanoTime();
        for (int i = 0; i < warmup && System.nanoTime() - warmupStartedAt < BUDGET_NANOS; i++) {
            query.apply(search);
        }

        List<Sample> samples = new ArrayList<>();
        long decryptionsBefore = readDecryptions();
        long startedAt = System.nanoTime();
        while (needsMore(samples.size(), newConnection, System.nanoTime() - startedAt)) {
            samples.add(newConnection ? sampleOnNewConnection(name, query, expected) : sample(name, search, query, expected));
        }
        long decryptions = (readDecryptions() - decryptionsBefore) / samples.size();
        double heapMb = HeapUsage.measurePeakIncreaseMb(() -> query.apply(search));

        double[] millis = samples.stream().mapToDouble(Sample::millis).toArray();
        double[] allocated = samples.stream().mapToDouble(Sample::allocatedKb).toArray();
        double dbCpuMillis = samples.stream().mapToDouble(Sample::dbCpuMillis).average().orElseThrow();
        String p95 = millis.length < 20 ? "-" : "%.1f".formatted(percentile(millis, 95));
        return "| %s | %d | %.1f | %s | %.1f | %.0f | %.1f | %d | %.1f |%n".formatted(
                name, millis.length, percentile(millis, 50), p95, percentile(millis, 100),
                percentile(allocated, 50), heapMb, decryptions, dbCpuMillis);
    }

    private static boolean needsMore(int done, boolean newConnection, long elapsedNanos) {
        if (newConnection) {
            return done < NEW_CONNECTION_ITERATIONS;
        }
        return done < MIN_ITERATIONS || (done < MAX_ITERATIONS && elapsedNanos < BUDGET_NANOS);
    }

    private <T> Sample sampleOnNewConnection(String name, Function<PgcryptoSearch, T> query, T expected) {
        SingleConnectionDataSource dataSource = new SingleConnectionDataSource(
                dataSourceProperties.determineUrl(),
                dataSourceProperties.determineUsername(),
                dataSourceProperties.determinePassword(),
                true);
        try {
            JdbcTemplate newConnection = new JdbcTemplate(dataSource);
            newConnection.execute("set track_functions = 'all'");
            Sample sample = sample(name, new PgcryptoSearch(JdbcClient.create(newConnection), key), query, expected);
            newConnection.execute("select pg_stat_force_next_flush()");
            return sample;
        } finally {
            dataSource.destroy();
        }
    }

    private <T> Sample sample(String name, PgcryptoSearch target, Function<PgcryptoSearch, T> query, T expected) {
        long cpuBefore = readDbCpuMicros(jdbcTemplate);
        long bytesBefore = threads.getCurrentThreadAllocatedBytes();
        long startedAt = System.nanoTime();
        T actual = query.apply(target);
        double millis = (System.nanoTime() - startedAt) / 1_000_000.0;
        double allocatedKb = (threads.getCurrentThreadAllocatedBytes() - bytesBefore) / KB;
        double dbCpuMillis = (readDbCpuMicros(jdbcTemplate) - cpuBefore) / 1000.0;
        if (!actual.equals(expected)) {
            throw new IllegalStateException(name + " 결과가 정답과 다릅니다.");
        }
        return new Sample(millis, allocatedKb, dbCpuMillis);
    }

    private long readDecryptions() {
        jdbcTemplate.execute("select pg_stat_force_next_flush()");
        return jdbcTemplate.queryForObject(
                "select coalesce(sum(calls), 0) from pg_stat_user_functions where funcname = 'pgp_sym_decrypt'",
                Long.class);
    }

    static long readDbCpuMicros(JdbcTemplate jdbcTemplate) {
        String stat = jdbcTemplate.queryForObject("select pg_read_file('/sys/fs/cgroup/cpu.stat')", String.class);
        return Arrays.stream(stat.split("\n"))
                .filter(line -> line.startsWith("usage_usec "))
                .mapToLong(line -> Long.parseLong(line.substring("usage_usec ".length()).trim()))
                .findFirst()
                .orElseThrow();
    }

    static double percentile(double[] values, int percent) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[(int) Math.ceil(sorted.length * percent / 100.0) - 1];
    }

    record Condition(String name, AgeGroup ageGroup, LocalDate today) {

        List<BirthRange> birthRanges() {
            return List.of(ageGroup.toBirthRange(today));
        }
    }

    private record Sample(double millis, double allocatedKb, double dbCpuMillis) {
    }
}
