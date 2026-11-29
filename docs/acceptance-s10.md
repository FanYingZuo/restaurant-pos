# S10 Swagger 手動驗收清單（卡 10.3，步驟 5～12）

> 規格出處：`docs/plan/01-PLAN.md` §5 S10。自動化版本見 `src/test/java/restaurant_pos/EndToEndTest.java`（步驟 1～16 全部通過）。
> 本清單由使用者在開發環境以 Swagger 手動走一次；每一步打勾。**不要把任何 PIN、憑證、配對碼、token 的值寫進本檔或回報。**

## 0 事前準備（步驟 1～4，可用 Swagger 或照 `docs/operations.md`）

- [ ] 依 `docs/operations.md` §2～§3 啟動 MySQL 與應用程式（開發環境），開啟 <http://localhost:8080/swagger-ui/index.html>。
- [ ] 依 `docs/operations.md` §5 用主控台的配對碼配對 POS，在 Swagger **Authorize → DeviceToken** 填入憑證。
- [ ] 以首位店長 PIN 呼叫 `POST /api/staff/unlock`（function＝`EMPLOYEE_MANAGE`），在 **Authorize → UnlockToken** 填入；`POST /api/staff/employees` 新增員工 B（自訂 PIN）；B 以 `POST /api/staff/clock-in` 上班。
- [ ] 解鎖 `TABLE_LAYOUT`，`POST /api/pos/tables` 建立桌位 A1（SQUARE、寬高相同）。
- [ ] `POST /api/pos/menu/categories`「麵食」；`POST /api/pos/menu/items`「牛肉麵」150、K1、`active: true`；
      `POST /api/pos/menu/items/{id}/modifier-groups`「加料」最少 0、最多 2、不可重複；
      `POST /api/pos/menu/modifier-groups/{id}/modifiers`「加麵」+20、「加蛋」+15；「小菜」60、K2、`active: true`。
- [ ] 另配對一台 KDS（解鎖 `DEVICE_MANAGE` → `POST /api/staff/devices` → `POST /api/pairing`），步驟 6～8 查 KDS 清單時改用它的憑證。

## 1 步驟 5～12

| 步驟 | 操作（Swagger） | 預期 | 結果 |
| --- | --- | --- | --- |
| 5 | `POST /api/pos/tables/{A1}/open`，`guestCount: 4` | 201；`billNo` 為 `001`；回應**沒有** token 欄位 | [ ] |
| 5 | `GET /api/pos/sessions/{id}/qr` | 200，`image/png` 圖片可顯示 | [ ] |
| 6 | 用手機掃描上一步的 QR 圖片，取得網址 `#t=` 後的 token（只在本機使用，不要貼到任何地方），在 **Authorize → SessionToken** 填入；`POST /api/customer/sessions/{id}/orders`：牛肉麵 ×2、選項加麵 ×1、`note` 隨意 | 201；`batchNo` 1 | [ ] |
| 6 | 以 KDS 憑證 `GET /api/kds/stations/K1/items` | `items` 1 筆（牛肉麵 ×2） | [ ] |
| 7 | `POST /api/pos/sessions/{id}/draft/items` 小菜 ×1 → `POST .../draft/submit`（`requestId` 自訂） | `batchNo` 2；K2 清單 1 筆 | [ ] |
| 8 | KDS：牛肉麵 `.../start` 再 `.../complete`（帶清單上的 `version`）；小菜直接 `.../complete` | 皆 200；K1、K2 清單變空 | [ ] |
| 9 | `PATCH /api/pos/order-items/{小菜}` 或 `POST .../cancel` | 409 `ORDER_ITEM_ALREADY_READY` | [ ] |
| 10 | 再送一項小菜（`batchNo` 3），`POST /api/pos/order-items/{id}/cancel`，B 的 PIN，理由「客人不要了」 | 200，狀態 `CANCELLED` | [ ] |
| 11 | `POST /api/pos/sessions/{id}/checkout` | 201；`subtotal` 400、服務費 40、`total` 440、`quickAmounts` [440, 500, 1000] | [ ] |
| 12 | `POST /api/pos/checkouts/{id}/payments`：`CASH` 實收 200 | `unpaid` 240 | [ ] |
| 12 | 再付 `CASH` 實收 500（新的 `paymentKey`） | `COMPLETED`；第二筆入帳 240、`change` 260；`GET /api/pos/tables` 中 A1 `inUse` 為 false | [ ] |
| 12 | `GET /api/pos/checkouts/{id}/receipt` | 桌號 A1、帳單 001、小計 400、服務費 40、總計 440、兩筆付款、找零 260；`text` 為收據文字 | [ ] |

## 2 第一部分驗收

- [ ] `mvn test` 全部通過（S0～S10）。
- [ ] 上表全部打勾後，回覆「好」，卡 10.3 與第一部分才算完成。
