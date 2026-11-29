package restaurant_pos.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.checkout.PaymentProcessor.PaymentOutcome;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.shared.security.DeviceType;
import restaurant_pos.support.AbstractIntegrationTest;

/** 卡 7.2：付款方式表、處理器介面、現金處理器（01-PLAN S7「付款方式擴充」）。 */
class PaymentMethodTest extends AbstractIntegrationTest {

    @Autowired
    private PaymentProcessorRegistry registry;

    private TestDevice pos;

    /** payment_method 不會被測試重置清掉，所以每個測試後還原成只有啟用的 CASH。 */
    @AfterEach
    void restoreSeed() {
        jdbc.update("DELETE FROM payment_method WHERE code <> 'CASH'");
        jdbc.update("UPDATE payment_method SET enabled = TRUE, display_order = 1, name = '現金' WHERE code = 'CASH'");
    }

    private JsonNode list() throws Exception {
        pos = registerDevice(DeviceType.POS);
        MvcResult r = mvc.perform(get("/api/pos/payment-methods").header("X-Device-Token", pos.token())).andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void addMethod(String code, String name, boolean enabled, int order) {
        jdbc.update("INSERT INTO payment_method (code, name, enabled, display_order) VALUES (?, ?, ?, ?)",
                code, name, enabled, order);
    }

    // ---- 表與種子 ----

    @Test
    void 種子只有一筆啟用的現金() throws Exception {
        JsonNode methods = list();
        assertThat(methods).hasSize(1);
        assertThat(methods.get(0).get("code").asText()).isEqualTo("CASH");
        assertThat(methods.get(0).get("enabled").asBoolean()).isTrue();
        assertThat(methods.get(0).get("displayOrder").asInt()).isEqualTo(1);
    }

    @Test
    void 代碼不可重複() {
        assertThatThrownBy(() -> addMethod("CASH", "重複", true, 9)).isInstanceOf(Exception.class);
    }

    // ---- 清單 API ----

    @Test
    void 清單依排序_停用的仍列出() throws Exception {
        addMethod("CARD", "刷卡", false, 0);
        addMethod("VOUCHER", "禮券", true, 5);
        JsonNode methods = list();
        assertThat(methods).hasSize(3);
        assertThat(methods.get(0).get("code").asText()).isEqualTo("CARD");
        assertThat(methods.get(0).get("enabled").asBoolean()).isFalse();
        assertThat(methods.get(1).get("code").asText()).isEqualTo("CASH");
        assertThat(methods.get(2).get("code").asText()).isEqualTo("VOUCHER");
    }

    @Test
    void 清單欄位只有代碼_名稱_啟用_排序() throws Exception {
        JsonNode first = list().get(0);
        List<String> names = new java.util.ArrayList<>();
        first.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("code", "name", "enabled", "displayOrder");
    }

    @Test
    void 清單只有POS可呼叫() throws Exception {
        TestDevice kds = registerDevice(DeviceType.KDS);
        MvcResult r = mvc.perform(get("/api/pos/payment-methods").header("X-Device-Token", kds.token())).andReturn();
        assertThat(json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("code").asText())
                .isEqualTo("DEVICE_TYPE_FORBIDDEN");
        assertThat(mvc.perform(get("/api/pos/payment-methods")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    // ---- 依代碼註冊與取用 ----

    @Test
    void 啟用且有處理器的代碼取得對應處理器() {
        assertThat(registry.requireUsable("CASH").code()).isEqualTo("CASH");
    }

    @Test
    void 停用的付款方式回PAYMENT_METHOD_DISABLED() {
        jdbc.update("UPDATE payment_method SET enabled = FALSE WHERE code = 'CASH'");
        assertDisabled("CASH");
    }

    @Test
    void 不存在的代碼回同一個錯誤碼() {
        assertDisabled("NOPE");
    }

    @Test
    void 有表但沒有處理器回同一個錯誤碼() {
        addMethod("CARD", "刷卡", true, 2);
        assertDisabled("CARD");
    }

    @Test
    void 空白或null代碼回同一個錯誤碼() {
        assertDisabled(null);
        assertDisabled("");
        assertDisabled("  ");
    }

    @Test
    void 代碼比對區分大小寫_cash不是CASH() {
        assertDisabled("cash");
    }

    @Test
    void 同代碼註冊兩個處理器啟動失敗() {
        PaymentProcessor a = new CashPaymentProcessor();
        assertThatThrownBy(() -> new PaymentProcessorRegistry(List.of(a, new CashPaymentProcessor()), null))
                .isInstanceOf(IllegalStateException.class);
    }

    private void assertDisabled(String code) {
        assertThatThrownBy(() -> registry.requireUsable(code))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.PAYMENT_METHOD_DISABLED));
    }

    // ---- 現金處理器 ----

    private final PaymentProcessor cash = new CashPaymentProcessor();

    @Test
    void 現金付款_實收大於未付_入帳到未付_其餘找零() {
        PaymentOutcome o = cash.pay(1L, 1000, 1500);
        assertThat(o.success()).isTrue();
        assertThat(o.credited()).isEqualTo(1000);
        assertThat(o.change()).isEqualTo(500);
    }

    @Test
    void 現金付款_不足就入多少算多少() {
        PaymentOutcome o = cash.pay(1L, 1000, 300);
        assertThat(o.success()).isTrue();
        assertThat(o.credited()).isEqualTo(300);
        assertThat(o.change()).isZero();
    }

    @Test
    void 現金付款_剛好付清無找零() {
        PaymentOutcome o = cash.pay(1L, 1000, 1000);
        assertThat(o.credited()).isEqualTo(1000);
        assertThat(o.change()).isZero();
    }

    @Test
    void 現金確認與作廢都成功() {
        assertThat(cash.confirm(1L)).isTrue();
        assertThat(cash.voidPayment(1L)).isTrue();
    }

    @Test
    void 現金代碼為CASH() {
        assertThat(cash.code()).isEqualTo("CASH");
    }
}
