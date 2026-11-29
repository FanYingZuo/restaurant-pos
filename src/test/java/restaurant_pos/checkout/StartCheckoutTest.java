package restaurant_pos.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 7.3：開始結帳（01-PLAN S7「開始結帳」、§4.6）。 */
class StartCheckoutTest extends CheckoutTestBase {

    @Test
    void 開始結帳_201_小計服務費總計與快速金額() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        MvcResult r = startCheckout(s);
        assertThat(status(r)).isEqualTo(201);
        JsonNode c = body(r);
        assertThat(c.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(c.get("sessionId").asLong()).isEqualTo(s);
        assertThat(c.get("billNo").asText()).isEqualTo("001");
        assertThat(c.get("subtotal").asLong()).isEqualTo(400);
        assertThat(c.get("charges")).hasSize(1);
        assertThat(c.get("charges").get(0).get("name").asText()).isEqualTo("服務費");
        assertThat(c.get("charges").get(0).get("rate").decimalValue()).isEqualByComparingTo("0.1");
        assertThat(c.get("charges").get(0).get("amount").asLong()).isEqualTo(40);
        assertThat(c.get("discount").asLong()).isZero();
        assertThat(c.get("total").asLong()).isEqualTo(440);
        assertThat(c.get("paid").asLong()).isZero();
        assertThat(c.get("change").asLong()).isZero();
        assertThat(c.get("unpaid").asLong()).isEqualTo(440);
        assertThat(c.get("quickAmounts").toString()).isEqualTo("[440,500,1000]");
        assertThat(c.get("payments")).isEmpty();
        assertThat(c.get("completedAt").isNull()).isTrue();
        assertThat(c.get("lines")).hasSize(2);
        JsonNode beef = c.get("lines").get(0);
        assertThat(beef.get("name").asText()).isEqualTo("牛肉麵");
        assertThat(beef.get("quantity").asInt()).isEqualTo(2);
        assertThat(beef.get("unitPrice").asLong()).isEqualTo(170);
        assertThat(beef.get("lineTotal").asLong()).isEqualTo(340);
        assertThat(beef.get("modifiers").get(0).get("name").asText()).isEqualTo("加麵");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM checkout_line WHERE checkout_id = ?", Integer.class,
                c.get("id").asLong())).isEqualTo(2);
    }

    @Test
    void 含未完成品項_待處理與製作中都入帳() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        setItemStatus(itemIdByName(order, "牛肉麵"), "IN_PROGRESS");
        JsonNode c = body(startCheckout(s));
        assertThat(c.get("lines")).hasSize(2);
        assertThat(c.get("lines").get(0).get("itemStatus").asText()).isEqualTo("IN_PROGRESS");
        assertThat(c.get("lines").get(1).get("itemStatus").asText()).isEqualTo("PENDING");
    }

    @Test
    void 已取消品項不入帳() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        cancelItem(itemIdByName(order, "小菜"), PIN, "客人不要了");
        JsonNode c = body(startCheckout(s));
        assertThat(c.get("lines")).hasSize(1);
        assertThat(c.get("subtotal").asLong()).isEqualTo(340);
        assertThat(c.get("charges").get(0).get("amount").asLong()).isEqualTo(34);
        assertThat(c.get("total").asLong()).isEqualTo(374);
    }

    @Test
    void 已有結帳中帳單_直接回200同一張_不新建() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long first = body(startCheckout(s)).get("id").asLong();
        MvcResult again = startCheckout(s);
        assertThat(status(again)).isEqualTo(200);
        assertThat(body(again).get("id").asLong()).isEqualTo(first);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM checkout WHERE session_id = ?", Integer.class, s))
                .isEqualTo(1);
    }

    @Test
    void 草稿有品項_UNSENT_ITEMS_EXIST() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        addDraft(s, sideId, 1);
        MvcResult r = startCheckout(s);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("UNSENT_ITEMS_EXIST");
        assertThat(checkoutFlag(s)).isFalse();
    }

    @Test
    void 草稿存在但已清空_可以結帳() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        JsonNode draft = body(addDraft(s, sideId, 1));
        long draftItemId = draft.get("items").get(0).get("id").asLong();
        call(delete("/api/pos/sessions/" + s + "/draft/items/" + draftItemId));
        assertThat(status(startCheckout(s))).isEqualTo(201);
    }

    @Test
    void 沒有正式單_NOTHING_TO_CHECKOUT() throws Exception {
        long s = openSession();
        MvcResult r = startCheckout(s);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("NOTHING_TO_CHECKOUT");
    }

    @Test
    void 品項全部取消_NOTHING_TO_CHECKOUT() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/pos/orders/" + order.get("id").asLong() + "/cancel"), pinReason(PIN, "全部不要"));
        MvcResult r = startCheckout(s);
        assertThat(errorCode(r)).isEqualTo("NOTHING_TO_CHECKOUT");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM checkout", Integer.class)).isZero();
    }

    @Test
    void 服務費關閉_沒有費用列_總計等於小計() throws Exception {
        long s = openSession();
        jdbc.update("UPDATE table_session SET service_charge_enabled = FALSE WHERE id = ?", s);
        submitStandardOrder(s, "r1");
        JsonNode c = body(startCheckout(s));
        assertThat(c.get("charges")).isEmpty();
        assertThat(c.get("total").asLong()).isEqualTo(400);
    }

    @Test
    void 服務費依當下設定費率_HALF_UP() throws Exception {
        jdbc.update("INSERT INTO app_setting (setting_key, setting_value, updated_at) VALUES ('service_charge.rate', '0.125', NOW(6))");
        long s = openSession();
        addDraft(s, beefId, 1); // 150 × 0.125 = 18.75 → 19
        submit(s, "r1", null);
        JsonNode c = body(startCheckout(s));
        assertThat(c.get("charges").get(0).get("amount").asLong()).isEqualTo(19);
        assertThat(c.get("total").asLong()).isEqualTo(169);
    }

    @Test
    void 結帳旗標生效_點餐_改人數_改服務費都被拒() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        startCheckout(s);
        assertThat(checkoutFlag(s)).isTrue();
        assertThat(errorCode(addDraft(s, sideId, 1))).isEqualTo("CHECKOUT_IN_PROGRESS");
        assertThat(errorCode(call(patch("/api/pos/sessions/" + s + "/guest-count"), "{\"guestCount\":3}")))
                .isEqualTo("CHECKOUT_IN_PROGRESS");
        assertThat(errorCode(call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .put("/api/pos/sessions/" + s + "/service-charge"), "{\"enabled\":false,\"pin\":\"" + PIN + "\"}")))
                .isEqualTo("CHECKOUT_IN_PROGRESS");
    }

    @Test
    void 用餐紀錄不存在_SESSION_NOT_FOUND() throws Exception {
        MvcResult r = startCheckout(999999);
        assertThat(status(r)).isEqualTo(404);
        assertThat(errorCode(r)).isEqualTo("SESSION_NOT_FOUND");
    }

    @Test
    void 用餐紀錄已取消_SESSION_NOT_OPEN() throws Exception {
        long s = openSession();
        call(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/pos/sessions/" + s + "/cancel"),
                pinReason(PIN, "開錯桌"));
        MvcResult r = startCheckout(s);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("SESSION_NOT_OPEN");
    }
}
