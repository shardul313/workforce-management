package com.workforce.bulkimport.repository;

import com.workforce.bulkimport.dto.ImportModels.*;
import com.workforce.common.enums.ImportStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;

@Repository
@RequiredArgsConstructor
public class ImportRepository {
    private static final RowMapper<Job> JOB = (rs, row) -> {
        OffsetDateTime started = rs.getObject("started_at", OffsetDateTime.class);
        OffsetDateTime completed = rs.getObject("completed_at", OffsetDateTime.class);
        Instant created = rs.getObject("created_at", OffsetDateTime.class).toInstant();
        return new Job(rs.getLong("id"), rs.getString("original_filename"), ImportStatus.valueOf(rs.getString("status")),
                rs.getInt("total_rows"), rs.getInt("processed_rows"), rs.getInt("successful_rows"),
                rs.getInt("failed_rows"), rs.getString("error_message"), created,
                started == null ? null : started.toInstant(), completed == null ? null : completed.toInstant());
    };
    private final JdbcTemplate jdbc;
    public record Claim(Long id, Long uploader, ImportStatus status) {}
    public record JobRow(Long id, String data) {}
    public record Staged(int rowNumber, String data) {}

    public Long enqueue(Long uploader, String filename, byte[] source) {
        Long id = jdbc.queryForObject("""
                INSERT INTO import_jobs(uploaded_by, original_filename, storage_key)
                VALUES (?, ?, ?) RETURNING id
                """, Long.class, uploader, filename, UUID.randomUUID().toString());
        jdbc.update("INSERT INTO import_job_payloads(job_id, content) VALUES (?, ?)", id, source);
        return id;
    }

    public Optional<Job> find(Long uploader, Long id) {
        return jdbc.query("SELECT * FROM import_jobs WHERE uploaded_by = ? AND id = ?", JOB, uploader, id)
                .stream().findFirst();
    }

    public Page<Job> list(Long uploader, Pageable page) {
        long total = Objects.requireNonNull(jdbc.queryForObject(
                "SELECT count(*) FROM import_jobs WHERE uploaded_by = ?", Long.class, uploader));
        var jobs = jdbc.query("""
                SELECT * FROM import_jobs WHERE uploaded_by = ? ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?
                """, JOB, uploader, page.getPageSize(), page.getOffset());
        return new PageImpl<>(jobs, page, total);
    }

    public Page<RowError> errors(Long id, Pageable page) {
        long total = Objects.requireNonNull(jdbc.queryForObject(
                "SELECT count(*) FROM import_errors WHERE job_id = ?", Long.class, id));
        var errors = jdbc.query("""
                SELECT r.row_number, e.error_code, e.error_reason
                FROM import_errors e JOIN import_job_rows r ON r.id = e.job_row_id
                WHERE e.job_id = ? ORDER BY r.row_number, e.id LIMIT ? OFFSET ?
                """, (rs, row) -> new RowError(rs.getInt(1), rs.getString(2), rs.getString(3)),
                id, page.getPageSize(), page.getOffset());
        return new PageImpl<>(errors, page, total);
    }

    public Optional<Claim> claim() {
        return jdbc.query("""
                SELECT id, uploaded_by, status FROM import_jobs WHERE status IN ('QUEUED', 'PROCESSING')
                ORDER BY created_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (rs, row) -> new Claim(rs.getLong(1), rs.getLong(2), ImportStatus.valueOf(rs.getString(3))))
                .stream().findFirst();
    }

    public Optional<byte[]> payload(Long id) {
        return jdbc.query("SELECT content FROM import_job_payloads WHERE job_id = ?",
                (rs, row) -> rs.getBytes(1), id).stream().findFirst();
    }

    public void stage(Long id, List<Staged> rows) {
        String sql = """
                INSERT INTO import_job_rows(job_id, row_number, original_data) VALUES (?, ?, CAST(? AS jsonb))
                """;
        int batchSize = 200;
        for (int start = 0; start < rows.size(); start += batchSize) {
            var arguments = rows.subList(start, Math.min(start + batchSize, rows.size())).stream()
                    .map(row -> new Object[]{id, row.rowNumber(), row.data()})
                    .toList();
            jdbc.batchUpdate(sql, arguments);
        }
        jdbc.update("""
                UPDATE import_jobs SET status = 'PROCESSING', total_rows = ?, started_at = now() WHERE id = ?
                """, rows.size(), id);
        discardPayload(id);
    }

    public void failJob(Long id, String message) {
        jdbc.update("""
                UPDATE import_jobs SET status = 'FAILED', error_message = ?, completed_at = now() WHERE id = ?
                """, message, id);
        discardPayload(id);
    }

    private void discardPayload(Long id) {
        jdbc.update("DELETE FROM import_job_payloads WHERE job_id = ?", id);
    }

    public Optional<JobRow> nextRow(Long job) {
        return jdbc.query("""
                SELECT id, original_data FROM import_job_rows WHERE job_id = ? AND status = 'PENDING'
                ORDER BY row_number LIMIT 1
                """, (rs, row) -> new JobRow(rs.getLong(1), rs.getString(2)), job).stream().findFirst();
    }

    public void recordSuccess(Long job, Long row, Long employee) {
        int updated = jdbc.update("""
                UPDATE import_job_rows SET status = 'SUCCESS', imported_employee_id = ?, processed_at = now()
                WHERE id = ? AND job_id = ? AND status = 'PENDING'
                """, employee, row, job);
        if (updated != 1) {
            throw new IllegalStateException("Import row was already processed");
        }
        increment(job, 1, 0);
    }

    public void recordFailure(Long job, Long row, String code, String reason) {
        boolean processing = jdbc.query("""
                SELECT status FROM import_jobs WHERE id = ? FOR UPDATE
                """, (rs, index) -> "PROCESSING".equals(rs.getString(1)), job).stream().findFirst().orElse(false);
        if (!processing) {
            return;
        }
        int updated = jdbc.update("""
                UPDATE import_job_rows SET status = 'FAILED', processed_at = now()
                WHERE id = ? AND job_id = ? AND status = 'PENDING'
                """, row, job);
        if (updated == 1) {
            jdbc.update("""
                    INSERT INTO import_errors(job_id, job_row_id, error_code, error_reason) VALUES (?, ?, ?, ?)
                    """, job, row, code, reason);
            increment(job, 0, 1);
        }
    }

    private void increment(Long job, int success, int failure) {
        jdbc.update("""
                UPDATE import_jobs SET successful_rows = successful_rows + ?, failed_rows = failed_rows + ?,
                    status = CASE WHEN processed_rows + 1 < total_rows THEN 'PROCESSING'
                                  WHEN failed_rows + ? > 0 THEN 'COMPLETED_WITH_ERRORS' ELSE 'COMPLETED' END,
                    completed_at = CASE WHEN processed_rows + 1 = total_rows THEN now() ELSE NULL END
                WHERE id = ?
                """, success, failure, failure, job);
    }
}