package restaurant_pos.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 7.7 作廢（PIN）、卡 7.8 待重新結帳的限制＋結束不收費（01-PLAN S4 重開、S7）。 */
class VoidAndRecheckoutTest extends CheckoutTestBase {

    private long session;
    private long checkoutId;

    /** 開桌、送標準單、付清。 */
    private void completed() throws Exception {
        session = openSession();
        submitStandardOrder(session, "r1");
        checkoutId = body(startCheckout(session)).get("id").asLong();
        payInFull(checkoutId);
    }

    /** 完成後讓原桌被新的用餐紀錄占用，再作廢 → 不占桌重開、待重新結帳。 */
    private void pendingRecheckout() throws Exception {
        completed();
        call(post("/api/pos/tables/" + tableOf(session) + "/open"), "{\"guestCount\":1}");
        assertThat(status(voidCheckout(checkoutId, PIN, "打錯金額"))).isEqualTo(200);
    }

    // ---- 7.7 作廢 ----

    @Test
    void 作廢_帳單與付款已作廢_原桌空著占桌重開_發佈結帳作廢() throws Exception {
        completed();
        MvcResult r = voidCheckout(checkoutId, PIN, "打錯金額");
        assertThat(status(r)).isEqualTo(200);
        assertThat(body(r).get("status").asText()).isEqualTo("VOIDED");
        assertThat(checkoutStatus(checkoutId)).isEqualTo("VOIDED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE checkout_id = ? AND status = 'VOIDED'",
                Integer.class, checkoutId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT void_reason FROM checkout WHERE id = ?", String.class, checkoutId))
                .isEqualTo("打錯金額");
        assertThat(jdbc.queryForObject("SELECT voided_by_employee FROM checkout WHERE id = ?", Long.class, checkoutId))
                .isEqualTo(employeeId);
        assertThat(sessionStatus(session)).isEqualTo("OPEN");
        assertThat(occupyingTable(session)).isEqualTo(tableOf(session));
        assertThat(jdbc.queryForObject("SELECT pending_recheckout FROM table_session WHERE id = ?", Boolean.class,
                session)).isFalse();
        assertThat(checkoutEvents.voided).containsExactly(checkoutId);
    }

    @Test
    void 作廢後可重新結帳並付清_依當下設定計算服務費() throws Exception {
        completed();
        voidCheckout(checkoutId, PIN, "重結");
        jdbc.update("INSERT INTO app_setting (setting_key, setting_value, updated_at) VALUES ('service_charge.rate', '0.2', NOW(6))");
        MvcResult again = startCheckout(session);
        assertThat(status(again)).isEqualTo(201);
        JsonNode c = body(again);
        assertThat(c.get("id").asLong()).isNotEqualTo(checkoutId);
        assertThat(c.get("charges").get(0).get("amount").asLong()).isEqualTo(80);
        assertThat(body(payCash(c.get("id").asLong(), "again", 480)).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(sessionStatus(session)).isEqualTo("CLOSED");
    }

    @Test
    void 原桌已被使用_不占桌重開並標記待重新結帳() throws Exception {
        pendingRecheckout();
        assertThat(sessionStatus(session)).isEqualTo("OPEN");
        assertThat(occupyingTable(session)).isNull();
        JsonNode list = body(call(get("/api/pos/sessions/pending-recheckout")));
        assertThat(list).hasSize(1);
        assertThat(list.get(0).get("id").asLong()).isEqualTo(session);
    }

    @Test
    void 原桌已刪除_不占桌重開並標記待重新結帳() throws Exception {
        completed();
        jdbc.update("UPDATE dining_table SET deleted_at = NOW(6) WHERE id = ?", tableOf(session));
        voidCheckout(checkoutId, PIN, "理由");
        assertThat(occupyingTable(session)).isNull();
        assertThat(jdbc.queryForObject("SELECT pending_recheckout FROM table_session WHERE id = ?", Boolean.class,
                session)).isTrue();
    }

    @Test
    void 未完成或已放棄的帳單_CHECKOUT_NOT_VOIDABLE() throws Exception {
        long id = standardCheckout().get("id").asLong();
        MvcResult r = voidCheckout(id, PIN, "理由");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_NOT_VOIDABLE");
        abandon(id);
        assertThat(errorCode(voidCheckout(id, PIN, "理由"))).isEqualTo("CHECKOUT_NOT_VOIDABLE");
    }

    @Test
    void 已作廢的帳單不可再作廢() throws Exception {
        completed();
        voidCheckout(checkoutId, PIN, "理由");
        assertThat(errorCode(voidCheckout(checkoutId, PIN, "理由"))).isEqualTo("CHECKOUT_NOT_VOIDABLE");
    }

    @Test
    void 不是今天營業日_CHECKOUT_VOID_NOT_SAME_DAY() throws Exception {
        completed();
        clock.set(clock.instant().plus(Duration.ofDays(1)));
        MvcResult r = voidCheckout(checkoutId, PIN, "理由");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_VOID_NOT_SAME_DAY");
        assertThat(checkoutStatus(checkoutId)).isEqualTo("COMPLETED");
    }

    @Test
    void 狀態檢查在PIN之前_錯PIN作廢未完成帳單回狀態錯誤() throws Exception {
        long id = standardCheckout().get("id").asLong();
        assertThat(errorCode(voidCheckout(id, "0000", "理由"))).isEqualTo("CHECKOUT_NOT_VOIDABLE");
    }

    @Test
    void PIN錯誤_INVALID_PIN_不改資料() throws Exception {
        completed();
        MvcResult r = voidCheckout(checkoutId, "0000", "理由");
        assertThat(status(r)).isEqualTo(403);
        assertThat(errorCode(r)).isEqualTo("INVALID_PIN");
        assertThat(checkoutStatus(checkoutId)).isEqualTo("COMPLETED");
        assertThat(sessionStatus(session)).isEqualTo("CLOSED");
    }

    @Test
    void 缺理由_VALIDATION_ERROR() throws Exception {
        completed();
        assertThat(errorCode(voidCheckout(checkoutId, PIN, null))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(voidCheckout(checkoutId, "12", "理由"))).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void 任一付款作廢失敗_整筆回滾_VOID_FAILED() throws Exception {
        enableFake();
        session = openSession();
        submitStandardOrder(session, "r1");
        checkoutId = body(startCheckout(session)).get("id").asLong();
        payCash(checkoutId, "p1", 200);
        pay(checkoutId, "p2", "FAKE", 240);
        fake.failVoid = true;
        MvcResult r = voidCheckout(checkoutId, PIN, "理由");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("VOID_FAILED");
        assertThat(checkoutStatus(checkoutId)).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment WHERE checkout_id = ? AND status = 'SUCCESS'",
                Integer.class, checkoutId)).isEqualTo(2);
        assertThat(sessionStatus(session)).isEqualTo("CLOSED");
        assertThat(checkoutEvents.voided).isEmpty();
    }

    @Test
    void 作廢_帳單不存在_CHECKOUT_NOT_FOUND() throws Exception {
        assertThat(errorCode(voidCheckout(999999, PIN, "理由"))).isEqualTo("CHECKOUT_NOT_FOUND");
    }

    // ---- 7.8 待重新結帳的限制 ----

    @Test
    void 待重新結帳_不能點餐_送單_改品項_改人數_改服務費() throws Exception {
        pendingRecheckout();
        assertThat(errorCode(addDraft(session, sideId, 1))).isEqualTo("SESSION_PENDING_RECHECKOUT");
        assertThat(errorCode(submit(session, "r9", null))).isEqualTo("SESSION_PENDING_RECHECKOUT");
        long itemId = detail(session).get("orders").get(0).get("items").get(0).get("id").asLong();
        assertThat(errorCode(modify(itemId, 0, 1, null))).isEqualTo("SESSION_PENDING_RECHECKOUT");
        assertThat(errorCode(call(patch("/api/pos/sessions/" + session + "/guest-count"), "{\"guestCount\":3}")))
                .isEqualTo("SESSION_PENDING_RECHECKOUT");
        assertThat(errorCode(call(put("/api/pos/sessions/" + session + "/service-charge"),
                "{\"enabled\":false}"))).isEqualTo("SESSION_PENDING_RECHECKOUT");
    }

    @Test
    void 待重新結帳_可正常結帳付清() throws Exception {
        pendingRecheckout();
        MvcResult r = startCheckout(session);
        assertThat(status(r)).isEqualTo(201);
        assertThat(body(payCash(body(r).get("id").asLong(), "re", 440)).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(sessionStatus(session)).isEqualTo("CLOSED");
        assertThat(body(call(get("/api/pos/sessions/pending-recheckout")))).isEmpty();
    }

    @Test
    void 待重新結帳_結帳完成後不再標記待重新結帳() throws Exception {
        // 抓 bug 迴圈 #3：結束用餐時沒清掉「待重新結帳」，已結束的用餐紀錄仍回 pendingRecheckout = true
        pendingRecheckout();
        payInFull(body(startCheckout(session)).get("id").asLong());
        assertThat(sessionStatus(session)).isEqualTo("CLOSED");
        JsonNode summary = body(call(get("/api/pos/sessions/" + session))).get("session");
        assertThat(summary.get("status").asText()).isEqualTo("CLOSED");
        assertThat(summary.get("pendingRecheckout").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT pending_recheckout FROM table_session WHERE id = ?", Boolean.class, session))
                .isFalse();
    }

    // ---- 7.8 結束不收費 ----

    @Test
    void 結束不收費_狀態已取消_寫稽核含理由_發佈用餐取消_離開待重新結帳清單() throws Exception {
        pendingRecheckout();
        tableEvents.clear();
        MvcResult r = closeWithoutPayment(session, PIN, "老闆請客");
        assertThat(status(r)).isEqualTo(200);
        assertThat(body(r).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(sessionStatus(session)).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = 'SESSION_CLOSED_WITHOUT_PAYMENT' "
                + "AND target_id = ? AND actor_employee_id = ? AND reason = '老闆請客'", Integer.class,
                String.valueOf(session), employeeId)).isEqualTo(1);
        assertThat(tableEvents.cancelled).containsExactly(session);
        assertThat(body(call(get("/api/pos/sessions/pending-recheckout")))).isEmpty();
    }

    @Test
    void 結束不收費_一般使用中或已結束_SESSION_NOT_OPEN() throws Exception {
        long open = openSession();
        MvcResult r = closeWithoutPayment(open, PIN, "理由");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("SESSION_NOT_OPEN");
        completed();
        assertThat(errorCode(closeWithoutPayment(session, PIN, "理由"))).isEqualTo("SESSION_NOT_OPEN");
    }

    @Test
    void 結束不收費_有結帳中帳單_CHECKOUT_IN_PROGRESS() throws Exception {
        pendingRecheckout();
        startCheckout(session);
        MvcResult r = closeWithoutPayment(session, PIN, "理由");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_IN_PROGRESS");
    }

    @Test
    void 結束不收費_狀態檢查在PIN之前_錯PIN對一般使用中仍回SESSION_NOT_OPEN() throws Exception {
        long open = openSession();
        assertThat(errorCode(closeWithoutPayment(open, "0000", "理由"))).isEqualTo("SESSION_NOT_OPEN");
    }

    @Test
    void 結束不收費_PIN錯誤_理由空白_不存在() throws Exception {
        pendingRecheckout();
        assertThat(errorCode(closeWithoutPayment(session, "0000", "理由"))).isEqualTo("INVALID_PIN");
        assertThat(sessionStatus(session)).isEqualTo("OPEN");
        assertThat(errorCode(closeWithoutPayment(session, PIN, " "))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(closeWithoutPayment(999999, PIN, "理由"))).isEqualTo("SESSION_NOT_FOUND");
    }
}
