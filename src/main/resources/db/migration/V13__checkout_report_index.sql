-- 健檢 P2-3（D6）：今日概況、日結現金與營業額報表都依營業日查詢 checkout，
-- 沒有索引時是全表掃描，耗時隨歷史資料增加。只新增索引，不改資料表與資料。
CREATE INDEX idx_checkout_business_date ON checkout (business_date, status);
