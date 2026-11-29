package restaurant_pos.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 8.2：顧客送單服務（01-PLAN S8「送單流程」、§4.5 防濫用、§4.6 顧客送單冪等與併發保證）。 */
class CustomerSubmitTest extends CustomerTestBase {

    @Test
    void 送單_201_建立來源顧客的正式單_寫歷史_發佈訂單送出() throws Exception {
        long s = openSession();
        MvcResult r = standardCustomerOrder(s, "c1");
        assertThat(status(r)).isEqualTo(201);
        JsonNode b = body(r);
        assertThat(b.get("batchNo").asInt()).isEqualTo(1);
        assertThat(b.get("itemCount").asInt()).isEqualTo(1);
        assertThat(b.get("replayed").asBoolean()).isFalse();
        Map<String, Object> row = jdbc.queryForMap("SELECT source, status, note, content_hash FROM orders WHERE session_id = ?", s);
        assertThat(row.get("source")).isEqualTo("CUSTOMER");
        assertThat(row.get("status")).isEqualTo("SUBMITTED");
        assertThat(row.get("note")).isEqualTo("不要香菜");
        assertThat((String) row.get("content_hash")).hasSize(64);
        JsonNode item = detail(s).get("orders").get(0).get("items").get(0);
        assertThat(item.get("unitPrice").asLong()).isEqualTo(170);
        assertThat(item.get("note").asText()).isEqualTo("少辣");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_history WHERE session_id = ? AND action = 'SUBMITTED'",
                Integer.class, s)).isEqualTo(1);
        assertThat(orderEvents.events).hasSize(1);
    }

    @Test
    void 批次號接在服務員的單之後() throws Exception {
        long s = openSession();
        addDraft(s, sideId, 1);
        submit(s, "staff-1", null);
        assertThat(body(standardCustomerOrder(s, "c1")).get("batchNo").asInt()).isEqualTo(2);
    }

    @Test
    void 同請求編號同內容_回200原結果_不重複建單() throws Exception {
        long s = openSession();
        standardCustomerOrder(s, "c1");
        advanceSeconds(5);
        MvcResult again = standardCustomerOrder(s, "c1");
        assertThat(status(again)).isEqualTo(200);
        assertThat(body(again).get("replayed").asBoolean()).isTrue();
        assertThat(body(again).get("batchNo").asInt()).isEqualTo(1);
        assertThat(orderCount(s)).isEqualTo(1);
    }

    @Test
    void 同請求編號不同內容_DUPLICATE_REQUEST() throws Exception {
        long s = openSession();
        standardCustomerOrder(s, "c1");
        advanceSeconds(5);
        MvcResult r = customerSubmit(s, tokenOf(s), "c1", List.of(line(sideId, 1, null)), null);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("DUPLICATE_REQUEST");
    }

    @Test
    void 過期不可送新單_但同請求重送仍取得原結果() throws Exception {
        long s = openSession();
        standardCustomerOrder(s, "c1");
        advanceSeconds(4 * 3600);
        assertThat(status(standardCustomerOrder(s, "c1"))).isEqualTo(200);
        MvcResult r = standardCustomerOrder(s, "c2");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("QR_EXPIRED");
    }

    @Test
    void 結帳中_CHECKOUT_IN_PROGRESS() throws Exception {
        long s = openSession();
        standardCustomerOrder(s, "c1");
        call(post("/api/pos/sessions/" + s + "/checkout"));
        advanceSeconds(5);
        assertThat(errorCode(standardCustomerOrder(s, "c2"))).isEqualTo("CHECKOUT_IN_PROGRESS");
    }

    @Test
    void 待重新結帳_SESSION_PENDING_RECHECKOUT() throws Exception {
        long s = openSession();
        jdbc.update("UPDATE table_session SET pending_recheckout = TRUE, occupying_table_id = NULL WHERE id = ?", s);
        assertThat(errorCode(standardCustomerOrder(s, "c1"))).isEqualTo("SESSION_PENDING_RECHECKOUT");
    }

    @Test
    void 用餐已結束或已取消_SESSION_NOT_OPEN() throws Exception {
        long s = openSession();
        jdbc.update("UPDATE table_session SET status = 'CLOSED', occupying_table_id = NULL WHERE id = ?", s);
        MvcResult r = standardCustomerOrder(s, "c1");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("SESSION_NOT_OPEN");
    }

    @Test
    void 送單間隔不到1秒_CUSTOMER_ORDER_TOO_FAST_滿1秒可送() throws Exception {
        long s = openSession();
        standardCustomerOrder(s, "c1");
        MvcResult r = standardCustomerOrder(s, "c2");
        assertThat(status(r)).isEqualTo(429);
        assertThat(errorCode(r)).isEqualTo("CUSTOMER_ORDER_TOO_FAST");
        advanceSeconds(1);
        assertThat(status(standardCustomerOrder(s, "c3"))).isEqualTo(201);
    }

    @Test
    void 服務員出單不影響顧客送單間隔() throws Exception {
        long s = openSession();
        addDraft(s, sideId, 1);
        submit(s, "staff-1", null);
        assertThat(status(standardCustomerOrder(s, "c1"))).isEqualTo(201);
    }

    @Test
    void 單張超過30項_CUSTOMER_ORDER_LIMIT_30項可以() throws Exception {
        long s = openSession();
        List<Map<String, Object>> thirtyOne = new ArrayList<>(Collections.nCopies(31, line(sideId, 1, null)));
        MvcResult r = customerSubmit(s, tokenOf(s), "c1", thirtyOne, null);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("CUSTOMER_ORDER_LIMIT");
        MvcResult ok = customerSubmit(s, tokenOf(s), "c2", thirtyOne.subList(0, 30), null);
        assertThat(status(ok)).isEqualTo(201);
        assertThat(body(ok).get("itemCount").asInt()).isEqualTo(30);
    }

    @Test
    void 正式單已達50張_CUSTOMER_ORDER_LIMIT() throws Exception {
        long s = openSession();
        for (int i = 1; i <= 50; i++) {
            jdbc.update("INSERT INTO orders (session_id, batch_no, status, source, note, version, created_at, submitted_at) "
                    + "VALUES (?, ?, 'SUBMITTED', 'STAFF', '', 0, NOW(6), NOW(6))", s, i);
        }
        MvcResult r = standardCustomerOrder(s, "c1");
        assertThat(errorCode(r)).isEqualTo("CUSTOMER_ORDER_LIMIT");
    }

    @Test
    void 任一品項不可售_整張失敗() throws Exception {
        long s = openSession();
        jdbc.update("UPDATE menu_item SET active = FALSE WHERE id = ?", sideId);
        MvcResult r = customerSubmit(s, tokenOf(s), "c1", List.of(line(beefId, 1, null), line(sideId, 1, null)), null);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("MENU_ITEM_NOT_SELLABLE");
        assertThat(orderCount(s)).isZero();
    }

    @Test
    void 品項不存在_MENU_ITEM_NOT_FOUND() throws Exception {
        long s = openSession();
        assertThat(errorCode(customerSubmit(s, tokenOf(s), "c1", List.of(line(999999, 1, null)), null)))
                .isEqualTo("MENU_ITEM_NOT_FOUND");
    }

    @Test
    void 選項驗證失敗_錯誤碼依S5() throws Exception {
        long s = openSession();
        assertThat(errorCode(customerSubmit(s, tokenOf(s), "c1", List.of(line(spicyId, 1, null)), null)))
                .isEqualTo("MODIFIER_GROUP_SELECTION_OUT_OF_RANGE");
        assertThat(errorCode(customerSubmit(s, tokenOf(s), "c2", List.of(line(beefId, 1, null, mildId, 1)), null)))
                .isEqualTo("INVALID_MODIFIER_SELECTION");
        assertThat(errorCode(customerSubmit(s, tokenOf(s), "c3", List.of(line(beefId, 100, null)), null)))
                .isEqualTo("INVALID_QUANTITY");
    }

    @Test
    void 格式錯誤_VALIDATION_ERROR() throws Exception {
        long s = openSession();
        String t = tokenOf(s);
        assertThat(errorCode(customerSubmit(s, t, null, List.of(line(sideId, 1, null)), null))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(customerSubmit(s, t, "有中文", List.of(line(sideId, 1, null)), null))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(customerSubmit(s, t, "c1", List.of(), null))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(customerSubmit(s, t, "c1", null, null))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(customerSubmit(s, t, "c1", List.of(line(sideId, 1, null)), "x".repeat(256))))
                .isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void token錯誤_401_SESSION_TOKEN_INVALID_不建單() throws Exception {
        long s = openSession();
        MvcResult r = customerSubmit(s, "wrong", "c1", List.of(line(sideId, 1, null)), null);
        assertThat(status(r)).isEqualTo(401);
        assertThat(errorCode(r)).isEqualTo("SESSION_TOKEN_INVALID");
        assertThat(errorCode(customerSubmit(999999, tokenOf(s), "c1", List.of(line(sideId, 1, null)), null)))
                .isEqualTo("SESSION_TOKEN_INVALID");
        assertThat(orderCount(s)).isZero();
    }

    @Test
    void 同時送同一請求編號_只建立一張單_其餘重播() throws Exception {
        long s = openSession();
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            results.add(pool.submit(() -> {
                start.await();
                return standardCustomerOrder(s, "same");
            }));
        }
        start.countDown();
        int created = 0;
        for (Future<MvcResult> f : results) {
            MvcResult r = f.get();
            assertThat(status(r)).isIn(200, 201);
            if (status(r) == 201) {
                created++;
            }
            assertThat(body(r).get("batchNo").asInt()).isEqualTo(1);
        }
        pool.shutdown();
        assertThat(created).isEqualTo(1);
        assertThat(orderCount(s)).isEqualTo(1);
        assertThat(orderEvents.events).hasSize(1);
    }
}
