package restaurant_pos.checkout;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

/** 卡 7.10：S7 驗收——開桌到作廢全流程（01-PLAN S7 完成條件；金額同 S10 第 11、12、15 步）。 */
class S7AcceptanceTest extends CheckoutTestBase {

    @Test
    void 開桌_出單_結帳_部分付款_付清_收據_作廢_重新結帳() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        setItemStatus(itemIdByName(order, "牛肉麵"), "DONE");

        // 開始結帳：小計 400、服務費 40、總計 440、快速金額 440、500、1000
        JsonNode c = body(startCheckout(s));
        long id = c.get("id").asLong();
        assertThat(c.get("subtotal").asLong()).isEqualTo(400);
        assertThat(c.get("charges").get(0).get("amount").asLong()).isEqualTo(40);
        assertThat(c.get("total").asLong()).isEqualTo(440);
        assertThat(c.get("quickAmounts").toString()).isEqualTo("[440,500,1000]");

        // 實收 200（未付 240），再實收 500（入帳 240、找零 260）
        assertThat(body(payCash(id, "p1", 200)).get("unpaid").asLong()).isEqualTo(240);
        JsonNode done = body(payCash(id, "p2", 500));
        assertThat(done.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(done.get("change").asLong()).isEqualTo(260);
        assertThat(sessionStatus(s)).isEqualTo("CLOSED");
        assertThat(occupyingTable(s)).isNull();

        JsonNode rc = body(receipt(id));
        assertThat(rc.get("total").asLong()).isEqualTo(440);
        assertThat(rc.get("change").asLong()).isEqualTo(260);

        // 以 PIN 作廢 → 用餐紀錄回使用中（原桌空著，占桌重開）
        assertThat(body(voidCheckout(id, PIN, "金額打錯")).get("status").asText()).isEqualTo("VOIDED");
        assertThat(sessionStatus(s)).isEqualTo("OPEN");
        assertThat(occupyingTable(s)).isEqualTo(tableOf(s));

        // 再結帳付清
        JsonNode again = body(startCheckout(s));
        assertThat(again.get("total").asLong()).isEqualTo(440);
        assertThat(body(payCash(again.get("id").asLong(), "p3", 440)).get("status").asText()).isEqualTo("COMPLETED");
        assertThat(checkoutEvents.completed).hasSize(2);
        assertThat(checkoutEvents.voided).containsExactly(id);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM checkout WHERE session_id = ?", Integer.class, s))
                .isEqualTo(2);
    }
}
