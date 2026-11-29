-- 階段 S9（卡 9.3）：日結（docs/plan/01-PLAN.md §4.2、S9）。
-- 同一天可多筆，最新為準（依 id 遞增，最大者為最新）；報表模組唯一的寫入。
CREATE TABLE day_close (
    id             BIGINT         NOT NULL AUTO_INCREMENT,
    business_date  DATE           NOT NULL,
    reserve_fund   DECIMAL(12, 2) NOT NULL,
    cash_received  DECIMAL(12, 2) NOT NULL,
    expected_cash  DECIMAL(12, 2) NOT NULL,
    counted_cash   DECIMAL(12, 2) NOT NULL,
    difference     DECIMAL(12, 2) NOT NULL,
    employee_id    BIGINT         NOT NULL,
    closed_at      DATETIME(6)    NOT NULL,
    PRIMARY KEY (id),
    INDEX idx_day_close_date (business_date)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
