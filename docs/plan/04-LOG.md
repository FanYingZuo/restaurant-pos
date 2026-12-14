# 對話紀錄與待決問題

> 本檔是歷史，不是規格；規格以 `01-PLAN.md`（規格說明書 v1）為準。
> 規則：每次對話結束加一筆，**最新的在最上面**；只記結論，不貼程式碼或對話原文；不得出現任何機密值（見 `03-BOUNDARIES.md` 第 3 節）。

## 目前狀態

- 規格：**規格說明書 v1（2026-11-26）**，四份文件 01-PLAN／02-TODO／03-BOUNDARIES／04-LOG。
- 實作：**S0～S9、S11 完成；S10 的 10.1、10.2 完成，10.3 待使用者手動驗收（docs/acceptance-s10.md）。前端 12.1 完成（畫面已確認）。S12 前端骨架完成；13.1～13.7 完成（待試用）。95/108 張卡（後端只差 10.3）。後端測試 850/850（12-14，含六項健檢修正與看板小計）、前端 Vitest 302/302。API 合約 1.3.0。**
- 待決：#7（付款方式清單 API 歸屬，使用者已口頭指定歸 7.2，「決定」欄待填）。
  - 已結案：#1（HTTP 狀態對照）、#2（列印重試等待）、#3（建置工具）、#4（套件根名稱 `restaurant_pos`）。
- 開工前（使用者）：git commit 留起點 → 四份文件放進 `docs/plan/`、舊文件移 `docs/archive/` → 建立 `CLAUDE.md` → 確認 Docker 可執行、JDK 17 可用。
- 下一張卡：**13.8**（管理：員工、出勤更正、稽核紀錄）；使用者要求功能先行、邊用邊改；**10.3** 仍待使用者手動驗收。前端卡逐張列計畫、等確認。
- 架構健檢（2026-12-11 起）：使用者規則為 P0、P1 與核准的 P2 修完之前，不開始 13.7 之後的卡。已完成：提交成果（P0-1、P0-2）、P2-1、P2-7、基準量測 M1～M6（雙連線見待決 #31）。12-14 經使用者同意，套用了 P1-2、待決 #31 的修正（選項 A′）、待決 #30 的測試資源改法（P2-8）、待決 #27 的時區還原、待決 #28 的選項 A 與 V13 索引（D6），完整測試 846/846。這些待決的「決定」欄仍待使用者填寫；待決 #32 另需決定 01-PLAN §4.3 要不要補上 V13 的索引。12-14 依使用者同意：專案搬到 `C:\dev\restaurant-pos`（P0-3；OneDrive 舊資料夾只當備份）、建立 `.wslconfig`（P0-4，WSL 記憶體上限 3 GB）、看板小計 API（P1-1，方案 A，合約 1.3.0）。**P0、P1 與核准的 P2 都已完成，13.7 不再被健檢擋住。** KDS 殘留品項規則（D12）等其餘決策仍待使用者決定（決策 D1～D13，內容在專案根目錄的 `ENGINEERING_PROGRESS_REPORT.md`，未納入版控）。
- 2026-11-29 起使用者授權連續做到前端之前（S11 結束），每階段 commit＋push；步驟 2 計畫不逐張等確認，AI 草擬的決定逐條記在各卡「決定」欄供事後審。

---

## 格式

```
## YYYY-MM-DD　卡 X.Y 標題（或：討論主題）
- 做了：一兩句
- 動到的程式碼：路徑（新增／修改／刪除），沒動程式寫「無（文件卡）」
- 決定：寫到哪（01-PLAN §x／02-TODO）
- 待決：#N（沒有寫「無」）
- 測試：本卡 N／N、全部 N／N（文件卡省略）
- 下一步：
```

---

## 2026-12-14　卡 13.7 報表與日結（畫面待使用者試用）
- 做了：使用者回覆「計畫確認」；回報後回「好」，並要求 commit、push 與 Docker 驗證。新增報表頁（導覽列「報表」，`/reports`）：今日總覽（含重新整理）、營業額報表（每日＋合計）、日結（試算免 PIN；存檔用共用 PIN 對話框，成功後顯示紀錄編號、存檔時間與經手人）、工時報表（日／週／月分組、員工篩選、「含已更正」標示、異常清單）。
- 動到的程式碼：frontend/src/pos/reports/（新增：reports.ts、reports.test.ts、ReportsPage.vue、RevenueReport.vue、DayClosePanel.vue、WorkHoursReport.vue）；pos/routes.ts、pos/routes.test.ts、pos/App.vue（修改）。後端與 API 合約未修改。
- 決定：計畫中經使用者確認——員工篩選的選項取自未篩選的工時報表（含異常清單），篩選後不變；日期預設為今日總覽回傳的營業日，讀不到則留空；存檔前須先試算，輸入改變後須重新試算；92 天上限由後端檢查、畫面只提示；存檔結果不明時提示重新試算後再存（同一天可存多筆、以最新為準）；金額寫法 `$1234`，差額顯示「多／短／相符」。實作時 AI 草擬——三個區塊用分頁切換，切換時保留輸入與結果；存檔成功後清掉試算結果，再存一筆須重新試算；查詢失敗時清掉舊結果（工時報表保留員工選項）；日期預設只在欄位空白時帶入；試算結果另列營業日、備用金、實點現金。
- 待決：無。
- 驗證：前端型別、查詢參數與後端回應的 record 逐欄核對一致（異常清單的後端類別名為 AnomalyRecord，欄位與合約的 ShiftRecord 相同）。真實後端（拋棄式資料庫、暫存副本）：照前端的路徑與本文呼叫四個 API 共 14 次，狀態碼都符合預期，回應逐欄比對前端型別 0 問題；確認營業額沒有資料的日子回 0、92 天可查、93 天與起訖顛倒回「日期範圍不合法」。再把錄下的回應交給前端程式重播 5／5 通過（今日總覽、營業額、試算、PIN 錯誤留在對話框、存檔、未來日期、日／週／月分組、員工篩選、找不到員工）。畫面未由 AI 在瀏覽器操作。
- 測試：本卡 Vitest 19／19（報表邏輯 18＋頁面路徑 1）；前端全部 302／302；vue-tsc 通過；打包成功。暫存副本的驗證（不進版控）：後端錄製 1／1、前端重播 5／5。後端未修改（上次 850／850）。
- 下一步：使用者試用報表頁；13.8（管理：員工、出勤更正、稽核紀錄）先列計畫、等確認。

## 2026-12-14　健檢 P1-1（方案 A）：看板小計 API，合約升 1.3.0
- 做了：使用者 12-14 選方案 A，並同意修改合約與 01-PLAN。
  - 桌位看板改成一次查詢所有使用中桌的小計，不再每桌各查一次用餐詳情。這推翻了 S1 凍結合約時「每桌各呼叫一次、不新增看板摘要 API」的決定（f98e65b）。
  - 規格：01-PLAN S5 加「看板小計」一條；§6 加 D-36（已確認）。
  - 合約升 1.3.0：
    - 新增 listSessionSubtotals（GET /api/pos/sessions/subtotals?ids=…，order 標籤）與 SessionSubtotal。
    - listTables 的說明與 screens-pos P2 的小計列，改成指向新 API。
    - openapi.yaml 以 merge.sh 重新產生：路徑 72 → 73、操作 85 → 86；$ref 全部找得到，operationId 不重複。
  - 後端：只動 order 模組，table 模組不變。用一次聚合查詢，把正式單未取消品項的單價×數量依用餐紀錄加總。
  - 前端：loadSubtotals 改成每 100 桌一個請求；一批失敗只影響那一批，和原本「取不到的桌不列」相同。BoardPage.vue 不用改。
- 動到的程式碼：
  - 後端（修改）：order/OrderController.java（sessionSubtotals、MAX_SUBTOTAL_IDS）、order/OrderDtos.java（SessionSubtotal）、order/OrderItemRepository.java（sumLiveFormalBySession）、order/SessionDetailService.java（subtotals）。
  - 後端（新增）：src/test/java/restaurant_pos/order/SessionSubtotalsTest.java，4 個測試。
  - 前端（修改）：pos/tables/tables.ts（SUBTOTAL_BATCH）、pos/types.ts（SessionSubtotal）、pos/tables/tables.test.ts。
  - 文件：01-PLAN；docs/contract 的 00-common、30-table、40-order、openapi.yaml、screens-pos.md。
- 決定：使用者核准的是方案 A 的路徑、回應形式與算法。以下細節是 AI 草擬，供事後審：
  1. ids 以逗號分隔，1～100 個（重複的也計數），上限比照分頁 size 的最大值 100。缺少、空白、不是整數、有空項目或超過 100 個，都回既有的 VALIDATION_ERROR，沒有新增錯誤碼。
  2. 每個編號回一筆；重複的只回一次；依編號遞增。
  3. 不檢查用餐紀錄是否存在、也不看狀態：不存在或沒有品項的編號，小計為 0，所以不必呼叫 table 模組。用餐詳情對不存在的編號仍回 404。
  4. 前端在超過 100 桌時分批送出。
  5. tables.test.ts 裡驗證「每桌各呼叫一次」的測試，依核准的規格變更改寫成新行為（1 個換成 3 個），不是為了讓測試通過而改。
- 待決：無新增。
- 測試：
  - 先紅後綠：新測試 4 個在實作前全部失敗（路徑落到 /sessions/{sessionId}，回 400），實作後 4/4。
  - 全部後端 850/850（73 個類別，0 失敗、0 錯誤、0 略過，3 分 40 秒）；前端 Vitest 283/283、vue-tsc 通過。
  - 監看：WSL 上限生效，Docker VM 總記憶體 2.84 GiB。完整測試期間可用記憶體最低 698 MB、平均 1,066 MB；vmmem 最高 1,323 MB；測試 JVM 最高 660 MB。
  - 量測（暫存副本、MockMvc、同一份資料比較新舊作法；量測程式不提交）：
    - 20 桌：舊 22 個請求、145 次 SQL、307.6 ms → 新 3 個請求、7 次 SQL、31.2 ms。
    - 40 桌：舊 42 個請求、285 次 SQL、557.2 ms → 新 3 個請求、7 次 SQL、40.7 ms。
    - 新作法在 5～40 桌都是固定 7 次 SQL；各情境新舊作法的小計完全相同。耗時是開發機上伺服器端依序執行的時間。
  - 證據在 D: 備份區的 2026-12-14_p1-1-board（8 個檔案，SHA256 已驗證）。
- 下一步：P0、P1 與核准的 P2 都已完成，可以開始 13.7；它是前端卡，要先列計畫，等使用者確認。其餘待決（#24～#26、#29、#32、D12 等）不擋 13.7。

## 2026-12-14　健檢 P0-3、P0-4：專案搬到 C:\dev\restaurant-pos，建立 .wslconfig
- 做了：使用者 12-14 回覆「三項都做，看板用方案 A」。這筆記 P0-4（D3）與 P0-3（D2）；看板（P1-1，D5）另記。
  - P0-4：建立 %USERPROFILE%\.wslconfig，原本沒有這個檔案。設定 [wsl2] memory=3GB；[experimental] autoMemoryReclaim=dropCache（這個 WSL 版本的預設值，明寫出來）。
    - 依據：完整測試時 Docker VM 最高約 1.6～2.1 GB（含 kd80）。
    - 執行 wsl --shutdown 讓設定生效。當時只有 docker-desktop 一個發行版，而且已經停止。
  - P0-3：從 GitHub clone 到 C:\dev\restaurant-pos（core.autocrlf=false）。
    - 與舊資料夾是同一個 commit（c504fae）、同一棵樹，git fsck 通過，檔案都是 LF。
    - repo 層級的 user.name／user.email 沿用舊資料夾。
    - 從舊資料夾複製：frontend/node_modules、未追蹤的 ENGINEERING_PROGRESS_REPORT.md、Claude 的專案記憶。
  - data/images 是空的，沒有圖片要搬。logs/ 與 .github/modernize（VS Code 擴充套件的工作資料夾）只留在舊資料夾。
  - 舊資料夾 C:\Users\qaz11\OneDrive\Desktop\restaurant-pso 保留一兩週當備份，之後由使用者刪除；之後的工作都在新資料夾。
- 動到的程式碼：無。
- 決定：依使用者同意（D2、D3）。
- 待決：無。
- 測試：新資料夾：前端 Vitest 281/281、vue-tsc 通過、後端全量編譯通過。WSL 的記憶體上限，要等下次啟動 Docker 時驗證。
- 下一步：P1-1 看板（方案 A）。

## 2026-12-14　健檢 P2-1 量測：裝置驗證的 UPDATE、列鎖與延遲（只量測、不改程式）
- 做了：補做 P2-1 的延遲與吞吐量實測。兩份全新 clone：after 是目前的程式；before 只在副本裡反向套用 P2-1，每個請求都送 UPDATE。量測類別只放在暫存副本，不提交。
  - 做法：同一台 POS 裝置對 GET /api/pos/payment-methods 送請求。暖機後 3 輪，每輪依序：連續 1,000 個、8 條執行緒同時 1,000 個、20 條執行緒同時 1,000 個。依 after、before、after、before 的順序各跑 2 次。測試時鐘固定，所有請求都在同一分鐘內。
  - 結果（第 2、3 輪平均，每種版本 4 個樣本）：
    - UPDATE：每 1,000 個請求 1,000 → 0 次。
    - 列鎖等待：連續時兩者都是 0；同時 8 條 560 → 0 次，同時 20 條 795 → 0 次（等待合計 860 → 0 ms、2,750 → 0 ms）。
    - 吞吐量：連續 121 → 134 req/s（+11%），同時 8 條 432 → 463（+7%），同時 20 條 448 → 533（+19%）。
    - p50 延遲：7.68 → 6.87 ms、17.43 → 15.96 ms、41.34 → 34.35 ms。
    - 全部請求都回 200；兩種版本每個請求都是 2 次 SELECT。
  - 判讀：UPDATE 與列鎖等待是計數器的確定值。延遲與吞吐的改善方向在三種情境都一致，但單輪變異大。這些是開發機測試環境的數值（MySQL 在 Docker 內），正式機的絕對值會不同。
  - kd80 的 2 個容器隨 Docker 自動執行，我沒有動它們；量測後以 docker desktop stop 關閉 Docker。
- 動到的程式碼：無。量測程式、原始結果與摘要在 D: 備份區的 2026-12-14_p2-1-measure（6 個檔案，SHA256 已驗證）。
- 決定：無。
- 待決：無新增。
- 測試：量測類別 4 次都是 1／1。
- 下一步：其餘健檢項目都需要使用者決定（D5、#32、P2-6 是否算 P1、D2／D3、D12 等）。

## 2026-12-14　健檢：六項套用後的完整測試
- 做了：六項（#31 A′、P1-2、P2-8、#27、#28 A、V13）都套用到 main 後，在暫存區以 git -c core.autocrlf=false clone 出全新副本，跑完整後端測試。套用後的程式與 12-13 驗證過的合併補丁完全相同（不計 index 行）。
  - 結果：846/846，72 個類別，0 失敗、0 錯誤、0 略過，3 分 50 秒。只建立 1 個 MySQL 測試容器；72 份報告的 JVM 時區都是台北。
  - 監看：可用記憶體最低 532 MB，Docker VM 最高 1,612 MB，測試 JVM 最高 654 MB，未中止。
  - kd80 的 2 個容器隨 Docker 自動啟動並照常執行，我沒有動它們；測試後以 docker desktop stop 關閉 Docker。
- 動到的程式碼：無（只記錄結果、更新「目前狀態」）。證據在 D: 備份區的 2026-12-14_apply-verification（6 個檔案，SHA256 已驗證）。
- 決定：無。
- 待決：#27、#28、#30、#31、#32 的「決定」欄留給使用者填；#32 另需決定 01-PLAN §4.3 要不要補上這個索引。
- 測試：完整後端 846/846。
- 下一步：推送到 GitHub main。13.7 之後的卡仍要等 D5（P1-1 看板）等決定。

## 2026-12-14　健檢 P2-3 套用：V13 為 checkout 加營業日索引（D6）
- 做了：六項中的第 6 項，依使用者 12-14 的同意套用 12-13 試做的補丁。補丁的 SHA256 與 D: 備份區的副本相同。新增 V13 遷移檔，只有一行 CREATE INDEX，建立 checkout 的（營業日，狀態）索引，不改資料表與資料；新增 MigrationV13Test。
  - 注意：V13 一旦在正式資料庫執行過就不能再修改，之後要調整只能再加新的遷移檔。下次啟動後端時，Flyway 會自動套用 V13（12-13 的升級驗證：3 年資料約 0.77 秒）。
- 動到的程式碼：src/main/resources/db/migration/V13__checkout_report_index.sql（新增）；src/test/java/restaurant_pos/shared/MigrationV13Test.java（新增）。
- 決定：依使用者同意套用。01-PLAN §4.3 的「索引後補」清單要不要補上這個索引（待決 #32 的 A 或 B）仍由使用者決定，01-PLAN 由使用者修改；#32 的「決定」欄留空。
- 待決：#32（決定欄留空）。
- 測試：編譯通過。完整測試在六項都套用後一起跑。
- 下一步：啟動 Docker 跑完整測試，通過後推送。

## 2026-12-14　健檢 #28 套用：刪除依賴 Spring 載入順序的那一行斷言（選項 A）
- 做了：六項中的第 5 項，依使用者 12-14 的同意套用 12-13 試做的補丁。補丁的 SHA256 與 D: 備份區的副本相同。刪除 QrTicketAndFilePortTest 中「print.log 記錄器不進 pos.log 與主控台」那一行斷言。同一件事由 LogRotationTest 的「print_log記錄器不進pos_log」在 Spring 載入的日誌設定下斷言，涵蓋範圍不變。
- 動到的程式碼：src/test/java/restaurant_pos/print/QrTicketAndFilePortTest.java（修改，−1）。
- 決定：依使用者同意套用；這會刪除已確認測試的一行斷言（03-BOUNDARIES §5），所以只在使用者同意後執行。待決 #28 的「決定」欄留給使用者填。
- 待決：#28（決定欄留空）。
- 測試：在專案上單獨執行這個類別 3／3 通過（原本 3 個中有 1 個失敗）。完整測試在六項都套用後一起跑。
- 下一步：套用 V13 索引。

## 2026-12-14　健檢 #27 套用：時區測試跑完後還原時區（N2）
- 做了：六項中的第 4 項，依使用者 12-14 的同意套用 12-13 試做的補丁。補丁的 SHA256 與 D: 備份區的副本相同。TimeZoneRoundTripTest 加上 @AfterAll，全部測完後把 JVM 時區還原成類別載入前的時區，不再把台北時區留給之後的測試。斷言不動。
- 動到的程式碼：src/test/java/restaurant_pos/shared/TimeZoneRoundTripTest.java（修改，+7）。
- 決定：依使用者同意套用；待決 #27 的「決定」欄留給使用者填。
- 待決：#27（決定欄留空）。
- 測試：編譯通過。完整測試在六項都套用後一起跑。
- 下一步：套用 #28 選項 A。

## 2026-12-14　健檢 P2-8 套用：測試改用共用 MySQL 容器（待決 #30 選項 A）
- 做了：六項中的第 3 項，依使用者 12-14 的同意套用 12-13 試做的補丁。補丁的 SHA256 與 D: 備份區的副本相同，內容與試做一致。只改測試與測試資源：
  - MigrationV1Test、TimeZoneRoundTripTest 不再自備 MySQL 容器，改在共用容器裡各自建立全新的空資料庫（新增 SharedMySql）。斷言一行不動，MigrationV1Test 仍從空資料庫開始跑 migration。
  - 新增 src/test/resources/spring.properties，把 Spring 測試 context 快取上限設為 2。
  - 資料庫帳密在執行時才向容器取得，程式碼裡沒有任何帳密值。
- 動到的程式碼：src/test/java/restaurant_pos/shared/MigrationV1Test.java、TimeZoneRoundTripTest.java（修改）；src/test/java/restaurant_pos/support/SharedMySql.java、src/test/resources/spring.properties（新增）。
- 決定：依使用者同意套用；待決 #30 的「決定」欄留給使用者填。
- 待決：#30（決定欄留空）。
- 測試：編譯通過。完整測試在六項都套用後一起跑。
- 下一步：套用 #27。

## 2026-12-14　健檢 P1-2 套用：KDS 清單改在 SQL 裡篩選
- 做了：六項中的第 2 項，依使用者 12-14 的同意套用 12-12 試做的補丁。補丁的 SHA256 與 D: 備份區的副本相同，疊在 #31 之上可以乾淨套用。廚房清單先向 table 模組取會列出的用餐紀錄編號（使用中，或今天已結束），再在品項查詢加上 session_id IN 條件，前幾個營業日留下的品項不再載入。onBoard() 保留作安全網，營業日只算一次。
- 動到的程式碼：src/main/java/restaurant_pos/order/KitchenQueryService.java、OrderItemRepository.java（修改）；src/main/java/restaurant_pos/table/TableSessionRepository.java、TableSessionService.java（修改）；src/test/java/restaurant_pos/kds/KitchenListResidualTest.java（新增）。
- 決定：依使用者同意套用（跨 order、table 模組）。
- 待決：無。
- 測試：編譯通過。完整測試在六項都套用後一起跑。
- 下一步：套用 P2-8。

## 2026-12-14　健檢 #31 套用：一個請求只佔一條連線（選項 A′）
- 做了：12-14 我問「是否推送 B～O、並依序套用六個試做補丁」，使用者回覆「繼續阿」，我視為同意。B～O 已推送（GitHub main 為 0a72a05）。這是六項中的第 1 項：套用 12-12 試做的補丁，補丁的 SHA256 與 D: 備份區的副本相同，內容與試做一致。
  - order：KitchenQueryService 的 findOnBoard、findOnBoardByOrder 由 REQUIRES_NEW 改為 SUPPORTS。提交後的推播沿用原交易仍綁定的連線讀取，不另開交易。
  - table：帳單號改用 INSERT … ON DUPLICATE KEY UPDATE 加 SELECT … FOR UPDATE，在呼叫者的交易裡完成建立與遞增；刪除 DailySequenceInitializer，原檔可從 git 歷史找回。
- 動到的程式碼：src/main/java/restaurant_pos/order/KitchenQueryService.java（修改）；src/main/java/restaurant_pos/table/DailySequence.java、DailySequenceRepository.java、DailySequenceService.java（修改）、DailySequenceInitializer.java（刪除）；src/test/java/restaurant_pos/order/SingleConnectionPoolTest.java（新增）。
- 決定：依使用者同意套用；待決 #31 的「決定」欄留給使用者填。
- 待決：#31（決定欄留空）。
- 測試：編譯通過。完整測試在六項都套用後一起跑，結果另記一筆。
- 下一步：套用 P1-2。

## 2026-12-13　健檢：六個試做補丁合併驗證與 #28 選項 A 試做（暫存副本，未套用）
- 做了：把 #31（選項 A′）、P1-2、P2-8、#27、#28 選項 A、V13 六個補丁依序套用到目前的 HEAD，跑完整測試。沒有改專案的程式與測試。
  - 六個補丁依序都能乾淨套用。合併後完整測試 846/846（原有 839 個，加上 P1-2 的 2 個、#31 的 3 個、V13 的 2 個新測試），72 個類別，3 分 25 秒，只建立 1 個 MySQL 容器。
  - #28 選項 A：QrTicketAndFilePortTest 單獨執行時（沒有 Spring 載入日誌設定），在目前的 HEAD 上 3 個中有 1 個失敗，正是 additivity 那一行；刪除那一行後，單獨執行 3/3 通過。完整測試中，LogRotationTest 仍然斷言同一件事。
- 動到的程式碼：無。合併補丁、#28 選項 A 的補丁與證據在 D: 備份區的 2026-12-13_bundle-verification；合併補丁可以直接套用到目前的 HEAD。
- 決定：無。這六個補丁都要使用者同意才能套用。
- 待決：#28 補上試做結果；決定欄留空。
- 測試：同上。
- 下一步：使用者決定後，依序套用、各自 commit，最後跑一次完整測試再 push。

## 2026-12-13　健檢 P2-3 試做：V13 為 checkout 加營業日索引（暫存副本，未套用）
- 做了：依 P2-3 的計畫，在暫存副本新增 V13 遷移檔（只有一行 CREATE INDEX，建立 checkout 的（營業日，狀態）索引）與 MigrationV13Test。沒有改專案的程式與測試。
  - 先只加測試：2 個測試都失敗（沒有 V13、沒有索引）。加上 V13 後，連同 MigrationV1Test、S0AcceptanceTest 共 13/13 通過；完整測試 841/841（原有 839 個，加 2 個新測試）。
  - 升級驗證：把測試資料庫清空後只遷移到 V12，產生 3 年資料（checkout 109,500 列、order_item 657,000 列），再執行一般的遷移。結果只套用 V13，耗時 0.77 秒，各表筆數不變；再執行一次不會重跑。
  - 升級後不必手動 ANALYZE，以 checkout 為主的查詢就改用新索引：單日營業額 39 → 1.7 ms、日結現金 207 → 1.9 ms、30 天營業額報表（5 個查詢合計）239 → 65 ms。只有「取消品項數」不查 checkout，維持約 25 ms。
  - 發現：01-PLAN §4.3「索引後補」列出的 4 個索引不含 checkout 的（營業日，狀態）；其中「用餐紀錄的（營業日，狀態）」在 V6 已經以（狀態，營業日）建立。量測顯示報表與日結需要的是 checkout 的這一個，所以寫成待決 #32。
- 動到的程式碼：無。補丁與證據在 D: 備份區的 2026-12-13_d6-prototype。補丁只新增 2 個檔案，可以單獨套用到目前的 HEAD，和 P1-2、#31、P2-8、#27 的補丁沒有重疊的檔案。
- 決定：無。新增 migration 與規格的索引清單都需要使用者決定。
- 待決：新增 #32。
- 測試：同上。
- 下一步：使用者決定 D6（待決 #32）後再套用。

## 2026-12-13　健檢 #27 試做與 D9 合併驗證（暫存副本，未套用）
- 做了：依待決 #27 的選項 A，在 TimeZoneRoundTripTest 加上 @AfterAll，全部測完後還原 JVM 原本的時區。斷言不動，沒有改專案的程式與測試。
  - D9（「那兩個測試的容器和時區設定」）同時涵蓋 P2-8 與 #27，所以把兩個補丁一起套用到目前的 HEAD，並且只在暫存副本的 pom 把測試 JVM 的時區設為 UTC，再跑完整測試。
  - 結果：839/839 通過，69 份測試報告的 JVM 時區都是 UTC；MySQL 容器 1 個，執行中關閉 2 個用完的 context。台北時區下原本就全部通過，所以還原時區後，兩種時區都沒有測試暗中依賴台北時區。
  - #28：確認 LogRotationTest 的「print_log記錄器不進pos_log」在 Spring 載入的日誌設定下，斷言的正是 QrTicketAndFilePortTest 那一行，所以選項 A 不會減少涵蓋範圍。
  - 第一次要啟動 Docker 時，可用記憶體只有約 1.15 GB（VS Code 約 1.1 GB，加上 Windows Defender 與系統還原工作），依規則先不啟動；等了約 2 分鐘回到 1.8 GB 才執行。
- 動到的程式碼：無。#27 補丁與證據在 D: 備份區的 2026-12-13_d9-prototype；補丁可以單獨套用到目前的 HEAD，也可以疊在 P2-8 補丁之上。
- 決定：無。#27、#28、#30 都會修改已確認的測試，需要使用者同意。
- 待決：#27、#28 補上驗證結果；決定欄留空。
- 測試：同上。
- 下一步：使用者決定 D9（#27、#30）與 #28 後再套用。

## 2026-12-13　健檢 P2-8 試做：測試改用共用 MySQL 容器（暫存副本，未套用）
- 做了：依待決 #30 的選項 A 在暫存副本試做，沒有改專案的程式與測試。
  - MigrationV1Test、TimeZoneRoundTripTest 不再自備 MySQL 容器，改成在共用容器裡各自建立一個全新的空資料庫（新增測試輔助類別 SharedMySql）。斷言一行不動，MigrationV1Test 仍從空資料庫開始跑 migration。
  - 另外試了在 src/test/resources/spring.properties 設定 spring.test.context.cache.maxSize=2。
  - 順帶確認 P1-2 與 #31 的補丁可以一起套用，先套哪一個結果都相同；合併後的完整測試 844/844。
- 量測（三輪完整測試，每 5 秒記錄一次記憶體與容器數）：
  - 三輪都是 839/839 通過。
  - MySQL 容器：原本建立 3 個、同時最多 2 個，改後只有 1 個。原本第二個容器啟動時，Docker VM 的記憶體從約 1.06 GB 升到 1.47 GB；改後最高 0.82～1.04 GB。
  - 這兩個類別的耗時：19.4、21.5 秒 → 6.0、4.0 秒。總耗時 6 分 9 秒 → 5 分 18 秒（受系統狀態影響，只供參考）。
  - 加上快取上限 2：執行中關閉了 2 個用完的 context，沒有 context 需要重建。測試 JVM 工作集的最高值：原本 718 MB，只改容器 622 MB，再加上限 544 MB。
  - 加上限的那一輪是電腦剛從睡眠恢復後跑的，總耗時 6 分 7 秒；多出的時間分散在不相關的類別，屬於系統波動。
- 動到的程式碼：無。補丁與證據在 D: 備份區的 2026-12-13_p2-8-prototype。補丁只改測試與測試資源，可以和 P1-2、#31 的補丁一起套用。
- 決定：無。這會修改已確認測試的容器設定（不含斷言），需要使用者同意（待決 #30）。
- 待決：#30 補上試做結果；決定欄留空。
- 測試：同上。12-12 12:15 開始的第一次「加上限」執行，因為電腦在 12:16 進入睡眠而卡住；12-13 我停止自己啟動的兩個程序後重跑。
- 下一步：使用者決定 #30 後再套用。

## 2026-12-12　健檢 #31 試做：一個請求只佔一條連線（暫存副本，未套用）
- 做了：在暫存副本試做待決 #31 的修正，沒有改專案程式。
  - 先寫 SingleConnectionPoolTest（3 個；連線池只留 1 條、逾時 2 秒），檢查三件事：當天第一次開桌拿得到帳單號；送單後兩站收到新增推播；開始製作後收到更新推播。三個在原程式上都失敗：開桌回 500；送單與開始製作的 API 成功，但推播是空的。
  - 修改（選項 A′）：
    - order：KitchenQueryService 的 findOnBoard、findOnBoardByOrder 由 REQUIRES_NEW 改為 SUPPORTS。推播監聽器仍在提交後執行、自己重新讀取，只是沿用同一條連線，不另開交易。原註解說「原交易的資源仍綁定，不能加入」，實測可以加入：Spring 在提交後的回呼中仍綁定原連線，這時的查詢會直接使用它。Spring 文件說明，這時的資料存取不會再被提交，所以只能讀、不能寫。
    - table：帳單號改用一句 INSERT … ON DUPLICATE KEY UPDATE 加 SELECT … FOR UPDATE，在同一交易裡完成建立與遞增；刪除 DailySequenceInitializer。
  - 驗證：
    - 新測試 3／3；KDS、table 與模組依賴共 115／115；完整後端 842／842。
    - 診斷：把整套測試的連線池設成 1 條，842 個只有 1 個失敗，是 AuditEventPusherTest「需要獨立保留的稽核」。PIN 鎖定稽核刻意另開交易，是唯一還會用到第二條連線的地方。
    - 補丁可以乾淨套用到目前的 HEAD。
  - 量測（用 M6 同一套程式）：
    - 每種請求同時最多只佔 1 條連線；原本開桌、送單、開始製作各佔 2 條。
    - 同時送單 10～30 張：全部成功，最長 0.47 秒，推播全部收到。原本 10 張就全部卡 2.1 秒、推播遺失 4～6 成；超過 10 張時，多出的請求回 500。
    - 同時開 10、20 桌（含當天第一批）：全部成功，每輪帳單號都是 1～N、連續且不重複。原本 20 桌時只有 8～19 桌成功。
- 動到的程式碼：無。補丁與證據在 D: 備份區的 2026-12-12_p31-prototype。
- 決定：無。套用會改 order、table 模組，需要使用者同意。
- 待決：#31 補上選項 A′（標為建議），以及選項 A 的缺點；決定欄留空。
- 測試：同上。
- 下一步：使用者決定 #31 後再套用。

## 2026-12-12　健檢 P1-2 試做：KDS 清單改在 SQL 裡篩選（暫存副本，未套用）
- 做了：依 P1-2 的計畫在暫存副本試做，沒有改專案程式。
  - 先寫 KitchenListResidualTest（2 個）。「前幾天殘留的品項不列、也不載入」在原程式上失敗（載入 4 筆）；「今天已結束與使用中照常列出、殘留增加時查詢次數不變」在原程式上通過。
  - 修改：table 模組新增「廚房清單會列出的用餐紀錄編號」查詢（走 idx_table_session_status）；order 模組的廚房清單查詢加上 session_id IN 條件。onBoard() 保留作安全網；營業日在清單查詢中只算一次。
  - 驗證：新測試 2／2；KDS 相關與模組依賴共 58／58；完整後端 841／841，跑了兩次。補丁可以乾淨套用到目前的 HEAD。
  - 量測：殘留 0～20,000 筆時，清單一律只載入畫面上的 5 筆，耗時約 19～34 ms（原本 18～703 ms）；20,000 筆剛匯入、統計值還沒更新時，有一次是 104 ms。每次配置固定 0.97 MB（原本最多 263 MB）。SQL 從 7 次變成 8 次，仍然固定，也在 10 次上限內。
- 動到的程式碼：無。試做只在暫存副本；補丁與證據在 D: 備份區的 2026-12-12_p1-2-prototype。
- 決定：無。套用會修改 order 與 table 模組（KitchenQueryService、OrderItemRepository、TableSessionService、TableSessionRepository），屬於跨模組修改，需要使用者同意。
- 待決：無新增。
- 測試：同上。
- 下一步：使用者同意後套用補丁、跑完整測試並提交。

## 2026-12-12　健檢 M5：記憶體量測（只量測、不改程式）
- 做了：在暫存副本寫量測用測試（不提交），用 JVM 的「執行緒已配置位元組」量出每種請求在伺服器端配置的記憶體，並記錄測試 JVM 的 heap、執行緒與原生記憶體（NMT 只在暫存副本開啟）。
  - 每次請求配置：看板載入（20 桌）7.1 MB、送出訂單 1.4 MB、用餐詳情 0.3 MB。KDS 清單在殘留 0／5,000／20,000 筆時，分別配置 0.9／67／263 MB。
  - 測試 JVM：GC 後存活的資料約 60 MB，heap 上限 2 GB（預設為實體記憶體的 1/4）。做完上述請求後，行程工作集最高 841 MB，原生記憶體已使用 924 MB，其中 heap 618 MB。heap 是被大量的暫時配置撐大的，不是資料留著不放。
- 動到的程式碼：無（量測程式只在暫存副本）。
- 決定：無。數據供 P1-2、D3 與日後調整 -Xmx 參考。
- 待決：無新增。
- 測試：量測 1／1。
- 下一步：等待使用者決定。

## 2026-12-12　健檢 M6：資料庫連線量測（P2-6，只量測、不改程式）
- 做了：在暫存副本寫量測用測試（不提交）。先用包住連線池的計數器，量出每個請求同時占用幾條連線；再用真正的 HTTP 同時送出 5～30 個請求。連線池維持正式設定（未指定，即 Hikari 預設 10 條），只把取得連線的逾時從預設 30 秒縮短為 2 秒，以縮短量測時間。
  - 單一請求：開桌（每一桌都是，不只當天第一桌）、送出訂單、KDS 開始製作會同時占用 2 條；加入草稿、用餐詳情、KDS 清單、KDS 完成只占 1 條。
  - 同時送單：9 個以下全部正常。10 個時，3 次都是全部卡到逾時才完成，KDS 推播只收到 4～6 成。12～30 個時只有約 10 個成功，其餘回 500。
  - 同時開桌 20 桌：成功 8～19 桌，其餘回 500，其中 4 次是「帳單號流水列不存在」。
- 動到的程式碼：無（量測程式只在暫存副本）。
- 決定：無。
- 待決：#31。
- 測試：量測 1／1。
- 下一步：等待使用者決定 #31 與其他待決。

## 2026-12-12　健檢基準量測（M1～M4，只量測、不改程式）
- 做了：在暫存副本寫 3 個量測用測試（不提交），量測看板、報表、KDS；另在完整測試期間取樣記憶體。數字是測試環境（Docker 內的 MySQL、MockMvc）的實測值，正式環境需另外量測。詳細結果在 ENGINEERING_PROGRESS_REPORT.md §1.10，證據在 D: 備份區的 2026-12-12_measure-evidence。
  - M1 看板：每次載入 2＋N 個請求、5＋7N 次 SQL（N＝使用中桌數；20 桌時 22 個請求、145 次）。每桌詳情固定 7 次，不隨單數增加。
  - M2 報表（合成資料，每天 100 張帳單）：checkout 沒有日期索引，相關查詢都全表掃描，耗時隨歷史資料量增加。3 年資料時單日營業額 37 ms、日結現金 171 ms；在測試資料庫臨時加上 checkout(business_date, status) 後都約 1 ms，30 天營業額報表從 226 ms 降到 54 ms。
  - M3 KDS：SQL 固定 7 次，但前幾天殘留的待處理／製作中品項會全部載入，再由 Java 濾掉。殘留 0／2,000／20,000 筆時分別為 18／87／703 ms，清單內容不變。
  - M4：完整測試期間（kd80 照常執行）可用記憶體最低 475 MB，Docker VM 1.7～2.1 GB。
- 動到的程式碼：無（量測程式只在暫存副本）。
- 決定：無。數據供 D3、D5、D6、D12 與 P1-2 參考，都待使用者決定。
- 待決：無新增。
- 測試：量測 3／3；完整後端 839／839。
- 下一步：等待使用者決定。

## 2026-12-12　健檢 P2-7：列印問題清單只查摘要欄位
- 做了：先寫 PrintProblemsQueryTest（2 個）。特徵測試固定「重印成功後，原失敗工作仍列在清單、重印工作不列」，在原程式上通過；另一個檢查清單查詢不載入列印工作實體、11 個欄位值與資料表相同，在原程式上失敗（載入 2 筆）。PrintJobRepository.findProblems 改為 JPQL 建構式投影，只查摘要的 11 個欄位，不讀 content（TEXT，可能含顧客 token）；條件與排序不變。
- 動到的程式碼：src/main/java/restaurant_pos/shared/print/PrintJobRepository.java、PrintJobService.java（修改）；src/test/java/restaurant_pos/print/PrintProblemsQueryTest.java（新增）。
- 決定：無（行為不變；是否限制天數、分頁或排除已重印成功者見待決 #29）。
- 待決：無新增。
- 測試：本項 2／2；列印相關 24／24；完整後端 839／839（kd80 容器照常執行，可用記憶體最低 549 MB）。
- 下一步：其餘健檢項目多數待使用者決定（D1～D13、#27～#30）。

## 2026-12-12　健檢 P2-1：裝置驗證同一分鐘內不再送 UPDATE
- 做了：以 TDD 新增 DeviceAuthServiceTest（6 個，在原程式上 2 個失敗）；DeviceAuthService.authenticate 改為只在「尚無紀錄或紀錄早於當下分鐘」時才更新最後使用時間。同一台裝置同一分鐘內的第 2 個請求起少 1 次 SQL，也不再鎖裝置列；撤銷仍立即生效。
- 動到的程式碼：src/main/java/restaurant_pos/staff/device/DeviceAuthService.java（修改，+4／−1）；src/test/java/restaurant_pos/staff/DeviceAuthServiceTest.java（新增）。
- 決定：無（健檢計畫 P2-1，使用者授權實作）。
- 待決：無。
- 測試：本項 6／6；完整後端 837／837（12-12，含需要 Docker 的整合測試）。
- 下一步：健檢 P2-7（列印問題清單只查摘要欄位，行為不變）。

## 2026-12-12　完整後端測試，並提交免 PIN 變更與 S13 前端
- 做了：經使用者批准啟動 Docker，在隔離副本跑完整後端測試（內容為當時的工作目錄，含 #26 免 PIN 變更、5 個列印測試檔與 P2-1）。Docker 啟動時另一專案 kd80 的 2 個容器自動執行，經使用者同意先停止、測試後已啟動回來；之後依指示關閉 Docker。接著把未提交的工作分成兩個 commit：1af3eff（#26 免 PIN 變更：後端 4 檔、測試 12 檔、合約 1.2.0、01-PLAN、acceptance-s10，加上 5 個列印測試檔）、9dc5927（S13 卡 13.1～13.6 前端，以及 02-TODO、04-LOG）。提交內容沒有修改。
- 動到的程式碼：無（只提交）。
- 決定：提交分組依健檢計畫；S13 直接提交到 main，標明部分完成。
- 待決：#24～#26 的「決定」欄仍待使用者填寫；#28 仍成立（Qr 測試在全套中通過，單獨執行仍失敗）。
- 測試：完整後端 68 個類別 837／837，0 失敗、0 錯誤、0 略過（4 分 25 秒；與 12-02 相比只多了 DeviceAuthServiceTest 的 6 個；WARN／ERROR 都來自刻意測試錯誤路徑的測試）。全新 clone 套用 1af3eff 的內容後，主程式 207 檔、測試 90 檔編譯通過，不需 Docker 的 12 個類別 125 個測試只有已知的 1 個失敗（#28）。前端 Vitest 281／281、vue-tsc 通過、打包成功。
- 下一步：提交 P2-1。

## 2026-12-12　修正：.gitignore 誤排除列印模組，補提交主程式（e6a2b37）
- 做了：.gitignore 的 logs/、data/、images/、print/ 改為只比對專案根目錄；補提交 S11 列印模組主程式 9 檔（內容不變）。先在全新 clone 證實原本的 main 無法編譯，再驗證修正後可以編譯；依使用者指示 push 到 GitHub。
- 動到的程式碼：.gitignore（修改）；src/main/java/restaurant_pos/shared/print/（9 檔，新加入版控）。
- 決定：使用者選擇只提交主程式；5 個列印測試檔依賴 #26 的改動，跟免 PIN 變更一起提交。
- 待決：無新增。
- 測試：全新 clone 中主程式 207 檔、測試 85 檔編譯通過；不需 Docker 的 11 個類別 122／122。
- 下一步：完整後端測試。

## 2026-12-12　架構與效能健檢（12-11 起；分析與備份）
- 做了：使用者反映記憶體不足、速度慢，要求先診斷再優化。完成靜態健檢，以及現況、根因、方案分析，列出 P0～P3 問題、量測項目與修復順序；自主執行前先把工作目錄完整備份到 D:（已驗證）。P2-7、P2-8、N2 只寫計畫。
- 動到的程式碼：無。
- 決定：使用者規則：P0、P1 與核准的 P2 修完之前，不開始 13.7 之後的卡。
- 待決：#27～#30（新增）；另有健檢決策 D1～D13 待使用者回覆（內容在專案根目錄的 ENGINEERING_PROGRESS_REPORT.md，未納入版控）。
- 下一步：提交成果（P0-1、P0-2），再依核准的項目修正。

## 2026-12-02　變更：取消品項／整單／開桌、改服務費免 PIN（待決 #26）
- 做了：使用者回覆「確認」「整單也免」「後續再補不是理由」。四項改免 PIN；取消理由改為點選「客人取消」「抱怨補償」，其他選項之後再增加；服務費按一下即切換。免 PIN 後這四項不記操作員工；服務費與取消開桌的稽核仍記裝置。作廢、退回付款、結束不收費、日結存檔、打卡、解鎖仍需 PIN。
- 動到的程式碼：後端 order/OrderController.java、order/OrderEditService.java、table/TableSessionController.java、table/TableSessionService.java（修改，資料表不變）；前端 sessions/detail.ts、SessionPage.vue（修改）、ReasonDialog.vue（新增）；相關後端與前端測試（修改：移除或改寫只檢查舊 PIN 規則的情境）。
- 決定：使用者授權修改 01-PLAN（模組依賴、§4.4 認證表、S4、S5、驗收步驟、前端畫面表、D-3）、API 合約升 1.2.0、screens-pos、docs/acceptance-s10.md。理由選項寫在前端，後端仍接受 1～255 字文字。
- 待決：#26（使用者已回覆：三項與取消整單皆免 PIN；「決定」欄待使用者填）。
- 測試：改測試後先確認在舊程式上失敗；修改後後端 831／831（少 2 項為已不存在的 PIN 鎖定等情境）、前端 Vitest 281／281、打包成功。畫面待使用者試用。
- 下一步：使用者重新配對後試用。

## 2026-12-02　修正：POS 用餐詳情、點餐、結帳畫面進不去（卡 13.4～13.6）
- 做了：使用者試用回報不能點。原因是頁面路徑字串少了一個反斜線，用餐紀錄編號比對不到，三個畫面都被導回桌位首頁。已修正；原本的測試沒有涵蓋頁面路徑。開桌後同桌重複開桌被拒是同一原因造成。
- 動到的程式碼：frontend/src/pos/routes.ts、routes.test.ts（新增）；pos/main.ts（修改）。後端未修改。
- 決定（AI 草擬）：頁面路徑搬到獨立檔案才能測試。
- 待決：無。
- 測試：先確認新測試重現錯誤（5 項失敗），修正後前端 Vitest 282／282；打包成功。畫面待使用者重新整理後確認。
- 下一步：使用者繼續試用。

## 2026-12-01　卡 13.6 結帳（畫面待使用者試用）
- 做了：使用者指示「繼續結帳」。開始結帳、帳單明細、快速金額、現金部分付款、付款紀錄、退回付款、放棄（二次確認）、收據預覽、作廢（二次確認＋理由＋PIN）、待重新結帳的結束不收費。
- 動到的程式碼：frontend/src/pos/checkout/（新增，含測試）；shared/api/requestKey.ts（匯出 outcomeUnknown）、pos/main.ts、sessions/SessionPage.vue（修改）。後端未修改。
- 決定（AI 草擬）：進入結帳頁不自動開始結帳，只在確定結帳中時呼叫開始結帳 API 取回原帳單；付款鍵以「帳單＋目前付款紀錄筆數」區分操作；結果不明且帳單已不在結帳中時保留帳單並提示以相同金額重送確認；帳單金額變動後清空實收欄位。
- 待決：#25（沒有查詢已完成帳單的 API）。作廢暫時只能在付款完成的畫面操作，畫面已註明。重印收據屬 S16，同樣受影響。
- 驗證：真實後端（拋棄式資料庫）確認草稿未送出拒絕、開始與取回帳單、部分付款、同鍵重送、有付款不可放棄、退回、放棄、重新開始、收據、付清找零、作廢後占桌重開；結束不收費未在真實後端驗證（只有自動測試）。畫面未由 AI 在瀏覽器操作。
- 測試：前端 Vitest 274／274；打包成功。後端本次未修改（上次 833／833）。
- 下一步：使用者試用回饋與 #25 決定；之後 13.7 報表與日結。

## 2026-12-01　待決 #24：使用者選 A
- 做了：使用者回覆「a」：待重新結帳時，畫面維持停用取消品項與整單（目前畫面已是如此）。後端與合約不變。
- 動到的程式碼：無。
- 決定：選項 A（使用者回覆）。待決表「決定」欄待使用者填。
- 待決：#24（已回覆）。
- 下一步：等使用者指示後做 13.6。

## 2026-12-01　卡 13.5 用餐詳情（畫面待使用者試用）
- 做了：使用者回「好」。各批訂單與品項狀態、取消理由、修改品項、訂單備註、取消品項／整單／開桌（理由＋PIN）、修改人數、服務費開關（PIN）、小計；不可操作時停用並說明。需 PIN 的對話框做成共用元件。
- 動到的程式碼：frontend/src/pos/sessions/（detail.ts 與測試新增、SessionPage.vue 改寫）、shared/pin/PinActionDialog.vue（新增）。後端未修改。
- 決定（AI 草擬）：PIN 錯誤或鎖定時留在對話框，其他錯誤關閉對話框並重新載入；理由填寫後才顯示 PIN 鍵盤；菜單已移除的品項不能修改；取消開桌成功回桌位看板。
- 待決：#24（待重新結帳時取消操作是否停用）。畫面暫依畫面清單停用。
- 現況：查詢試用環境，沒有任何配對、開桌、送單或打卡紀錄；12.3 起的畫面都尚未實際試用。
- 驗證：真實後端（拋棄式資料庫）確認修改、版本不符、訂單備註、人數、服務費、有品項時取消開桌被拒、取消品項、取消整單、取消開桌；畫面未由 AI 在瀏覽器操作。
- 測試：前端 Vitest 247／247；打包成功。後端本次未修改（上次 833／833）。
- 下一步：使用者試用回饋；之後 13.6 結帳。

## 2026-12-01　卡 13.4 點餐（畫面待使用者試用）
- 做了：使用者指示「繼續點餐」。分類與品項、選項對話框（依群組限制）、備註、草稿新增／修改／刪除、訂單備註、送出；不可售與不可點餐時停用並說明。
- 動到的程式碼：frontend/src/pos/ordering/（新增，含測試）；pos/main.ts、sessions/SessionPage.vue（修改）。後端未修改。
- 決定（AI 草擬）：送出用的冪等鍵由整個 App 共用，離開點餐頁再回來重送仍沿用；重播結果提示先檢查草稿；任何操作失敗後重新向伺服器取菜單與草稿；只顯示上架分類；單選群組點另一項直接替換；草稿合計為各品項小計相加（只供顯示）。
- 現況：試用環境仍沒有任何配對成功紀錄（重啟前查詢），12.3、13.1～13.3 畫面尚未實際試用。
- 驗證：真實後端（拋棄式資料庫、示範桌位與菜單以 SQL 寫入）確認菜單欄位、缺必選錯誤、草稿新增／取代／刪除、送出、重播、空草稿、送出後明細；畫面未由 AI 在瀏覽器操作。
- 待決：無新增。
- 測試：前端 Vitest 227／227；打包成功。後端本次未修改（上次 833／833）。
- 下一步：使用者試用回饋；之後 13.5 用餐詳情。

## 2026-12-01　卡 13.1～13.3 打卡、桌位看板、開桌與 QR（畫面待使用者試用）
- 做了：POS 導覽列；打卡頁（先查詢、下一步按鈕亮、今日班次與警告）；桌位看板（三種形狀、兩指與按鈕縮放、帳單號與小計、待重新結帳清單）；開桌對話框與 QR 顯示。點使用中桌進入簡易用餐頁（桌號、帳單號、人數、小計、QR），完整內容留 13.5。POS 首頁改為桌位看板。
- 動到的程式碼：frontend/src/pos/（clock、tables、sessions、types.ts 新增；App.vue、main.ts 修改）、shared/ui/（新增）。後端未修改。
- 決定（AI 草擬）：打卡的 PIN 只留在該次流程記憶體，按「完成」或離開頁面清除；開桌失敗除格式錯誤外都重新載入看板；單桌小計取不到顯示「…」；看板初次依寬度縮小、不放大；時間顯示為台北時間。
- 更正：先前 12.3 紀錄的「使用者已回好」不代表畫面已驗收；當時臨時資料庫沒有任何配對成功的裝置。12.3 畫面與本次一併待試用確認。
- 注意：畫面清單通則的 CONCURRENT_MODIFICATION 提示為「資料已被他人更新，請重新操作」，12.2 確認的對照為「資料已被更新，請重新操作」，兩者用字不同，待使用者指定。
- 驗證：真實後端（拋棄式資料庫、示範桌位以 SQL 直接寫入）確認打卡、桌位、開桌、重複開桌、用餐詳情、QR 圖片的回應欄位與前端一致；畫面未由 AI 在瀏覽器操作。
- 待決：無新增。
- 測試：前端 Vitest 193／193；打包成功。後端本次未修改（上次 833／833）。
- 下一步：使用者試用回饋；之後 13.4 點餐。

## 2026-12-01　卡 12.4 PIN 輸入元件、管理者解鎖 ＋ S12 完成
- 做了：使用者對 12.3 回「好」，指示前端先做出功能讓其使用、邊做邊改、美觀之後再做（不再逐張等計畫確認；缺規格、新依賴、改後端仍停下）。PIN 鍵盤元件、解鎖狀態（只存記憶體）、解鎖閘門元件；離開管控頁面、換解鎖功能、關閉分頁即釋放。
- 動到的程式碼：frontend/src/shared/pin/、shared/unlock/（新增，含測試）；shared/api/client.ts（加 keepalive）、shared/device/deviceApp.ts、pos 與 kds 的 main.ts（修改）。
- 決定（AI 草擬）：同時只持有一個功能的憑證；解鎖途中離開時，晚到的憑證立刻釋放；受管控請求回 FORBIDDEN 即回解鎖畫面。
- 待決：無。
- 保密：PIN 只在元件記憶體、畫面只顯示圓點、送出即清除；解鎖憑證只存記憶體。
- 驗證：目前還沒有管控頁面可操作，畫面由 13.8 起的管理頁一併驗收。
- 測試：前端 Vitest 165／165、後端 833／833；打包成功。
- 下一步：S13。

## 2026-12-01　卡 12.3 裝置配對頁（使用者已回「好」）
- 做了：POS／廚房共用配對頁與首頁；憑證分開存本機儲存；未配對或收到 DEVICE_TOKEN_INVALID 回配對頁；首頁讀一次資料檢查連線；開發代理可用 POS_DEV_BACKEND 指定本機後端。
- 動到的程式碼：frontend/src/shared/device/（deviceStore、pairing、deviceApp、PairPage.vue、HomePage.vue、testStorage 與三個測試，新增）；build/backendTarget 與測試（新增）；pos、kds 的 main.ts、App.vue，vite.config.ts，package.json、lock 檔（修改）；docs/operations.md。清單外：testStorage.ts（測試輔助）。後端未修改。
- 決定（使用者同意）：新依賴 vue-router；開發用環境變數 POS_DEV_BACKEND。AI 草擬：本機儲存鍵 restaurantpos.device.pos／kds；格式損壞的憑證視為未配對；回應資料缺漏的配對錯誤沒有追蹤編號（API 用戶端不回傳成功回應的編號）。
- 驗證：真實後端（拋棄式資料庫、後端 18080、經開發代理）以 curl 等效程式確認配對、帶憑證讀取、無效憑證 401、追蹤編號回傳並可在 pos.log 查到；配對碼與憑證未輸出。畫面未由 AI 在瀏覽器操作。
- 待決：無新增。
- 保密：憑證只存本機儲存與請求標頭，不顯示、不寫主控台；配對碼只在送出時使用；測試只用假值。
- 測試：本卡 Vitest 59／59、前端全部 139／139、後端全部 833／833；型別檢查與打包成功。
- 下一步：使用者畫面驗收後回「好」。

## 2026-12-01　卡 12.2 共用 API 用戶端（使用者已回「好」）
- 做了：使用者對 12.0 回「好」、12.2 照建議。API 用戶端（依路徑帶裝置／顧客／解鎖憑證、只接受本系統相對路徑、不跟隨重新導向、不自動重送）、77 個錯誤碼中文提示、冪等鍵管理、每次送出帶新的 X-Request-Id，錯誤物件與主控台帶追蹤編號。
- 動到的程式碼：frontend/src/shared/api/errors.ts、client.ts、requestKey.ts 與三個測試（新增）。後端未修改。
- 決定（使用者確認「照建議」）：結果不明（斷線、非約定回應、INTERNAL_ERROR、CONCURRENT_MODIFICATION）重送沿用冪等鍵；成功或明確拒絕後換新鍵；鍵只存記憶體；用 crypto.getRandomValues 產生。AI 草擬：不認得的錯誤碼與非 API 例外也視為結果不明；追蹤編號與冪等鍵用同一個產生函式（每次呼叫產生新值）；不合法路徑丟一般例外且不送出。
- 待決：無。
- 保密：憑證只依路徑放進標頭；錯誤物件不保存請求、回應原文與原始例外；主控台只記追蹤編號、方法、不含查詢字串的路徑、錯誤碼；測試只用假值。
- 測試：本卡 Vitest 63／63、前端全部 80／80、後端全部 833／833；型別檢查與打包成功。尚未接真實後端實測。
- 下一步：使用者回「好」後做 12.3。

## 2026-12-01　卡 12.0 追蹤編號與請求摘要日誌（使用者已回「好」）
- 做了：安全過濾鏈之前的過濾器取得或產生 X-Request-Id，放進回應標頭與日誌環境；每個 /api 請求一行摘要；主控台與 pos.log 加追蹤編號欄位；操作文件加查詢方式。
- 動到的程式碼：shared/trace/RequestIdFilter、RequestTraceConfig（新增）；shared/error/GlobalExceptionHandler、shared/security/SecurityErrorWriter、logback-spring.xml、docs/operations.md（修改）；測試 shared/RequestTraceTest（新增）。原有測試未修改。
- 決定（AI 草擬）：後端產生值為 32 字十六進位；耗時以 System.nanoTime 量測（只量時間長度，不當業務時間）；例外越過錯誤處理時摘要記 500；裝置類型不符時摘要的裝置欄為 -。
- 待決：無新增。
- 保密：摘要不含查詢字串、標頭、請求與回應內容；用戶端不合格式的編號不寫日誌；測試只用假值。
- 測試：本卡 23／23、後端全部 833／833、前端 Vitest 17／17。
- 下一步：使用者回「好」後做 12.2（加入前端送追蹤編號的情境）。

## 2026-12-01　追蹤編號 X-Request-Id：規格與合約更新
- 做了：使用者提出追蹤編號需求，回覆「同意，照建議」並授權修改規格、合約與新增卡 12.0（待決 #23）。01-PLAN §4.4 加追蹤編號條目；合約片段 00-common 加說明、版本 1.1.0 並重新合併；02-TODO 新增卡 12.0（總數 108）。
- 動到的程式碼：無（文件）。
- 決定：寫入 01-PLAN §4.4（內容同待決 #23 建議選項）。
- 待決：#23（使用者已同意建議選項，「決定」欄待使用者填）。
- 下一步：卡 12.0 列計畫；之後 12.2（計畫與換鍵規則仍待確認）。

## 2026-12-01　卡 12.1 畫面驗收通過
- 做了：使用者在本機瀏覽器確認 POS、廚房、顧客三個頁面都正常顯示（取代下一筆的「畫面待確認」）。
- 動到的程式碼：無。
- 決定：無。
- 待決：無。
- 下一步：12.2 列計畫。

## 2026-12-01　卡 12.1 前端專案、三前端路徑、Vitest（畫面待使用者確認）
- 做了：使用者指示開始前端（卡 10.3 尚未手動驗收）。frontend/ 單一 Vite 專案、POS／廚房／顧客三個入口（只顯示名稱）；子路徑改寫到對應入口；開發與預覽伺服器代理 /api、/ws；操作文件加前端段落。
- 動到的程式碼：frontend/（新增：package.json、package-lock.json、vite.config.ts、tsconfig.json、env.d.ts、build/entryRewrite.ts 與測試、三個入口 index.html、src/{pos,kds,customer}/main.ts 與 App.vue）；.gitignore、docs/operations.md（修改）。後端程式未修改。
- 決定（使用者確認計畫與新依賴）：vue；開發依賴 vite、@vitejs/plugin-vue、typescript、vue-tsc、vitest、@types/node（版本以 lock 檔固定）。AI 草擬：入口頁加 referrer no-referrer；開發伺服器預設只開本機。
- 驗證：型別檢查與打包成功；開發伺服器上各入口與子路徑回正確頁面、/other 與 /posx 回 404；代理呼叫需裝置憑證的 API 得 401。本機 8080 被另一專案的容器佔用，代理驗證時後端改用 18080、以暫存設定只換代理目標（已刪除），用拋棄式資料庫；未在瀏覽器實際算繪畫面。
- 待決：無。
- 測試：本卡 Vitest 17／17、後端全部 810／810。
- 下一步：使用者確認畫面並回「好」；之後 12.2。10.3 仍待驗收。

## 2026-11-29　卡 11.7 S11 驗收
- 做了：S11AcceptanceTest：依 S10 流程（開桌、批次 2 小菜、批次 3 取消、結帳付清）產生 QR 單、K1／K2 廚房單、取消單、收據，經列印工作者後全部已列印；假列印設為失敗後重印收據，第一次失敗、5 秒後重試成功。確認 S11 只新增檔案，第一部分業務程式未修改（唯一修改為 src/test/resources/application.properties 停用排程）。
- 動到的程式碼：src/test/java/restaurant_pos/print/S11AcceptanceTest.java（新增）。
- 決定：S10 的 EndToEndTest 是已確認測試，不修改；S11 驗收另寫一個類別走相同流程。
- 待決：無。
- 測試：本卡 1／1、全部 810／810。
- 下一步：使用者驗收 10.3；S12 等指示。

## 2026-11-29　卡 11.6 列印問題 API、重印 API
- 做了：GET /api/pos/print/problems（失敗＋等待超過 30 秒仍未列印，不回內容）；POST /api/pos/print/jobs/{id}/reprint（新工作、原工作保留、內容相同）；POST /api/pos/sessions/{id}/reprint-qr（不換 token，非使用中 SESSION_NOT_OPEN）；POST /api/pos/checkouts/{id}/reprint-receipt（以收據純函式重新產生）。
- 動到的程式碼：shared/print PrintJobService、PrintController；table 模組 TablePrintService、TablePrintController；checkout 模組 CheckoutPrintService（皆新增）；測試 PrintWorkerAndApiTest（新增，與 11.4 共用）。
- 決定（AI 草擬）：「等待超過 30 秒」以建立時間計；重印工作來源為 REPRINT；重印收據不限帳單狀態（合約只列 404）；列印問題依 id 排序。
- 待決：無。
- 測試：本卡 7／7。
- 下一步：11.7。

## 2026-11-29　卡 11.5 PrintPort 檔案實作
- 做了：FilePrintPort 寫入 logback 記錄器 restaurant_pos.print.file（logs/print.log，依日與 50 MB 輪替、附時間），每筆附類型與目標，token 遮蔽為 #t=****。
- 動到的程式碼：shared/print PrintPort、FilePrintPort（新增）；測試 QrTicketAndFilePortTest（新增，與 11.2 共用）、support/FakePrintPort（新增，@Primary 記憶體假列印，可設前 N 次失敗）。
- 決定（AI 草擬）：遮蔽規則為「#t= 之後到空白為止」全部換成 ****；錯誤摘要也先遮蔽再存。
- 待決：無。
- 保密：print.log 與錯誤摘要不含 token；print_job.content 存完整內容；測試對內容只做遮蔽後比對或布林判斷。
- 測試：本卡 2／2。
- 下一步：11.6。

## 2026-11-29　卡 11.4 列印工作者與重試
- 做了：PrintWorker.runOnce（待列印且到時間、依 id 順序；成功已列印；失敗次數 +1、記摘要、等待 5／15／30／60 秒；滿 print.retry.max 次標失敗；不擋後面工作）；PrintWorkerScheduler 依 print.poll.seconds 於上一輪結束後排下一輪。
- 動到的程式碼：shared/print PrintWorker、PrintWorkerScheduler（新增）；src/test/resources/application.properties（加 restaurantpos.print.worker.enabled=false）；測試 PrintWorkerAndApiTest。
- 決定（AI 草擬，待使用者審）：新增設定鍵 restaurantpos.print.worker.enabled（環境設定，預設 true，只供測試停用排程以「手動觸發」，01-PLAN S11「測試」）——規格沒列此鍵，記錄供審；嘗試上限設定小於 5 時等待表照用，超過 4 次失敗用 60 秒。
- 待決：無。
- 測試：本卡 4／4。
- 下一步：11.5。

## 2026-11-29　卡 11.3 列印監聽器（五種事件）
- 做了：提交前（BEFORE_COMMIT）監聽器：用餐開始 → QR 單（table 模組 TablePrintService）；訂單送出 → 依站別廚房單、品項修改 → 修改單、品項取消 → 取消單（order 模組 OrderPrintListener，用 5.10 TicketFormatter）；結帳完成 → 收據（checkout 模組 CheckoutPrintService，用 7.9 收據文字）。
- 動到的程式碼：上述三個新檔；測試 PrintListenerTest（新增）。
- 決定（AI 草擬）：監聽器放在發佈事件的模組（§4.7「監聽器可放接收者模組」，shared 不能依賴業務模組）；QR 單與收據目標 RECEIPT、廚房類為站別；related_id：QR＝用餐紀錄、廚房／修改／取消＝訂單、收據＝帳單；廚房單表頭時間＝送出時間、修改單＝修改當下、取消單＝取消時間（台北 HH:mm）；取消整單每項一張取消單。
- 待決：無。
- 測試：本卡 10／10（含監聽器失敗整筆回滾、內容建立時固定）。
- 下一步：11.4。

## 2026-11-29　卡 11.2 QR 單內容純函式
- 做了：table 模組 QrTicketFormatter：分隔線、桌號、帳單號、開桌時間（台北到分鐘，由呼叫端格式化）、提示、最後一行為網址。
- 動到的程式碼：src/main/java/restaurant_pos/table/QrTicketFormatter.java（新增）；測試 QrTicketAndFilePortTest。
- 決定（AI 草擬）：版面見類別註解；時間格式 yyyy-MM-dd HH:mm。
- 待決：無。
- 測試：本卡 1／1。
- 下一步：11.3。

## 2026-11-29　卡 11.1 print_job 遷移檔與實體
- 做了：V12 建 print_job（類型、目標、內容 TEXT、狀態、嘗試次數、下次嘗試時間、最後錯誤、來源、相關編號、建立與列印時間）；PrintJob 實體、PrintEnums、PrintJobRepository。
- 動到的程式碼：src/main/resources/db/migration/V12__print_job.sql；shared/print PrintJob、PrintEnums、PrintJobRepository（新增）。
- 決定（AI 草擬）：新建工作的下次嘗試時間＝建立時間；索引（status, next_attempt_at）；實體 toString 與 DTO 都不含內容。
- 待決：無。
- 測試：併入 11.3、11.6 的測試。
- 下一步：11.2。

## 2026-11-29　卡 10.3 Swagger 手動驗收清單（文件卡，驗收待使用者）
- 做了：新增 docs/acceptance-s10.md：事前準備（步驟 1～4）、步驟 5～12 的 Swagger 操作與預期、第一部分驗收勾選。卡 10.3 **未打勾**，等使用者手動走完並回「好」。
- 動到的程式碼：無（文件卡）；docs/acceptance-s10.md（新增）。
- 決定：步驟 6 的顧客 token 由使用者以手機掃 QR 取得、只在本機填入 Swagger，清單不寫任何機密值。
- 待決：無。
- 下一步：使用者驗收；同時依授權繼續 S11。

## 2026-11-29　卡 10.2 端到端測試：步驟 9～16
- 做了：同一測試方法接續步驟 9～16：已完成小菜改／取消失敗、批次 3 以 PIN 取消、結帳 400／40／440 與快速金額、付 200 再 500（找零 260）桌位空桌與收據、營業額報表、日結差額 0、作廢後重新結帳與作廢數 1、B 下班與工時報表一筆完整班次（480 分）。
- 動到的程式碼：src/test/java/restaurant_pos/EndToEndTest.java。
- 決定：無。
- 待決：無。
- 測試：本卡隨同 10.1 的 1 個測試方法通過；全部 785／785。
- 下一步：10.3。

## 2026-11-29　卡 10.1 端到端測試：步驟 1～8
- 做了：EndToEndTest（單一測試方法依序走完，因測試基底每個測試前清空資料）：首次啟動配對碼配對 POS、解鎖後配對 KDS、新增員工 B 上班、建立 A1、建立菜單、開桌（帳單號 001、QR 圖片）、顧客 token 送單（K1 清單 1 筆）、服務員出單批次 2（K2 清單 1 筆）、廚房開始與完成。
- 動到的程式碼：src/test/java/restaurant_pos/EndToEndTest.java（新增）。
- 決定（AI 草擬）：首位店長以測試固定資料直接建立（首次啟動的店長 PIN 只印主控台，S2 已另測）；首次啟動配對碼以擷取主控台取得、顧客 token 以讀 DB 模擬掃 QR，兩者都不進斷言訊息。
- 待決：無。
- 測試：1／1。
- 下一步：10.2。

## 2026-11-29　卡 9.4 工時報表 ＋ S9 驗收
- 做了：GET /api/pos/reports/work-hours：依日／週（週一起）／月分組、可依員工篩選；只計完整班次（每班次分鐘捨去後加總，SQL 聚合到員工×營業日）；已更正標示；異常清單（上班未打卡、下班未打卡）；停用員工名稱仍顯示。S0～S9 全部測試通過。
- 動到的程式碼：report 模組 ReportRules.periodOf、ReportQueries、ReportService.workHours、ReportController；測試 DayCloseAndWorkHoursTest（新增，與 9.3 共用）。
- 決定（AI 草擬）：期間起訖裁切到查詢範圍；只列有資料的期間（不補空期間）；員工列依員工編號排序；「下班未打卡」＝開著且班次營業日早於今天（與 S2 一致），今天上班中不列為異常；範圍上限沿用 92 個營業日；名稱經 staff 模組 EmployeeNames 批次取得。
- 待決：無。
- 測試：本卡 7／7、全部 784／784。
- 下一步：S10。

## 2026-11-29　卡 9.3 日結預覽與存檔
- 做了：V11 建 day_close；GET /api/pos/reports/day-close/preview（免 PIN）、POST /api/pos/reports/day-close（PIN，201）；預覽與存檔共用 ReportRules.dayClose。
- 動到的程式碼：src/main/resources/db/migration/V11__day_close.sql；report 模組 DayClose、DayCloseRepository、ReportService.preview／save；測試 DayCloseAndWorkHoursTest。
- 決定（AI 草擬）：現金入帳＝該營業日（帳單營業日）已完成帳單的成功 CASH 付款入帳金額；備用金、實點必須是 ≥ 0 的整數；存檔順序為格式（含 PIN 格式）→ 未來日期 → 驗 PIN；同一天多筆，以 id 最大者為最新（合約沒有查詢日結紀錄的 API）。
- 待決：無。
- 測試：本卡 8／8。
- 下一步：9.4。

## 2026-11-29　卡 9.2 今日總覽
- 做了：GET /api/pos/reports/today：今日營業額、使用中桌數、上班中人數，即時查詢不快取。
- 動到的程式碼：report 模組 ReportQueries、ReportService.today、ReportController；測試 RevenueAndTodayTest（新增，與 9.1 共用）。
- 決定（AI 草擬）：使用中桌數＝占用桌位的使用中用餐紀錄數（不占桌的待重新結帳不算）；上班中人數＝有開著且營業日不早於今天之班次的員工數。
- 待決：無。
- 測試：本卡 3／3。
- 下一步：9.3。

## 2026-11-29　卡 9.1 日期範圍驗證＋營業額報表
- 做了：ReportRules.checkRange（起訖都含、相差 91 天可以 92 天不行）；GET /api/pos/reports/revenue 逐日（沒資料補 0）＋合計列，聚合以 SQL 完成。
- 動到的程式碼：report 模組 ReportRules、ReportQueries、ReportDtos、ReportService、ReportController（新增）；測試 ReportRulesTest、ReportTestBase、RevenueAndTodayTest（新增）。
- 決定（AI 草擬，待使用者審）：report 以 JdbcTemplate 唯讀 SQL 直接讀 checkout、payment、table_session、order_item、work_shift 等表（§4.1 report 對這些模組只讀，不經其實體）；桌數＝已完成帳單數、人數＝其用餐紀錄人數加總、營業額＝已完成帳單總額、服務費＝其費用列加總，作廢／放棄／退回皆依帳單營業日；取消品項數＝正式單已取消品項筆數（依用餐紀錄營業日）。
- 待決：無。
- 測試：本卡 14／14（含純函式 8）。
- 下一步：9.2。

## 2026-11-29　卡 8.3 顧客 API（菜單、送單、查看訂單）＋ S8 驗收
- 做了：GET /api/customer/sessions/{id}/orders（所有正式單含服務員送的，已取消品項標示，不含內部編號、版本、取消原因、價格；過期後仍可查看）；S8 驗收：token 送單後 KDS K1 清單出現品項。顧客菜單沿用 3.8。
- 動到的程式碼：customer 模組 CustomerService.orders、CustomerController；測試 CustomerOrdersTest（新增）。
- 決定（AI 草擬）：草稿不出現在顧客查看；資料取自 order 模組 SessionDetailService 唯讀查詢。
- 待決：無。
- 測試：本卡 8／8、全部 752／752。
- 下一步：S9。

## 2026-11-29　卡 8.2 內容雜湊純函式＋顧客送單服務（order 模組）
- 做了：CustomerOrderHash 純函式（規格範例相符）；CustomerOrderService 依 S8 流程送單；POST /api/customer/sessions/{id}/orders（新建 201、重播 200）。
- 動到的程式碼：order 模組 CustomerOrderHash、CustomerOrderService（新增）、DiningOrderRepository（加 lastCustomerSubmittedAt 查詢）；customer 模組 CustomerController、CustomerService、CustomerDtos（新增）；測試 CustomerOrderHashTest、CustomerSubmitTest（新增）。
- 決定（AI 草擬，待使用者審）：「鎖用餐紀錄並重新比對 token 與狀態」的狀態＝使用中，放在冪等之前（所以已結束後重送回 SESSION_NOT_OPEN，過期仍可重播）；待重新結帳（SESSION_PENDING_RECHECKOUT）與結帳中同一步、緊接其後；送單間隔只看「來源顧客」的上次送單時間；30 項以請求的品項筆數計（不是數量加總）；50 張以該用餐紀錄所有正式單計（含服務員的）；備註先去頭尾空白再算雜湊；品項順序屬於內容；數量範圍與選項錯誤在業務步驟才檢查（格式步驟只擋缺欄位）；歷史摘要超過 1000 字截斷。
- 待決：無。
- 測試：本卡 22／22（含 6 執行緒同時送同一請求編號）。
- 下一步：8.3。

## 2026-11-29　卡 8.1 顧客 token 驗證＋驗證用餐紀錄 API
- 做了：table 模組 TableSessionService 新增 verifyCustomerToken、lockAndVerifyCustomerToken（常數時間比對；缺、長度不符、不存在、不符一律 SESSION_TOKEN_INVALID）；GET /api/customer/sessions/{id}（狀態、桌號、到期時間、是否過期、可點餐、服務費開關）。
- 動到的程式碼：src/main/java/restaurant_pos/table/TableSessionService.java（修改：新增兩個對外方法）；customer 模組 CustomerController、CustomerService、CustomerDtos（新增）；測試 CustomerTestBase、CustomerVerifyTest（新增）。
- 決定（AI 草擬）：token 存在 table 模組，驗證方法只能放 table 並對外開放（§4.1 跨模組只透過 Service）——這是修改他模組，記錄供使用者審；token 長度固定 43 字元；不存在時也做一次固定長度比對，讓耗時相近。
- 待決：無。
- 保密：token 不進回應、日誌、斷言訊息；測試只從 DB 讀出放標頭。
- 測試：本卡 9／9。
- 下一步：8.2。

## 2026-11-29　卡 7.10 S7 驗收
- 做了：S7AcceptanceTest 走完開桌→出單→結帳→部分付款→付清→收據→作廢（占桌重開）→重新結帳付清；全部測試通過。
- 動到的程式碼：src/test/.../checkout/S7AcceptanceTest.java（新增）。
- 決定：無。
- 待決：無。
- 測試：本卡 1／1、全部 713／713。
- 下一步：S8。

## 2026-11-29　卡 7.9 收據純函式＋收據預覽 API
- 做了：ReceiptFormatter 純函式（店名、桌號帳單號、結帳時間、品項與選項、小計、服務費含費率、總計、成功付款與找零）；GET /api/pos/checkouts/{id}/receipt。
- 動到的程式碼：checkout 模組 ReceiptFormatter（新增）、CheckoutService.receipt、CheckoutController；測試 ReceiptTest（新增）。
- 決定（AI 草擬，待使用者審）：收據文字版面見 ReceiptFormatter 註解；選項文字「名稱 x數量」，加價 > 0 時接「 +加價」；費率以百分比顯示；未完成時省略「結帳時間」行與付款區塊；付款區塊只列成功付款；付款方式名稱取 payment_method.name；時間格式 yyyy-MM-dd HH:mm（台北）。
- 待決：無。
- 測試：本卡 10／10。
- 下一步：7.10。

## 2026-11-29　卡 7.8 待重新結帳的限制＋結束不收費
- 做了：POST /api/pos/sessions/{id}/close-without-payment（PIN＋理由＋稽核 SESSION_CLOSED_WITHOUT_PAYMENT，狀態改已取消並發佈用餐取消）；驗證待重新結帳不能點餐、送單、改品項、改人數、改服務費（S4／S5 既有檢查已涵蓋，未改 table、order 模組）。
- 動到的程式碼：CheckoutService.closeWithoutPayment、CheckoutController；測試 VoidAndRecheckoutTest（新增，與 7.7 共用）。
- 決定（AI 草擬）：順序為格式 → 鎖用餐紀錄 → 不是「使用中且待重新結帳」回 SESSION_NOT_OPEN → 有結帳中帳單回 CHECKOUT_IN_PROGRESS → 驗 PIN；稽核前值 OPEN、後值 CANCELLED。
- 待決：無。
- 測試：本卡 7／7（同檔共 19）。
- 下一步：7.9。

## 2026-11-29　卡 7.7 作廢（PIN）
- 做了：POST /api/pos/checkouts/{id}/void：已完成且今天營業日 → 驗 PIN 與理由 → 用餐紀錄重開（S4 兩種重開）→ 每筆成功付款呼叫處理器作廢（任一失敗 VOID_FAILED 整筆回滾）→ 帳單與付款已作廢 → 發佈 CheckoutVoidedEvent。
- 動到的程式碼：CheckoutService.voidCheckout、CheckoutVoidedEvent（新增）、CheckoutController；測試 VoidAndRecheckoutTest。
- 決定（AI 草擬）：「今天營業日」比對帳單建立時寫入的 business_date；作廢理由與員工存在 checkout.void_reason／voided_by_employee（§4.5 稽核清單沒列作廢，所以不寫稽核）；為守鎖順序（用餐紀錄 → 桌位 → 帳單 → 付款），先重開（鎖桌位）再作廢付款，失敗時整筆回滾。
- 待決：無。
- 測試：本卡 12／12。
- 下一步：7.8。

## 2026-11-29　卡 7.6 放棄結帳
- 做了：POST /api/pos/checkouts/{id}/abandon：有成功付款回 CHECKOUT_HAS_PAYMENTS；帳單已放棄、明細保留、清除結帳旗標、稽核 CHECKOUT_ABANDONED。
- 動到的程式碼：CheckoutService.abandon、CheckoutController；測試 RefundAndAbandonTest（新增，與 7.5 共用）。
- 決定（AI 草擬）：只有失敗付款時可放棄；稽核不帶員工（不需 PIN）。
- 待決：無。
- 測試：本卡 6／6（同檔共 16）。
- 下一步：7.7。

## 2026-11-29　卡 7.5 退回付款（PIN）
- 做了：POST /api/pos/checkouts/{id}/payments/{paymentId}/refund：帳單結帳中、付款成功 → 驗 PIN 與理由 → 處理器作廢（失敗 VOID_FAILED 整筆回滾）→ 付款已退回、已付與找零由成功付款重算 → 稽核 PAYMENT_REFUNDED。
- 動到的程式碼：CheckoutService.refund、PaymentProcessorRegistry.find（新增方法）、CheckoutController；測試 RefundAndAbandonTest。
- 決定（AI 草擬）：付款不存在或不屬於該帳單回 NOT_FOUND（合約所列）；退回與作廢不檢查付款方式是否仍啟用（只要有處理器）；理由與員工存在 payment.refund_reason／refunded_by_employee 並寫稽核。
- 待決：無。
- 測試：本卡 10／10。
- 下一步：7.6。

## 2026-11-29　卡 7.4 付款
- 做了：V10 建 payment（同帳單付款鍵唯一）；POST /api/pos/checkouts/{id}/payments：冪等 → 結帳中 → 付款方式 → 實收 → 待處理付款 → 處理器 → 失敗提交後回 PAYMENT_FAILED／成功入帳找零、付足完成帳單、結束用餐紀錄、發佈 CheckoutCompletedEvent。
- 動到的程式碼：src/main/resources/db/migration/V10__payment.sql；checkout 模組 Payment、PaymentStatus、PaymentRepository、CheckoutCompletedEvent（新增）、CheckoutService.pay、CheckoutController；測試 PayTest、support/FakePaymentProcessor、support/CheckoutEventProbe（新增）。
- 決定（AI 草擬）：冪等「同內容」＝付款方式代碼＋實收相同；付款鍵、付款方式、實收缺漏為 VALIDATION_ERROR（格式），實收 ≤ 0 或有小數為 PAYMENT_AMOUNT_INVALID 放在付款方式檢查之後（照合約流程），100.0 視為整數；同時付款以用餐紀錄鎖序列化，帳單與付款不另加悲觀鎖；測試用付款處理器 FAKE 只在 src/test。
- 待決：無。
- 測試：本卡 14／14（含 6 執行緒同時付足額）。
- 下一步：7.5。

## 2026-11-29　卡 7.3 開始結帳
- 做了：V9 建 checkout、checkout_line、checkout_charge；POST /api/pos/sessions/{id}/checkout：鎖用餐紀錄 → 已有結帳中直接回 200 → 使用中 → 草稿有品項 UNSENT_ITEMS_EXIST → 無未取消正式單品項 NOTHING_TO_CHECKOUT → 建帳單（含未完成品項）與服務費 → 結帳旗標 → 201。
- 動到的程式碼：src/main/resources/db/migration/V9__checkout.sql；checkout 模組 Checkout、CheckoutStatus、CheckoutLine、CheckoutCharge、各 Repository、CheckoutDtos、CheckoutService、CheckoutController（新增）；測試 CheckoutTestBase、StartCheckoutTest（新增）。
- 決定（AI 草擬）：有效帳單唯一以 active_session_id 唯一索引實作（放棄、作廢清為 NULL）；帳單存 business_date（建立時營業日）、小計、折扣、總額，已付／找零／未付不存而由成功付款計算；明細快照名稱、數量、單價、小計，回應的品項狀態與選項取自目前的訂單品項（經 order 模組 SessionDetailService 唯讀查詢）；服務費關閉時不建費用列；§4.3 列為「後補」的帳單 Session 索引、付款方式索引未建立。
- 待決：無。
- 測試：本卡 13／13。
- 下一步：7.4。

## 2026-11-27　卡 7.2 付款方式表、處理器介面、現金處理器
- 做了：V8 建 payment_method（種子 CASH）；付款處理器介面（付款、確認、作廢）、現金處理器、依代碼註冊的註冊表；付款方式清單 API（待決 #7，使用者指定併入本卡）；測試 17 個。
- 動到的程式碼：src/main/resources/db/migration/V8__payment_method.sql；checkout 模組 PaymentMethod、PaymentMethodRepository、PaymentMethodDtos、PaymentMethodController、PaymentProcessor、CashPaymentProcessor、PaymentProcessorRegistry（皆新增）；src/test/.../checkout/PaymentMethodTest.java（新增）。
- 決定（規格沒寫、AI 草擬，待使用者審）：欄位 id、code(16)、name(20)、enabled、display_order，代碼唯一；處理器方法 pay(paymentId, unpaid, received)、confirm、voidPayment；停用、不存在、空白、沒處理器一律回 PAYMENT_METHOD_DISABLED，代碼比對區分大小寫；同代碼兩個處理器啟動失敗。
- 待決：#7（使用者已口頭指定歸 7.2，「決定」欄待使用者填）。
- 測試：本卡 17／17、全部 637／637。
- 下一步：卡 7.3。

## 2026-11-27　卡 7.2 計畫確認與測試數查證
- 做了：確認 7.2 計畫；查證測試數 607→620 差 3 的原因。
- 動到的程式碼：無（文件）。
- 決定（使用者回覆）：V8 只建 payment_method，帳單與付款表由 7.3、7.4 各自新增；付款方式「停用、不存在、沒處理器」一律回 PAYMENT_METHOD_DISABLED（合約已列 VALIDATION_ERROR，仍選此碼，理由是流程順序與不洩漏存在性差異）。
- 待決：#7 合約的 GET /api/pos/payment-methods 在 02-TODO 沒有任何卡負責。建議選項：歸 7.2 一起做。使用者回覆為歸 7.2，「決定」欄待使用者確認。
- 查證結果：S6 LOG 的 607 是記錯，實際 S6 結束為 604（620−16）；7.1 新增 16 個，沒有測試遺失、沒有 @Disabled；重跑全部 620／620、0 失敗、0 略過。
- 測試：全部 620／620。
- 下一步：卡 7.2 步驟 3。

## 2026-11-27　卡 7.1 金額、服務費、快速金額純函式
- 做了：新增 BillAmounts 純函式（服務費 HALF_UP、金額彙總、現金入帳與找零、未付、快速金額）與 16 個單元測試。
- 動到的程式碼：src/main/java/restaurant_pos/checkout/BillAmounts.java（新增）、src/test/java/restaurant_pos/checkout/BillAmountsTest.java（新增）。
- 決定：金額用 long、費率用 BigDecimal；服務費停用由呼叫端傳費率 0。
- 待決：無。
- 測試：本卡 16／16、全部 620／620。
- 下一步：卡 7.2。

## 2026-11-26　S6 廚房 KDS 完成（卡 6.1～6.4，S6 驗收通過）
- 做了：站別清單查詢（固定次數查詢、批次取桌號）、KDS REST（清單／開始／完成，直接呼叫 5.8）、WebSocket（STOMP，端點 /ws，CONNECT 帶 X-Device-Token 驗證、只能訂閱 /topic/kds/K1、K2、傳入訊息忽略、只允許基底網址來源、心跳、撤銷後下次心跳斷線）、推播監聽器（提交後、重新讀取、讀不到改送移除、推播失敗只記日誌）。
- 動到的程式碼：新增 kds 模組；pom 加 spring-boot-starter-websocket（規格 §3 清單內）；DeviceAuthenticator 加 isActive；order 加 KitchenQueryService；table 加批次取桌號。測試用 RecordingPusher 改為記錄後轉給真推播器。
- 決定（規格沒寫、AI 草擬）：
  - 訊息型別 ITEM_UPSERT／ITEM_REMOVE／BOARD_RELOAD；移除不帶站別，所以兩站都送。
  - 伺服器心跳預設 25 秒（restaurantpos.ws.heartbeat-ms 可調，測試用 1 秒）；裝置有效性每個心跳週期重新檢查。
  - 清單查詢上限測試放寬為「與品項數無關且 ≤10 條 SQL」（含裝置驗證）。
- 待決：無。
- 測試：全部 607／607。
- 下一步：S7 結帳與付款。

---

## 2026-11-26　S5 訂單 完成（卡 5.1～5.11，S5 驗收通過）
- 做了：訂單狀態與品項狀態純函式、選項驗證與快照、草稿（新增／修改／刪除）、送出（冪等重播、批次號、重新驗證）、修改已送出品項與訂單備註、取消品項／整單／開桌（PIN）、廚房品項狀態服務、用餐詳情（小計）、廚房單／修改單／取消單文字格式、migration V7（orders、order_item、order_item_modifier、order_history）。
- 動到的程式碼：新增 order 模組；shared 的 PinVerifier.isValidFormat、SessionView.requireEditable；TableSessionService 服務費先檢查 PIN 格式。
- 決定（規格沒寫、AI 草擬）：
  - 單據文字格式為 AI 草擬（標題「桌號　第 N 批　時間」、「2 x 牛肉麵」、縮排「+ 加麵 x1」、「備註：」、標記【修改後】／【取消】、「取消原因：」）。
  - 取消品項與取消整單不被「待重新結帳」擋住（合約清單如此）；修改、備註、取消開桌會擋。
  - 取消開桌寫稽核 SESSION_CANCELLED。
  - 訂單版本在任何品項或備註變動時遞增；草稿送出本身不遞增（對外第一次看到的版本為 0）。
  - 送出重播回傳原結果，itemCount 為該張訂單的品項數；草稿送出時以最新菜單重新快照。
  - 廚房狀態檢查順序：品項存在 → 站別 → 用餐紀錄未取消（已結束可，不看結帳旗標）→ 品項未取消 → 版本 → 轉換。
- 待決：無。
- 測試：全部 569／569。
- 下一步：S6 廚房 KDS。

---

## 2026-11-26　S4 桌位與用餐紀錄 完成（卡 4.1～4.5，S4 驗收通過）
- 做了：桌位 CRUD 與桌號自然排序、開桌（帳單號流水、token、QR 到期）、QR 圖片（ZXing）、修改人數與服務費（PIN＋稽核）、生命週期方法（結束、取消、兩種重開）與待重新結帳清單、S4 驗收。全部測試 418／418 通過。
- 動到的程式碼：新增 table 模組（DiningTable、DailySequence、TableSession、Repository、TableLayoutService、TableSessionService、QrImageService、DailySequenceService、兩個 Controller、SessionView、兩個事件）；遷移 V6；pom 新增 zxing core、javase 3.5.3（規格 §3 明列）。
- 決定（規格沒寫、AI 草擬）：
  - 「目前占用桌位唯一」以 occupying_table_id（只在使用中且占桌時有值）的唯一索引實現；token 存明碼（重印 QR 需要），但任何 API 回應與 toString 都不含。
  - 帳單號流水列在獨立交易中先確保存在，避免每個營業日第一次同時開不同桌時其中一邊失敗；欄位名 last_no（last_value 是 MySQL 保留字）。
  - 給其他模組的生命週期方法（lockById、lockEditable、close、cancel、reopen、setCheckoutInProgress）一律要求既有交易（MANDATORY），回傳 SessionView（不含 token）。
  - 修改人數與服務費的檢查順序：使用中 → 待重新結帳 → 結帳中；服務費先檢查狀態、之後才驗 PIN；值沒變不寫稽核。
  - 整數欄位收到小數（如人數 2.5）一律拒絕（spring.jackson.deserialization.accept-float-as-int=false）。
  - 桌號唯一只做程式檢查（規格明訂），不加資料庫唯一索引。
  - 測試基底清表改用 DELETE（比 TRUNCATE 快）。
- 待決：無。
- 測試：全部 418／418。
- 下一步：S5 訂單。
## 2026-11-26　S3 菜單 完成（卡 3.1～3.8，S3 驗收通過）
- 做了：分類、品項、選項群組與選項（含稽核）、售完與恢復、可售判斷與給訂單的快照、排序、圖片上傳／刪除／取圖、顧客菜單與 S3 驗收。全部測試 346／346 通過。
- 動到的程式碼：新增 menu 模組（實體、Repository、MenuQueryService、MenuCategoryService、MenuItemService、ModifierService、MenuController、CustomerMenuController）、shared.model.Station；遷移 V5（station 種子 K1、K2，menu_category、menu_item、modifier_group、modifier）。
- 決定（規格沒寫、AI 草擬）：
  - 站別列舉放 shared（kds 不可依賴 menu）；station 表有種子但本階段不建實體。
  - 顧客菜單與菜單圖片路徑在 /api/customer 底下，但資料屬菜單模組，所以 Controller 放 menu 模組。
  - 品項新增預設下架（合約 default false）；分類已下架時仍可把品項設為上架，但該品項不可售（可售四條件之一）。
  - 排序：先鎖父層（分類排序則鎖全部未刪除分類），再用鎖到的資料比對「必須剛好相等」。
  - 圖片：舊檔在交易提交後才刪、交易回滾則刪新檔；multipart 上限放寬為 10 MB，使 2～10 MB 得 INVALID_IMAGE（>10 MB 也映射為 INVALID_IMAGE，因目前只有圖片上傳是 multipart）。
  - 稽核的價格前後值存整數字串（資料庫讀出為 150.00，已轉為 150）。
  - 新增 RequestRejectedHandler：被 Spring Security 防火牆拒絕的請求（如路徑含編碼斜線）回統一格式 VALIDATION_ERROR。
  - 所有 JSON 日期請求參數須加 @DateTimeFormat(iso = ISO.DATE)（預設是依地區的短格式）。
- 待決：無。
- 測試：全部 346／346。
- 下一步：S4 桌位與用餐紀錄。
## 2026-11-26　S2 員工、裝置與出勤 完成（卡 2.1～2.10，S2 驗收通過）
- 做了：PIN 驗證（HMAC、以裝置防暴力、鎖定寫稽核）、首位管理者、上下班打卡、打卡狀態與歷史、管理者解鎖、員工管理、裝置管理、出勤更正、稽核查詢 API、對外介面（PIN 取員工、解鎖檢查、批次取員工名稱）與 S2 驗收。全部測試 282／282 在 MySQL 8 通過。另新增 ModuleDependencyTest：掃描 import 強制執行 §4.1 模組依賴方向，之後每個階段都會被檢查。
- 動到的程式碼：新增 staff.employee、staff.shift、staff.unlock、staff.audit 套件與 staff.device 的管理類別；shared.security 的 PinVerifier／UnlockGate／UnlockFunction／FailureLimiter 等；遷移 V4（employee、work_shift、work_shift_history）。
- 決定（規格沒寫、AI 草擬）：
  - 打卡「狀態」欄位：目前上班中為 ON_DUTY，否則取最近一筆班次的狀態；從來沒有班次時為 COMPLETE、下一步為 CLOCK_IN（合約 state 為必填）。
  - 前一營業日忘記下班的警告只看「前一個營業日」的未下班班次；更早的只出現在異常清單（S9）。
  - 兩次打卡間隔以該員工最後一次上班或下班時間計；剛好滿 60 秒可打。
  - 解鎖憑證不綁定裝置（規格沒寫）；閒置到期的判斷為「現在 ≥ 最後使用時間＋30 分鐘」。
  - 出勤更正的 31 天以班次營業日比較（不早於今天營業日往前 31 天）；修改時新舊營業日都要在範圍內。
  - 停用員工不能換 PIN（回 EMPLOYEE_NOT_FOUND）；停用冪等；已停用員工的班次仍可更正。
  - 同一員工的打卡、出勤更正都先鎖員工列（再鎖班次），避免死結。
- 併發重要發現（影響所有後續階段）：資料庫為 REPEATABLE READ，交易內第一次普通查詢會建立快照；若先驗 PIN 等普通查詢才去鎖，鎖到之後讀到的仍是舊快照，導致「同時上班打卡」產生 5 個班次。解法：鎖必須是交易內的第一個動作，PIN 驗證放在交易外或鎖之後。已寫入記憶與程式註解。
- 待決：無。
- 測試：S2 本階段 + S0 全部 282／282。
- 下一步：S3 菜單。
## 2026-11-26　S0 卡 0.4～0.12 完成（S0 驗收通過）
- 做了：使用者指示「全部依照建議，做到要做前端為止」，S1 凍結後依序完成 S0 剩餘卡。執行環境與啟動檢查（0.4）、錯誤碼與全域錯誤處理（0.5）、營業日與設定讀取（0.6）、Spring Security 與安全標頭（0.7）、事件／推播器／稽核（0.8）、圖片儲存（0.9）、裝置憑證過濾器（0.10）、配對 API 與防暴力與首次啟動（0.11）、操作文件與 S0 驗收（0.12，docs/operations.md）。全部測試 134／134 在 MySQL 8 通過。
- 動到的程式碼：新增 shared（config、error、setting、time、security、audit、event、push、image）與 staff.device 套件；遷移 V2（audit_log 補前值後值理由、移除 detail）、V3（device 補最後使用時間與配對碼、credential_hash 改可空）；測試基底 restaurant_pos.support；docs/operations.md。
- 決定（規格沒寫、AI 草擬）：
  - 新增依賴：spring-boot-starter-web、spring-boot-starter-security（皆為 §3 技術選型必要框架）、springdoc-openapi-starter-webmvc-ui 2.8.13（Boot 不管理版本，指定）。
  - 環境變數名稱：POS_ENV、POS_DB_URL／USER／PASSWORD、POS_BASE_URL、POS_TRUSTED_PROXIES、POS_PIN_SECRET、POS_FIRST_MANAGER_PIN、POS_IMAGE_DIR、POS_LOG_DIR（規格只列「項目」未列名稱）。「日誌檔」改為「日誌目錄」。
  - HMAC 用途前綴：PIN 用 pin:、裝置憑證用 device:（規格明訂）、配對碼用 pairing:；配對碼字元集去除 0／O／1／I。
  - print.log 保存 90 天（規格只對應用程式日誌訂 90 天）。
  - 首次啟動略為放寬：「沒有任何可用（已配對且未撤銷）裝置」時建立或重新產生首台 POS 配對碼（規格寫「沒有任何裝置」），避免操作員錯過配對碼後無法進入系統。
  - 模組依賴：shared 不能依賴 staff，所以裝置驗證用 shared 的 DeviceAuthenticator 介面、staff 實作；PIN 驗證與解鎖檢查同理（table、menu 只依賴 shared）。
  - 防暴力：達上限的那一次失敗仍回一般錯誤，之後的嘗試（含正確的）才回被鎖。
  - 非 /api、錯誤頁、/ws 的路徑一律回 404 NOT_FOUND（不是 403），不洩漏存在性。
- 待決：無。
- 測試：S0 全部 134／134（含舊有 MigrationV1Test、TimeZoneRoundTripTest 皆未修改）。
- 下一步：S2（員工、裝置與出勤）。
## 2026-11-26　S1 卡 1.1～1.6 完成、卡 1.7 待使用者決定
- 做了：使用者指示「S1 全部做完，要我做決策再停下來問我」（S0 的 0.4～0.12 尚未做，使用者決定先做 S1）。完成 POS 畫面清單、KDS／顧客手機／裝置配對頁畫面清單、六個模組群的 OpenAPI 片段，合併成 docs/contract/openapi.yaml（85 個操作、116 個結構；77 個錯誤碼用了 71 個，其餘 6 個：4 個全域或框架層、METHOD_NOT_ALLOWED／UNSUPPORTED_MEDIA_TYPE 屬框架層、TABLE_UNAVAILABLE 見待決 #19）。以 swagger-parser 驗證（暫存工具，不在專案內）：語法與 $ref 通過、operationId 無重複、所有 x-error-codes 都在 §4.8 列舉內；畫面清單引用的 84 個 REST 操作與合約一致，合約每個操作都至少被一個畫面使用，WebSocket 於 KDS 畫面 K2 說明。
- 動到的程式碼：新增 docs/contract/{screens-pos.md、screens-other.md、merge.sh、openapi.yaml（合併產物）、fragments/00-common、10-staff、20-menu、30-table、40-order、50-kds、60-customer、70-checkout、80-report、90-print.yaml}；更新 02-TODO（1.1～1.6 打勾）。無程式碼。
- 決定：合約以「路徑前置詞決定裝置類型」（/api/staff、/api/pos 限 POS；/api/kds；/api/customer 無裝置憑證；配對為 POST /api/pairing）；每個操作以 x-error-codes 列出「HTTP 狀態 → 錯誤碼」。所有 JSON 欄位、列舉值（如 SQUARE／ROUND／RECTANGLE、STAFF／MANAGER、PENDING／IN_PROGRESS／DONE／CANCELLED）由合約定義，凍結後即為規格。
- 待決：新增 #8～#22（見待決表，每項附建議選項）。另發現規格文字小瑕疵（不需決定）：§4.5 寫「唯一例外：配對 API」，但顧客端 API 本來就不經裝置憑證。
- 測試：無（文件卡）。
- 下一步：使用者回覆 #8～#22 的決定（可說「全採建議」或逐項指定）→ 依決定修改片段、重新合併與驗證、版本改為 1.0.0（凍結）、卡 1.7 打勾 → S1 驗收（使用者確認畫面與流程）。之後回到 S0 的卡 0.4。

## 2026-11-26　卡 0.3 JDBC 與 Hibernate 時區 UTC
- 做了：使用者確認計畫（application.yml 現在建立、時間型別用 Instant、測試實體只放測試目錄）。設定 Hibernate jdbc.time_zone=UTC 與 MySQL 連線時區 UTC（含寫入連線 session）。先跑一次未設定的基準：只有「連線時區」一項失敗（session 為 SYSTEM），其餘靠 Hibernate 6 預設恰好通過；加設定後全過。
- 動到的程式碼：新增 src/main/resources/application.yml；新增 src/test/java/restaurant_pos/shared/TimeZoneRoundTripTest.java、TimeProbeSetting.java（測試專用實體）。
- 決定：時間欄位的 Java 型別沿用 Instant（使用者同意）；application.yml 只放時區設定，其餘由 0.4 擴充。
- 待決：無。
- 測試：本卡 6／6、同模組 7／7、全部 13／13。
- 下一步：使用者回「好」後進卡 0.4（執行環境與啟動檢查、Swagger 開關、日誌輪替）。

## 2026-11-26　卡 0.2 MySQL 8＋Testcontainers＋V1 遷移檔
- 做了：使用者決定待決 #5（V1 只含 S0 三張表，欄位草擬待審）與 #6（加 docker-compose.yml）。新增依賴：Spring Data JPA、Flyway＋flyway-mysql、MySQL 驅動（runtime）、Testcontainers（mysql、junit-jupiter，test）、spring-boot-testcontainers（test）。寫 V1 遷移檔、開發用 compose、遷移測試 7 個。
- 動到的程式碼：修改 pom.xml；新增 src/main/resources/db/migration/V1__s0_base_tables.sql、docker-compose.yml、src/test/java/restaurant_pos/shared/MigrationV1Test.java。
- 決定：V1 欄位草擬（使用者尚未審定，見下）— app_setting（id、setting_key 唯一、setting_value、updated_at）；audit_log（id、occurred_at、business_date、action、actor_employee_id、actor_device_id、target_type、target_id、detail）；device（id、device_type、name、credential_hash 唯一、created_at、revoked_at）。時間皆 DATETIME(6)。mysql:8.0 映像。
- 待決：#7 已結案（使用者選 A，surefire argLine 加 -Dapi.version=1.44，pom 已修改）。
- 測試：本卡 7／7；全部 7／7（本卡為第一張有測試的卡，無前面階段測試）。執行指令：`mvn test`。
- 下一步：卡 0.3（使用者已於同日確認 V1 欄位並同意 commit／push）。

## 2026-11-26　卡 0.1 建立 Spring Boot 骨架（待「好」）
- 做了：使用者確認計畫（依賴只用 spring-boot-starter＋test；編譯目標 Java 17；加 .gitignore；代做開工前事項）。建立 pom.xml（Spring Boot 3.5.6、release 17）、入口類別、九個模組的 package-info.java。開工前事項：四份文件移到 docs/plan/、建立 CLAUDE.md、git init、加 origin（https://github.com/FanYingZuo/restaurant-pos.git，遠端查無 refs）。
- 動到的程式碼：新增 pom.xml、.gitignore、CLAUDE.md、src/main/java/restaurant_pos/RestaurantPosApplication.java、src/main/java/restaurant_pos/{shared,staff,menu,table,order,checkout,kds,customer,report}/package-info.java；搬移 docs/plan/*。
- 決定：spring-boot-maven-plugin 加入 build（不屬新依賴）；無 docs/archive（沒有舊文件可搬）。
- 待決：無。
- 未完成（使用者）：git user.name 未設定，設定檔中的 email 疑似打錯（gmail.comm），起點 commit 與第一次 commit 前需先修正；分支目前為 master，push 時需決定是否改 main。
- 測試：本卡 T1 編譯通過（mvn compile，class 為 major 61 = Java 17）、T2 結構 9／9 通過、T3 入口類別存在；本卡無測試類別，未跑測試。
- 下一步：使用者回「好」後進卡 0.2。

## 2026-11-26　待決 #4 結案
- 做了：使用者提供套件根名稱 `restaurant_pos`；寫入 01-PLAN §3，卡 0.1 的 ⚠ 移除。
- 動到的程式碼：無（文件卡）。
- 決定：套件根名稱 `restaurant_pos`（使用者指定）。注意：Java 允許底線，但慣例套件名用小寫無底線；此為使用者選擇，日後改名需在卡 0.1 前決定，否則牽動所有套件。
- 待決：無。
- 未處理：使用者曾貼 GitHub repo `FanYingZuo/restaurant-pos` 的連結，AI 未讀取（加入工作階段的請求被拒）。規格前提是「從零開始」，若該 repo 已有程式，需使用者先確認其定位，再決定是否衝突。
- 下一步：卡 0.1（建立 Maven 專案骨架）。

## 2026-11-26　待決 #1～#3 結案（採 AI 建議選項）
- 做了：使用者指示採用 AI 建議選項，結案三項待決，並同步修改規格與卡片。
- 動到的程式碼：無（文件卡）。
- 決定：
  - #1 → 選 B：依 §4.8 錯誤碼表推導 HTTP 對照（7 類：400／401／403／404／409／429／500；405、415 為框架層）。已寫入 01-PLAN §4.8。注意：此表由 AI 草擬，採用的是「依現有錯誤碼推導」，不是舊 C5 原表；若日後要對回舊 C5，需另行比對。
  - #2 → 選 A：刪掉第 5 個等待值，等待 5、15、30、60 秒，維持共 5 次嘗試。已寫入 01-PLAN §5 S11。
  - #3 → 選 A：建置工具採 Maven。已寫入 01-PLAN §3。
  - 卡 0.5、11.4 的 ⚠ 已移除；卡 0.1 的 ⚠ 改為等 #4。
- 待決：#4（新增）。
- 下一步：使用者決定 #4 → 搬檔、建 CLAUDE.md → 卡 0.1。

## 2026-11-26　規格說明書 v1
- 做了：把規劃內容整理成四份文件，定版為規格說明書 v1；確認專案從零開始、沒有任何實作。
- 動到的程式碼：無（文件卡）。
- 決定：01-PLAN 為唯一規格來源，決策編號重排為 D-1～D-35；卡 0.1 從「盤點既有程式」改為「建立專案骨架」；S1 移除「與舊規格檔的差異清單」；遷移檔自 V1 起算；03-BOUNDARIES 新增 §3 保密邊界與「沒有既有程式碼」前提。
- 待決：（本次新增 #3，已於同日結案）。
- 下一步：決定 #3 等。

## 2026-11-19　規格問題釘定
- 做了：使用者逐項決定 17 項規格未定問題（WebSocket 憑證帶法、token 保密範圍、ZXing、裝置憑證雜湊、列印重試、前端測試方式、顧客送單歸屬模組、日結 PIN、HTTP 狀態原則、打卡天數算法、方圓桌驗證、顧客單上限錯誤碼、報表 92 天算法、送單內容雜湊格式等）。
- 動到的程式碼：無。
- 決定：全部內容已寫入 `01-PLAN.md` 對應段落，成為 v1 的規格本文，不另外保留問題編號。
- 待決：無。

---

## 待決問題

> 規則：AI 遇到「規格沒寫」或「規格矛盾」→ **只能在下表新增一筆並停下回報**，不可自行決定、不可填「決定」欄。使用者填決定後，由使用者同步更新 `01-PLAN.md`。

| # | 問題 | 擋住的卡 | 建議選項（AI 不可自行採用） | 決定 |
| --- | --- | --- | --- | --- |
| 32 | V13 索引（D6）：01-PLAN §4.3「索引後補」列出品項的菜單參照、付款的付款方式、帳單的 Session 參照、用餐紀錄的（營業日，狀態），不含 checkout 的（營業日，狀態）；但今日概況、日結現金與營業額報表都依營業日查詢 checkout，沒有索引時是全表掃描（3 年資料時，單日營業額 39 ms、日結現金 207 ms）。另外，「用餐紀錄的（營業日，狀態）」在 V6 已經以（狀態，營業日）建立 | 無（健檢 P2-3） | A. 新增 V13，只加 checkout 的（營業日，狀態），並由使用者在 01-PLAN §4.3 的「索引後補」補上這一項（建議）。已在暫存副本試做：新測試先失敗後通過，完整測試 841/841；停在 V12、已有 3 年資料的資料庫升級時只套用 V13，耗時 0.77 秒，筆數不變；單日營業額 39 → 1.7 ms、日結現金 207 → 1.9 ms、30 天營業額報表 239 → 65 ms。補丁與證據在 D: 備份區的 2026-12-13_d6-prototype；B. 同 A，但不改 01-PLAN，把這個索引視為「效能不足時以新遷移檔加」的一般做法；C. 暫不新增 migration，等資料量變大再處理 | |
| 31 | 一個請求同時占用兩條資料庫連線：送出訂單、KDS 開始製作（KDS 推播監聽器在交易提交後，以 REQUIRES_NEW 另開交易重新讀取），以及每次開桌（帳單號流水列的 ensure 以 REQUIRES_NEW 執行）。連線池是 Hikari 預設的 10 條。實測同時有 10 個這類請求時，全部卡到取得連線逾時才完成（正式預設 30 秒），KDS 推播遺失 4～6 成；超過 10 個時，多出的請求回 500。同時 20 桌開桌時，另出現「帳單號流水列不存在」的 500：nextBillNo 把取得連線失敗也當成「別人已建立」吞掉。同時 9 個以下沒有影響 | 無（健檢 P2-6、M6） | A. 推播資料改在提交前、於同一交易讀取，提交後只負責送出（仍然同步，推播測試的時序不變）；帳單號改用一句 INSERT … ON DUPLICATE KEY UPDATE，在同一交易裡同時完成建立與遞增，或在換日、啟動時事先建立當天的列。不要用「INSERT IGNORE 再 SELECT … FOR UPDATE」：兩個請求同時開桌時，重複鍵留下的共享鎖要升級成排他鎖，會互相死結（2026-12-12 更正）。每個請求只用一條連線。跨 kds、order、table 模組，需要使用者同意。缺點：提交前的讀取若丟例外，整筆交易會跟著回滾，與 §4.7「例外不影響 API 結果」不符（2026-12-12 補充）；A′（建議；2026-12-12 補充，已在暫存副本試做驗證）. 推播仍在提交後讀取，但沿用原交易仍綁定的同一條連線、不另開交易（KitchenQueryService 的 findOnBoard、findOnBoardByOrder 由 REQUIRES_NEW 改為 SUPPORTS），符合 §4.7，不必改規格；帳單號照 A 的做法，並刪除 DailySequenceInitializer。只改 order、table 模組（改 4 個檔案、刪 1 個），另加 1 個新測試。驗證：完整測試 842/842；連線池只留 1 條時，整套測試只有刻意另開交易的 PIN 鎖定稽核測試失敗；同時送單 30 張、同時開桌 20 桌全部成功，推播全部收到，帳單號連續不重複。補丁與證據在 D: 備份區的 2026-12-12_p31-prototype；B. 只調大連線池（例如 20）並縮短逾時：門檻變高，但問題仍在；C. 推播改成非同步：需要修改已確認的推播測試；D. 維持現狀 | |
| 30 | 完整後端測試會啟動 3 個 MySQL 容器（共用 1 個，MigrationV1Test、TimeZoneRoundTripTest 各自 1 個），至少 4 個 Spring context 同時留在快取，8 GB 記憶體的開發機吃緊 | 無（健檢 P2-8） | A. 兩個自備容器的測試改用共用容器加獨立 schema，必要時限制 context 快取數；斷言不動，每一步都跑完整測試比對（建議）。2026-12-13 補充，已在暫存副本試做：只改 2 個測試的容器設定，新增 1 個測試輔助類別與 spring.properties，主程式與斷言都不動；完整測試 839/839；MySQL 容器從 3 個（同時最多 2 個）降為 1 個；這兩個類別的耗時約 19、21 秒 → 6、4 秒；再把 context 快取上限設為 2，用完的 2 個 context 會在執行中關閉，沒有 context 需要重建。補丁與證據在 D: 備份區的 2026-12-13_p2-8-prototype；B. 維持現狀 | |
| 29 | 列印問題清單的 FAILED 不限日期、只增不減；重印是新建一筆工作、原工作保留，所以重印成功後原失敗工作仍會列出。規格（01-PLAN「列印問題 API」）只寫列出失敗與等待超過 30 秒的工作，未定是否限制天數、分頁或排除已重印成功的原工作 | 無（健檢 P2-7、D8） | A. 維持現狀，等有實際資料量再議（建議）；B. 只列最近 N 個營業日；C. 排除已有重印成功的原工作（需改規格與合約說明） | |
| 28 | QrTicketAndFilePortTest 的「print.log 記錄器不進 pos.log」斷言依賴同一 JVM 先啟動過 Spring（logback-spring.xml 只由 Spring Boot 載入），單獨執行或排在最前面時失敗；同一性質已由 LogRotationTest 在 Spring 環境中驗證 | 無 | A. 刪除該行斷言，改由 LogRotationTest 負責（涵蓋不減少；2026-12-13 確認 LogRotationTest 的「print_log記錄器不進pos_log」在 Spring 載入的日誌設定下斷言同一件事；已在暫存副本試做：該類別單獨執行時，由 3 個中 1 個失敗變成 3/3 通過，補丁在 D: 備份區的 2026-12-13_bundle-verification）；B. 測試內先以 Spring Boot 的 LoggingSystem 載入 logback-spring.xml 再斷言；C. 維持現狀並註明不可單獨執行 | |
| 27 | TimeZoneRoundTripTest 不還原 JVM 原本的時區（static 區塊改成台北、@AfterEach 也還原成台北、沒有 @AfterAll），之後同一 JVM 的測試都在台北時區執行；在 UTC 環境會變成隱藏相依 | 無（健檢 N2） | A. 加 @AfterAll 還原原本的時區，斷言不動，並以 UTC 與台北時區各跑一次完整測試比對（建議）。2026-12-13 補充，已在暫存副本試做：加上 @AfterAll 還原原本時區，與 P2-8 一起在 JVM 時區為 UTC 的環境跑完整測試，839/839；台北時區下原本就全部通過，所以兩種時區都沒有測試暗中依賴台北時區。補丁在 D: 備份區的 2026-12-13_d9-prototype；B. 維持現狀，並在文件註明測試須在台北時區執行 | |
| 26 | 使用者要求（2026-12-02）：改服務費開關、取消開桌、取消品項不用 PIN；取消品項理由改用選項（客人取消、抱怨補償，其餘「後續再補」）。與 01-PLAN（PIN 記名清單、D-3 等）、API 合約、畫面清單、後端行為不同。未指明：取消整單是否一併免 PIN、取消開桌的理由、「後續再補」是否本身為一個選項 | 13.5 修改（需先改後端） | A：三項免 PIN；取消整單維持 PIN；取消品項理由只能從「客人取消、抱怨補償」選，之後再增加；取消開桌理由用同一組選項；選項寫在前端，後端與合約的理由仍為 1～255 字文字（資料庫不改）。B：同 A，但取消整單也免 PIN。注意：免 PIN 後資料庫紀錄查不出操作員工；取消品項的訂單歷史也沒有裝置欄位 | |
| 25 | 功能缺口：沒有查詢已完成帳單的 API（也沒有以編號取帳單的 GET）。離開付款完成畫面後，畫面找不回帳單，無法作廢（後端允許當天內）或重印收據（S16） | 無（13.6 作廢暫只在付款完成畫面）；影響 16.1 重印收據 | A：新增唯讀 API 列出指定營業日的帳單（編號、帳單號、桌號、狀態、總額、完成時間），POS 加「今日帳單」清單；需改規格、合約（下一版）與後端，另立後端卡。B：不補，作廢限付款完成當下 | |
| 24 | 待重新結帳的用餐紀錄能否取消品項／整單：畫面清單（screens-pos P5）寫停用，API 合約與後端允許（取消的錯誤碼不含 SESSION_PENDING_RECHECKOUT） | 無（13.5 暫依畫面清單停用） | A：維持停用（與畫面清單一致、較保守）；B：畫面開放取消，修改畫面清單。若要後端也拒絕，需另改合約與後端 | |
| 23 | 使用者要求（2026-12-01）：每個請求帶追蹤編號，前端、後端、日誌一致可查。規格與凍結合約未定義 | 12.2 | 標頭 `X-Request-Id`，每次送出產生新值（與冪等鍵 `requestId` 無關）；格式 1～64 字英數字、底線、連字號，缺或不合法由後端產生、不拒絕；回應標頭回傳，錯誤回應內容不改；後端所有請求期間日誌帶此值，每個請求加一行摘要（方法、路徑不含查詢字串、狀態、錯誤碼、耗時、裝置編號）；先不寫入資料庫、不含 WebSocket 與背景列印；另立後端卡，在 12.2 之前做 | |

### 已結案

| # | 問題 | 決定（2026-11-26，採 AI 建議選項） |
| --- | --- | --- |
| 1 | HTTP 狀態分類對照表缺失 | B：依 §4.8 錯誤碼表推導 7 類對照，已寫入 01-PLAN §4.8 |
| 2 | 列印重試等待值多一個 | A：刪掉第 5 個等待值，共 5 次嘗試，已寫入 01-PLAN §5 S11 |
| 3 | 建置工具未指定 | A：Maven，已寫入 01-PLAN §3 |
| 4 | 套件根名稱未指定 | 使用者決定：`restaurant_pos`，已寫入 01-PLAN §3（同日由使用者提供，非 AI 選項） |
| 5 | V1 遷移檔範圍與欄位未定 | 使用者決定：A（V1 只含 S0 三張表 app_setting、audit_log、device；欄位為 AI 草擬，待使用者審定） |
| 6 | 本機 Docker 未執行；是否加 docker-compose.yml | 使用者決定：加 docker-compose.yml（密碼只從 .env 讀）；Docker Desktop 已啟動 |
| 7 | Testcontainers 與 Docker 29 API 版本不相容 | 使用者決定：A，把 -Dapi.version=1.44 寫進 pom 的 surefire argLine（不改依賴版本）；直接 mvn test 即可，7/7 通過 |
| 8～22 | S1 合約待決（分頁範圍、看板小計、打卡歷史權限、/api/kds 裝置類型、前端路徑、解鎖錯誤碼、冪等重播狀態、取消理由、結束不收費條件、重印 QR 錯誤碼、重印單據挑選、TABLE_UNAVAILABLE、名稱長度、工時報表上限、V1 欄位不一致） | 使用者決定：全部採 AI 建議選項（2026-11-26）。合約已凍結 1.0.0（docs/contract/openapi.yaml）。#22 的承諾：不改 V1，卡 0.8、0.10、0.11 以新遷移檔補 audit_log（前值、後值、理由）與 device（最後使用時間、配對碼）欄位 |
