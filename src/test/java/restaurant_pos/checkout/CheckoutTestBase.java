package restaurant_pos.checkout;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.order.OrderTestBase;
import restaurant_pos.support.CheckoutEventProbe;
import restaurant_pos.support.FakePaymentProcessor;

/**
 * 結帳測試的共用輔助。標準單（{@link #submitStandardOrder}）：牛肉麵×2（加麵 +20）＝340、小菜×1＝60，
 * 小計 400、服務費 10% ＝ 40、總計 440。
 */
abstract class CheckoutTestBase extends OrderTestBase {

    @Autowired
    protected CheckoutEventProbe checkoutEvents;

    @Autowired
    protected FakePaymentProcessor fake;

    @BeforeEach
    void setUpCheckout() {
        checkoutEvents.clear();
        fake.reset();
    }

    @AfterEach
    void restorePaymentMethods() {
        jdbc.update("DELETE FROM payment_method WHERE code <> 'CASH'");
        jdbc.update("UPDATE payment_method SET enabled = TRUE, display_order = 1, name = '現金' WHERE code = 'CASH'");
        fake.reset();
    }

    protected void enableFake() {
        jdbc.update("INSERT INTO payment_method (code, name, enabled, display_order) VALUES ('FAKE', '測試', TRUE, 9)");
    }

    protected MvcResult startCheckout(long sessionId) throws Exception {
        return call(post("/api/pos/sessions/" + sessionId + "/checkout"));
    }

    /** 開桌、送標準單、開始結帳，回傳帳單 JSON。 */
    protected JsonNode standardCheckout() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "req-std");
        return body(startCheckout(s));
    }

    protected MvcResult pay(long checkoutId, String key, String method, Object amount) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        if (key != null) {
            m.put("paymentKey", key);
        }
        if (method != null) {
            m.put("methodCode", method);
        }
        if (amount != null) {
            m.put("receivedAmount", amount);
        }
        return call(post("/api/pos/checkouts/" + checkoutId + "/payments"), json.writeValueAsString(m));
    }

    protected MvcResult payCash(long checkoutId, String key, long amount) throws Exception {
        return pay(checkoutId, key, "CASH", amount);
    }

    protected MvcResult refund(long checkoutId, long paymentId, String pin, String reason) throws Exception {
        return call(post("/api/pos/checkouts/" + checkoutId + "/payments/" + paymentId + "/refund"),
                pinReason(pin, reason));
    }

    protected MvcResult abandon(long checkoutId) throws Exception {
        return call(post("/api/pos/checkouts/" + checkoutId + "/abandon"));
    }

    protected MvcResult voidCheckout(long checkoutId, String pin, String reason) throws Exception {
        return call(post("/api/pos/checkouts/" + checkoutId + "/void"), pinReason(pin, reason));
    }

    protected MvcResult closeWithoutPayment(long sessionId, String pin, String reason) throws Exception {
        return call(post("/api/pos/sessions/" + sessionId + "/close-without-payment"), pinReason(pin, reason));
    }

    protected MvcResult receipt(long checkoutId) throws Exception {
        return call(get("/api/pos/checkouts/" + checkoutId + "/receipt"));
    }

    protected String checkoutStatus(long checkoutId) {
        return jdbc.queryForObject("SELECT status FROM checkout WHERE id = ?", String.class, checkoutId);
    }

    protected boolean checkoutFlag(long sessionId) {
        return jdbc.queryForObject("SELECT checkout_in_progress FROM table_session WHERE id = ?", Boolean.class,
                sessionId);
    }

    protected Long occupyingTable(long sessionId) {
        return jdbc.queryForObject("SELECT occupying_table_id FROM table_session WHERE id = ?", Long.class, sessionId);
    }

    protected long tableOf(long sessionId) {
        return jdbc.queryForObject("SELECT table_id FROM table_session WHERE id = ?", Long.class, sessionId);
    }

    protected int auditCount(String action) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM audit_log WHERE action = ?", Integer.class, action);
    }

    /** 付清標準帳單（440）。 */
    protected JsonNode payInFull(long checkoutId) throws Exception {
        return body(payCash(checkoutId, "full-" + checkoutId, 440));
    }
}
