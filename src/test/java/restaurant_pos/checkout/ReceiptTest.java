package restaurant_pos.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.checkout.ReceiptFormatter.Charge;
import restaurant_pos.checkout.ReceiptFormatter.Data;
import restaurant_pos.checkout.ReceiptFormatter.Line;
import restaurant_pos.checkout.ReceiptFormatter.Modifier;
import restaurant_pos.checkout.ReceiptFormatter.PaymentRow;

/** 卡 7.9：收據純函式＋收據預覽 API（01-PLAN S7「收據預覽 API」）。 */
class ReceiptTest extends CheckoutTestBase {

    private static final List<Line> LINES = List.of(
            new Line("牛肉麵", 2, 170, 340, List.of(new Modifier("加麵", 1, 20))),
            new Line("小菜", 1, 60, 60, List.of()));
    private static final List<Charge> CHARGES = List.of(new Charge("服務費", new BigDecimal("0.1"), 40));

    // ---- 純函式 ----

    @Test
    void 已完成收據_全部欄位與付款區塊() {
        String text = ReceiptFormatter.text(new Data("好吃麵館", "A1", "001", "2026-03-02 08:30", LINES, 400, CHARGES,
                440, List.of(new PaymentRow("現金", 200, 200), new PaymentRow("現金", 500, 240)), 260L));
        assertThat(text).isEqualTo("""
                ================================
                好吃麵館
                桌號 A1　帳單 001
                結帳時間 2026-03-02 08:30
                --------------------------------
                2 x 牛肉麵  @170  340
                    加麵 x1 +20
                1 x 小菜  @60  60
                --------------------------------
                小計  400
                服務費（10%）  40
                總計  440
                --------------------------------
                現金  實收 200  入帳 200
                現金  實收 500  入帳 240
                找零  260
                ================================
                """);
    }

    @Test
    void 未完成_省略結帳時間與付款區塊() {
        String text = ReceiptFormatter.text(new Data("餐廳", "A1", "001", null, LINES, 400, CHARGES, 440, null, null));
        assertThat(text).doesNotContain("結帳時間").doesNotContain("實收").doesNotContain("找零");
        assertThat(text).contains("總計  440");
    }

    @Test
    void 沒有服務費_不印費用行() {
        String text = ReceiptFormatter.text(new Data("餐廳", "A1", "001", null, LINES, 400, List.of(), 400, null, null));
        assertThat(text).doesNotContain("服務費");
    }

    @Test
    void 選項文字_加價0不顯示加號_費率百分比() {
        assertThat(ReceiptFormatter.modifierText(new Modifier("小辣", 1, 0))).isEqualTo("小辣 x1");
        assertThat(ReceiptFormatter.modifierText(new Modifier("加蛋", 2, 15))).isEqualTo("加蛋 x2 +15");
        assertThat(ReceiptFormatter.percent(new BigDecimal("0.1"))).isEqualTo("10%");
        assertThat(ReceiptFormatter.percent(new BigDecimal("0.125"))).isEqualTo("12.5%");
    }

    // ---- API ----

    @Test
    void 已完成帳單的收據預覽_欄位與文字一致() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long id = body(startCheckout(s)).get("id").asLong();
        payCash(id, "p1", 200);
        payCash(id, "p2", 500);
        MvcResult r = receipt(id);
        assertThat(status(r)).isEqualTo(200);
        JsonNode rc = body(r);
        assertThat(rc.get("storeName").asText()).isEqualTo("餐廳");
        assertThat(rc.get("tableNo").asText()).startsWith("T");
        assertThat(rc.get("billNo").asText()).isEqualTo("001");
        assertThat(rc.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(rc.get("completedAt").isNull()).isFalse();
        assertThat(rc.get("lines")).hasSize(2);
        assertThat(rc.get("lines").get(0).get("modifiers").get(0).asText()).isEqualTo("加麵 x1 +20");
        assertThat(rc.get("subtotal").asLong()).isEqualTo(400);
        assertThat(rc.get("charges").get(0).get("amount").asLong()).isEqualTo(40);
        assertThat(rc.get("total").asLong()).isEqualTo(440);
        assertThat(rc.get("payments")).hasSize(2);
        assertThat(rc.get("payments").get(1).get("methodName").asText()).isEqualTo("現金");
        assertThat(rc.get("payments").get(1).get("appliedAmount").asLong()).isEqualTo(240);
        assertThat(rc.get("change").asLong()).isEqualTo(260);
        // 預設時間 2026-03-02T00:00Z ＝ 台北 08:00
        assertThat(rc.get("text").asText()).contains("結帳時間 2026-03-02 08:00").contains("找零  260");
    }

    @Test
    void 結帳中帳單也可預覽_付款與找零為null() throws Exception {
        long id = standardCheckout().get("id").asLong();
        payCash(id, "p1", 100);
        JsonNode rc = body(receipt(id));
        assertThat(rc.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(rc.get("payments").isNull()).isTrue();
        assertThat(rc.get("change").isNull()).isTrue();
        assertThat(rc.get("completedAt").isNull()).isTrue();
        assertThat(rc.get("text").asText()).doesNotContain("實收");
    }

    @Test
    void 已退回的付款不列在收據() throws Exception {
        long id = standardCheckout().get("id").asLong();
        long first = body(payCash(id, "p1", 100)).get("payments").get(0).get("id").asLong();
        refund(id, first, PIN, "退");
        payCash(id, "p2", 440);
        JsonNode rc = body(receipt(id));
        assertThat(rc.get("payments")).hasSize(1);
        assertThat(rc.get("payments").get(0).get("receivedAmount").asLong()).isEqualTo(440);
    }

    @Test
    void 店名取自設定() throws Exception {
        jdbc.update("INSERT INTO app_setting (setting_key, setting_value, updated_at) VALUES ('store.name', '好吃麵館', NOW(6))");
        long id = standardCheckout().get("id").asLong();
        assertThat(body(receipt(id)).get("storeName").asText()).isEqualTo("好吃麵館");
    }

    @Test
    void 已作廢與已放棄的帳單也可預覽() throws Exception {
        long id = standardCheckout().get("id").asLong();
        abandon(id);
        assertThat(body(receipt(id)).get("status").asText()).isEqualTo("ABANDONED");
    }

    @Test
    void 帳單不存在_CHECKOUT_NOT_FOUND() throws Exception {
        MvcResult r = receipt(999999);
        assertThat(status(r)).isEqualTo(404);
        assertThat(errorCode(r)).isEqualTo("CHECKOUT_NOT_FOUND");
    }
}
