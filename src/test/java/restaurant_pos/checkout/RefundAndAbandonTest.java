package restaurant_pos.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 7.5 退回付款（PIN）、卡 7.6 放棄結帳（01-PLAN S7、§4.5 稽核）。 */
class RefundAndAbandonTest extends CheckoutTestBase {

    private long checkoutId;
    private long paymentId;

    private void partiallyPaid() throws Exception {
        checkoutId = standardCheckout().get("id").asLong();
        paymentId = body(payCash(checkoutId, "p1", 200)).get("payments").get(0).get("id").asLong();
    }

    // ---- 7.5 退回付款 ----

    @Test
    void 退回成功付款_付款已退回_扣回已付_寫稽核() throws Exception {
        partiallyPaid();
        MvcResult r = refund(checkoutId, paymentId, PIN, "客人改刷別張");
        assertThat(status(r)).isEqualTo(200);
        JsonNode c = body(r);
        assertThat(c.get("paid").asLong()).isZero();
        assertThat(c.get("unpaid").asLong()).isEqualTo(440);
        assertThat(c.get("payments").get(0).get("status").asText()).isEqualTo("REFUNDED");
        assertThat(c.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(jdbc.queryForObject("SELECT refund_reason FROM payment WHERE id = ?", String.class, paymentId))
                .isEqualTo("客人改刷別張");
        assertThat(jdbc.queryForObject("SELECT refunded_by_employee FROM payment WHERE id = ?", Long.class, paymentId))
                .isEqualTo(employeeId);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = 'PAYMENT_REFUNDED' "
                + "AND target_id = ? AND actor_employee_id = ? AND reason = '客人改刷別張'", Integer.class,
                String.valueOf(paymentId), employeeId)).isEqualTo(1);
    }

    @Test
    void 退回後扣回找零_再付可完成() throws Exception {
        enableFake();
        checkoutId = standardCheckout().get("id").asLong();
        payCash(checkoutId, "p1", 100);
        // 現金 100 ＋ FAKE 300 ＝ 已付 400；退回 FAKE 後已付 100、未付 340；再付現金 400 找零 60
        JsonNode c = body(pay(checkoutId, "p2", "FAKE", 300));
        long fakeId = c.get("payments").get(1).get("id").asLong();
        assertThat(c.get("paid").asLong()).isEqualTo(400);
        JsonNode after = body(refund(checkoutId, fakeId, PIN, "退掉"));
        assertThat(after.get("paid").asLong()).isEqualTo(100);
        assertThat(after.get("change").asLong()).isZero();
        assertThat(after.get("unpaid").asLong()).isEqualTo(340);
        assertThat(body(payCash(checkoutId, "p3", 400)).get("change").asLong()).isEqualTo(60);
    }

    @Test
    void 帳單不在結帳中_CHECKOUT_NOT_IN_PROGRESS() throws Exception {
        checkoutId = standardCheckout().get("id").asLong();
        paymentId = body(payCash(checkoutId, "p1", 440)).get("payments").get(0).get("id").asLong();
        MvcResult r = refund(checkoutId, paymentId, PIN, "理由");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_NOT_IN_PROGRESS");
    }

    @Test
    void 已退回或失敗的付款_PAYMENT_NOT_REFUNDABLE() throws Exception {
        partiallyPaid();
        refund(checkoutId, paymentId, PIN, "第一次");
        MvcResult r = refund(checkoutId, paymentId, PIN, "第二次");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("PAYMENT_NOT_REFUNDABLE");

        enableFake();
        fake.failPay = true;
        pay(checkoutId, "pf", "FAKE", 100);
        long failedId = jdbc.queryForObject("SELECT id FROM payment WHERE payment_key = 'pf'", Long.class);
        assertThat(errorCode(refund(checkoutId, failedId, PIN, "失敗的"))).isEqualTo("PAYMENT_NOT_REFUNDABLE");
    }

    @Test
    void 狀態檢查在PIN之前_錯PIN對不可退回的付款仍回狀態錯誤() throws Exception {
        partiallyPaid();
        refund(checkoutId, paymentId, PIN, "第一次");
        assertThat(errorCode(refund(checkoutId, paymentId, "0000", "x"))).isEqualTo("PAYMENT_NOT_REFUNDABLE");
    }

    @Test
    void PIN錯誤_INVALID_PIN_不改資料() throws Exception {
        partiallyPaid();
        MvcResult r = refund(checkoutId, paymentId, "0000", "理由");
        assertThat(status(r)).isEqualTo(403);
        assertThat(errorCode(r)).isEqualTo("INVALID_PIN");
        assertThat(jdbc.queryForObject("SELECT status FROM payment WHERE id = ?", String.class, paymentId))
                .isEqualTo("SUCCESS");
    }

    @Test
    void 缺PIN或理由_VALIDATION_ERROR() throws Exception {
        partiallyPaid();
        assertThat(errorCode(refund(checkoutId, paymentId, null, "理由"))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(refund(checkoutId, paymentId, PIN, "  "))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(refund(checkoutId, paymentId, PIN, "x".repeat(256)))).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void 付款不存在或不屬於此帳單_NOT_FOUND() throws Exception {
        partiallyPaid();
        assertThat(errorCode(refund(checkoutId, 999999, PIN, "理由"))).isEqualTo("NOT_FOUND");
        long other = standardCheckout().get("id").asLong();
        MvcResult r = refund(other, paymentId, PIN, "理由");
        assertThat(status(r)).isEqualTo(404);
        assertThat(errorCode(r)).isEqualTo("NOT_FOUND");
        assertThat(errorCode(refund(999999, paymentId, PIN, "理由"))).isEqualTo("CHECKOUT_NOT_FOUND");
    }

    @Test
    void 處理器作廢失敗_整筆回滾_VOID_FAILED() throws Exception {
        enableFake();
        checkoutId = standardCheckout().get("id").asLong();
        paymentId = body(pay(checkoutId, "p1", "FAKE", 200)).get("payments").get(0).get("id").asLong();
        fake.failVoid = true;
        MvcResult r = refund(checkoutId, paymentId, PIN, "理由");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("VOID_FAILED");
        assertThat(jdbc.queryForObject("SELECT status FROM payment WHERE id = ?", String.class, paymentId))
                .isEqualTo("SUCCESS");
        assertThat(auditCount("PAYMENT_REFUNDED")).isZero();
    }

    @Test
    void 付款方式之後被停用_仍可退回() throws Exception {
        partiallyPaid();
        jdbc.update("UPDATE payment_method SET enabled = FALSE WHERE code = 'CASH'");
        assertThat(status(refund(checkoutId, paymentId, PIN, "理由"))).isEqualTo(200);
    }

    // ---- 7.6 放棄結帳 ----

    @Test
    void 放棄結帳_帳單已放棄_紀錄保留_清除旗標_寫稽核_可再點餐() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long id = body(startCheckout(s)).get("id").asLong();
        MvcResult r = abandon(id);
        assertThat(status(r)).isEqualTo(200);
        assertThat(body(r).get("status").asText()).isEqualTo("ABANDONED");
        assertThat(checkoutStatus(id)).isEqualTo("ABANDONED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM checkout_line WHERE checkout_id = ?", Integer.class, id))
                .isEqualTo(2);
        assertThat(checkoutFlag(s)).isFalse();
        assertThat(auditCount("CHECKOUT_ABANDONED")).isEqualTo(1);
        assertThat(status(addDraft(s, sideId, 1))).isIn(200, 201);
    }

    @Test
    void 放棄後可再開始結帳_建立新帳單() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long first = body(startCheckout(s)).get("id").asLong();
        abandon(first);
        MvcResult again = startCheckout(s);
        assertThat(status(again)).isEqualTo(201);
        assertThat(body(again).get("id").asLong()).isNotEqualTo(first);
    }

    @Test
    void 有成功付款_CHECKOUT_HAS_PAYMENTS_先退回才可放棄() throws Exception {
        partiallyPaid();
        MvcResult r = abandon(checkoutId);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_HAS_PAYMENTS");
        refund(checkoutId, paymentId, PIN, "退回");
        assertThat(status(abandon(checkoutId))).isEqualTo(200);
    }

    @Test
    void 只有失敗付款_可以放棄() throws Exception {
        enableFake();
        fake.failPay = true;
        checkoutId = standardCheckout().get("id").asLong();
        pay(checkoutId, "pf", "FAKE", 100);
        assertThat(status(abandon(checkoutId))).isEqualTo(200);
    }

    @Test
    void 已完成或已放棄_CHECKOUT_NOT_IN_PROGRESS() throws Exception {
        long id = standardCheckout().get("id").asLong();
        payInFull(id);
        assertThat(errorCode(abandon(id))).isEqualTo("CHECKOUT_NOT_IN_PROGRESS");
        long other = standardCheckout().get("id").asLong();
        abandon(other);
        assertThat(errorCode(abandon(other))).isEqualTo("CHECKOUT_NOT_IN_PROGRESS");
    }

    @Test
    void 放棄_帳單不存在_CHECKOUT_NOT_FOUND() throws Exception {
        MvcResult r = abandon(999999);
        assertThat(status(r)).isEqualTo(404);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_NOT_FOUND");
    }
}
