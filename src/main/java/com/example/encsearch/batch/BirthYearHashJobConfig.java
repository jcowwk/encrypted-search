package com.example.encsearch.batch;

import com.example.encsearch.crypto.AesCipher;
import com.example.encsearch.crypto.BirthYearHasher;
import java.time.LocalDate;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.Step;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.database.JdbcBatchItemWriter;
import org.springframework.batch.item.database.JdbcPagingItemReader;
import org.springframework.batch.item.database.Order;
import org.springframework.batch.item.database.builder.JdbcBatchItemWriterBuilder;
import org.springframework.batch.item.database.builder.JdbcPagingItemReaderBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
public class BirthYearHashJobConfig {

    private static final int CHUNK_SIZE = 1000;

    @Bean
    Job birthYearHashJob(JobRepository jobRepository, Step birthYearHashStep) {
        return new JobBuilder("birthYearHashJob", jobRepository)
                .start(birthYearHashStep)
                .build();
    }

    @Bean
    Step birthYearHashStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            JdbcPagingItemReader<EncryptedBirthDate> birthDateReader,
            JdbcBatchItemWriter<HashedBirthYear> birthYearWriter,
            AesCipher aesCipher,
            BirthYearHasher birthYearHasher) {
        return new StepBuilder("birthYearHashStep", jobRepository)
                .<EncryptedBirthDate, HashedBirthYear>chunk(CHUNK_SIZE, transactionManager)
                .reader(birthDateReader)
                .processor(encrypted -> {
                    LocalDate birthDate = LocalDate.parse(aesCipher.decrypt(encrypted.birthDateEnc()));
                    return new HashedBirthYear(encrypted.id(), birthYearHasher.hash(birthDate.getYear()));
                })
                .writer(birthYearWriter)
                .build();
    }

    @Bean
    JdbcPagingItemReader<EncryptedBirthDate> birthDateReader(DataSource dataSource) {
        return new JdbcPagingItemReaderBuilder<EncryptedBirthDate>()
                .name("birthDateReader")
                .dataSource(dataSource)
                .selectClause("select id, birth_date_enc")
                .fromClause("from member_aes")
                .sortKeys(Map.of("id", Order.ASCENDING))
                .pageSize(CHUNK_SIZE)
                .rowMapper((rs, rowNum) -> new EncryptedBirthDate(rs.getLong("id"), rs.getBytes("birth_date_enc")))
                .build();
    }

    @Bean
    JdbcBatchItemWriter<HashedBirthYear> birthYearWriter(DataSource dataSource) {
        return new JdbcBatchItemWriterBuilder<HashedBirthYear>()
                .dataSource(dataSource)
                .sql("update member_aes set birth_year_hmac = ? where id = ?")
                .itemPreparedStatementSetter((hashed, ps) -> {
                    ps.setBytes(1, hashed.birthYearHmac());
                    ps.setLong(2, hashed.id());
                })
                .build();
    }

    record EncryptedBirthDate(long id, byte[] birthDateEnc) {
    }

    record HashedBirthYear(long id, byte[] birthYearHmac) {
    }
}
