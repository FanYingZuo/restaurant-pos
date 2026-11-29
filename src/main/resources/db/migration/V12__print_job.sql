-- 階段 S11（卡 11.1）：列印工作（outbox）（docs/plan/01-PLAN.md §4.2、S11）。
-- content 存完整內容（含 QR 網址的 token，重印需要）；列印問題 API 不回傳此欄。
-- 工作者依「待列印且到了下次嘗試時間」依建立順序（id）取出。
CREATE TABLE print_job (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    job_type         VARCHAR(16)  NOT NULL,
    target           VARCHAR(16)  NOT NULL,
    content          TEXT         NOT NULL,
    status           VARCHAR(16)  NOT NULL,
    attempts         INT          NOT NULL,
    next_attempt_at  DATETIME(6)  NULL,
    last_error       VARCHAR(255) NULL,
    source           VARCHAR(16)  NOT NULL,
    related_id       BIGINT       NULL,
    created_at       DATETIME(6)  NOT NULL,
    printed_at       DATETIME(6)  NULL,
    PRIMARY KEY (id),
    INDEX idx_print_job_due (status, next_attempt_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
