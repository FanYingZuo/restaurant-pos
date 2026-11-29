-- 階段 S7（卡 7.2）：付款方式（docs/plan/01-PLAN.md §4.2、S7「付款方式擴充」）。
-- 代碼唯一；啟用旗標與排序可由資料調整；種子只有現金（CASH）。
-- 帳單、付款相關資料表由卡 7.3、7.4 各自以後續遷移檔新增。
CREATE TABLE payment_method (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    code          VARCHAR(16) NOT NULL,
    name          VARCHAR(20) NOT NULL,
    enabled       BOOLEAN     NOT NULL,
    display_order INT         NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_payment_method_code UNIQUE (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

INSERT INTO payment_method (code, name, enabled, display_order) VALUES ('CASH', '現金', TRUE, 1);
