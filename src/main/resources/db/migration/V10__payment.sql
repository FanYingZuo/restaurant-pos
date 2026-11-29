-- 階段 S7（卡 7.4）：付款（docs/plan/01-PLAN.md §4.2、§4.6、S7）。
-- 同一帳單內付款鍵唯一（冪等）。付款的付款方式索引依 §4.3 屬「後補」，不在此建立。
CREATE TABLE payment (
    id                   BIGINT         NOT NULL AUTO_INCREMENT,
    checkout_id          BIGINT         NOT NULL,
    payment_key          VARCHAR(64)    NOT NULL,
    method_code          VARCHAR(16)    NOT NULL,
    received_amount      DECIMAL(12, 2) NOT NULL,
    applied_amount       DECIMAL(12, 2) NOT NULL,
    change_amount        DECIMAL(12, 2) NOT NULL,
    status               VARCHAR(16)    NOT NULL,
    created_at           DATETIME(6)    NOT NULL,
    ended_at             DATETIME(6)    NULL,
    refund_reason        VARCHAR(255)   NULL,
    refunded_by_employee BIGINT         NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_key UNIQUE (checkout_id, payment_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
