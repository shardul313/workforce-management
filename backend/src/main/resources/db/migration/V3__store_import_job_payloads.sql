CREATE TABLE import_job_payloads (
    job_id bigint PRIMARY KEY REFERENCES import_jobs(id) ON DELETE CASCADE,
    content bytea NOT NULL CHECK (octet_length(content) BETWEEN 1 AND 1048576)
);