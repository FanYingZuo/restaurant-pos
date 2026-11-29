-- 階段 S7（卡 7.3）：帳單、帳單明細、帳單費用（docs/plan/01-PLAN.md §4.2、S7）。
-- 同一用餐紀錄同時只有一張有效帳單（結帳中或已完成）：active_session_id 只在有效時有值，唯一索引保證。
-- 已放棄與已作廢的帳單保留（active_session_id 清為 NULL）。帳單的用餐紀錄參照索引依 §4.3 屬「後補」，不在此建立。
CREATE TABLE checkout (
    id                  BIGINT         NOT NULL AUTO_INCREMENT,
    session_id          BIGINT         NOT NULL,
    active_session_id   BIGINT         NULL,
    business_date       DATE           NOT NULL,
    status              VARCHAR(16)    NOT NULL,
    subtotal            DECIMAL(12, 2) NOT NULL,
    discount            DECIMAL(12, 2) NOT NULL,
    total               DECIMAL(12, 2) NOT NULL,
    created_at          DATETIME(6)    NOT NULL,
    completed_at        DATETIME(6)    NULL,
    ended_at            DATETIME(6)    NULL,
    void_reason         VARCHAR(255)   NULL,
    voided_by_employee  BIGINT         NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_checkout_active UNIQUE (active_session_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 帳單明細：建立帳單時的品項快照（不設唯一，作廢後可重結）。
CREATE TABLE checkout_line (
    id             BIGINT         NOT NULL AUTO_INCREMENT,
    checkout_id    BIGINT         NOT NULL,
    order_item_id  BIGINT         NOT NULL,
    name           VARCHAR(80)    NOT NULL,
    quantity       INT            NOT NULL,
    unit_price     DECIMAL(12, 2) NOT NULL,
    line_total     DECIMAL(12, 2) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_checkout_line_checkout (checkout_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 帳單費用：服務費（名稱、費率、金額）；服務費關閉時不建立。
CREATE TABLE checkout_charge (
    id           BIGINT         NOT NULL AUTO_INCREMENT,
    checkout_id  BIGINT         NOT NULL,
    name         VARCHAR(50)    NOT NULL,
    rate         DECIMAL(6, 4)  NOT NULL,
    amount       DECIMAL(12, 2) NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_checkout_charge_checkout (checkout_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
