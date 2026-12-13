CREATE TABLE email_otp_challenges (
    id BIGINT NOT NULL AUTO_INCREMENT,
    email VARCHAR(254) NOT NULL,
    code_hash VARCHAR(100) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    last_sent_at DATETIME(6) NOT NULL,
    rate_window_started_at DATETIME(6) NOT NULL,
    send_count INT NOT NULL,
    failed_attempts INT NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_email_otp_challenges_email UNIQUE (email)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_email_otp_rate_window ON email_otp_challenges (rate_window_started_at);

ALTER TABLE users MODIFY password_hash VARCHAR(100) NULL;
