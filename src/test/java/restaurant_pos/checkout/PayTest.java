package restaurant_pos.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 7.4：付款（01-PLAN S7「付款」「現金入帳」、§4.6 冪等與付款併發保證）。 */
class PayTest extends CheckoutTestBase {

    @Test
    void 部分付款_入帳200_未付240_仍結帳中() throws Exception {
        JsonNode c = standardCheckout();
        long id = c.get("id").asLong();
        MvcResult r = payCash(id, "p1", 200);
        assertThat(status(r)).isEqualTo(200);
        JsonNode after = body(r);
        assertThat(after.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(after.get("paid").asLong()).isEqualTo(200);
        assertThat(after.get("unpaid").asLong()).isEqualTo(240);
        assertThat(after.get("change").asLong()).isZero();
        assertThat(after.get("quickAmounts").toString()).isEqualTo("[240,300,500,1000]");
        JsonNode p = after.get("payments").get(0);
        assertThat(p.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(p.get("receivedAmount").asLong()).isEqualTo(200);
        assertThat(p.get("appliedAmount").asLong()).isEqualTo(200);
        assertThat(p.get("methodCode").asText()).isEqualTo("CASH");
        assertThat(p.get("paymentKey").asText()).isEqualTo("p1");
        assertThat(checkoutEvents.completed).isEmpty();
    }

    @Test
    void 付足額_入帳到未付其餘找零_完成帳單_結束用餐_釋放桌位_發佈結帳完成() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long id = body(startCheckout(s)).get("id").asLong();
        payCash(id, "p1", 200);
        JsonNode done = body(payCash(id, "p2", 500));
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(done.get("paid").asLong()).isEqualTo(440);
        assertThat(done.get("change").asLong()).isEqualTo(260);
        assertThat(done.get("unpaid").asLong()).isZero();
        assertThat(done.get("quickAmounts")).isEmpty();
        assertThat(done.get("completedAt").isNull()).isFalse();
        JsonNode second = done.get("payments").get(1);
        assertThat(second.get("appliedAmount").asLong()).isEqualTo(240);
        assertThat(second.get("changeAmount").asLong()).isEqualTo(260);
        assertThat(sessionStatus(s)).isEqualTo("CLOSED");
        assertThat(occupyingTable(s)).isNull();
        assertThat(checkoutFlag(s)).isFalse();
        assertThat(checkoutEvents.completed).containsExactly(id);
    }

    @Test
    void 剛好付清_無找零() throws Exception {
        long id = standardCheckout().get("id").asLong();
        JsonNode done = body(payCash(id, "p1", 440));
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(done.get("change").asLong()).isZero();
    }

    @Test
    void 同付款鍵同內容_回目前帳單_不重複入帳() throws Exception {
        long id = standardCheckout().get("id").asLong();
        payCash(id, "p1", 200);
        MvcResult again = payCash(id, "p1", 200);
        assertThat(status(again)).isEqualTo(200);
        assertThat(body(again).get("paid").asLong()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE checkout_id = ?", Integer.class, id))
                .isEqualTo(1);
    }

    @Test
    void 同付款鍵不同金額或方式_PAYMENT_IDEMPOTENCY_CONFLICT() throws Exception {
        enableFake();
        long id = standardCheckout().get("id").asLong();
        payCash(id, "p1", 200);
        MvcResult r = payCash(id, "p1", 300);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("PAYMENT_IDEMPOTENCY_CONFLICT");
        assertThat(errorCode(pay(id, "p1", "FAKE", 200))).isEqualTo("PAYMENT_IDEMPOTENCY_CONFLICT");
    }

    @Test
    void 冪等在狀態檢查之前_帳單完成後重送同鍵仍回200() throws Exception {
        long id = standardCheckout().get("id").asLong();
        payCash(id, "p1", 440);
        MvcResult replay = payCash(id, "p1", 440);
        assertThat(status(replay)).isEqualTo(200);
        assertThat(body(replay).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(checkoutEvents.completed).hasSize(1);
    }

    @Test
    void 帳單已完成_新付款鍵_CHECKOUT_NOT_IN_PROGRESS() throws Exception {
        long id = standardCheckout().get("id").asLong();
        payCash(id, "p1", 440);
        MvcResult r = payCash(id, "p2", 100);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_NOT_IN_PROGRESS");
    }

    @Test
    void 付款方式停用或不存在_PAYMENT_METHOD_DISABLED() throws Exception {
        long id = standardCheckout().get("id").asLong();
        assertThat(errorCode(pay(id, "p1", "NOPE", 100))).isEqualTo("PAYMENT_METHOD_DISABLED");
        jdbc.update("UPDATE payment_method SET enabled = FALSE WHERE code = 'CASH'");
        MvcResult r = payCash(id, "p2", 100);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("PAYMENT_METHOD_DISABLED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment", Integer.class)).isZero();
    }

    @Test
    void 實收不大於0或有小數_PAYMENT_AMOUNT_INVALID() throws Exception {
        long id = standardCheckout().get("id").asLong();
        for (Object amount : new Object[] {0, -100, 100.5}) {
            MvcResult r = pay(id, "k" + amount.hashCode(), "CASH", amount);
            assertThat(status(r)).as(String.valueOf(amount)).isEqualTo(400);
            assertThat(errorCode(r)).isEqualTo("PAYMENT_AMOUNT_INVALID");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment", Integer.class)).isZero();
    }

    @Test
    void 實收為整數值的小數表示_視為整數() throws Exception {
        long id = standardCheckout().get("id").asLong();
        MvcResult r = pay(id, "p1", "CASH", 100.0);
        assertThat(status(r)).isEqualTo(200);
        assertThat(body(r).get("paid").asLong()).isEqualTo(100);
    }

    @Test
    void 格式錯誤_VALIDATION_ERROR() throws Exception {
        long id = standardCheckout().get("id").asLong();
        assertThat(errorCode(pay(id, null, "CASH", 100))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(pay(id, "有中文", "CASH", 100))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(pay(id, "x".repeat(65), "CASH", 100))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(pay(id, "p1", null, 100))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(pay(id, "p1", "CASH", null))).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void 帳單不存在_CHECKOUT_NOT_FOUND() throws Exception {
        MvcResult r = payCash(999999, "p1", 100);
        assertThat(status(r)).isEqualTo(404);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_NOT_FOUND");
    }

    @Test
    void 處理器失敗_標記失敗_交易仍提交_回PAYMENT_FAILED() throws Exception {
        enableFake();
        fake.failPay = true;
        long id = standardCheckout().get("id").asLong();
        MvcResult r = pay(id, "p1", "FAKE", 440);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("PAYMENT_FAILED");
        assertThat(jdbc.queryForObject("SELECT status FROM payment WHERE checkout_id = ? AND payment_key = 'p1'",
                String.class, id)).isEqualTo("FAILED");
        assertThat(checkoutStatus(id)).isEqualTo("IN_PROGRESS");
        // 失敗後可用新付款鍵再付
        fake.failPay = false;
        assertThat(body(pay(id, "p2", "FAKE", 440)).get("status").asText()).isEqualTo("COMPLETED");
    }

    @Test
    void 同時付足額_只有一筆完成_不超收() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long id = body(startCheckout(s)).get("id").asLong();
        int threads = 6;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final String key = "c" + i;
            results.add(pool.submit(() -> {
                start.await();
                return payCash(id, key, 440);
            }));
        }
        start.countDown();
        int ok = 0;
        for (Future<MvcResult> f : results) {
            MvcResult r = f.get();
            if (status(r) == 200) {
                ok++;
            } else {
                assertThat(status(r)).isEqualTo(409);
                assertThat(errorCode(r)).isIn("CHECKOUT_NOT_IN_PROGRESS", "CONCURRENT_MODIFICATION");
            }
        }
        pool.shutdown();
        assertThat(ok).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE checkout_id = ? AND status = 'SUCCESS'",
                Integer.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT SUM(applied_amount) FROM payment WHERE checkout_id = ? AND status = 'SUCCESS'",
                Long.class, id)).isEqualTo(440);
        assertThat(checkoutStatus(id)).isEqualTo("COMPLETED");
        assertThat(checkoutEvents.completed).hasSize(1);
    }
}
