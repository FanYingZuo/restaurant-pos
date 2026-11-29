package restaurant_pos.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.shared.security.DeviceType;

/** 卡 8.3：顧客 API（菜單、送單、查看訂單）＋ S8 驗收（01-PLAN S8）。 */
class CustomerOrdersTest extends CustomerTestBase {

    @Test
    void 查看訂單_含服務員與顧客的單_已取消品項標示() throws Exception {
        long s = openSession();
        JsonNode staffOrder = submitStandardOrder(s, "staff-1");
        cancelItem(itemIdByName(staffOrder, "小菜"), PIN, "客人不要了");
        standardCustomerOrder(s, "c1");

        MvcResult r = viewOrders(s, tokenOf(s));
        assertThat(status(r)).isEqualTo(200);
        JsonNode orders = body(r).get("orders");
        assertThat(orders).hasSize(2);
        assertThat(orders.get(0).get("batchNo").asInt()).isEqualTo(1);
        JsonNode side = orders.get(0).get("items").get(1);
        assertThat(side.get("name").asText()).isEqualTo("小菜");
        assertThat(side.get("status").asText()).isEqualTo("CANCELLED");
        JsonNode beef = orders.get(1).get("items").get(0);
        assertThat(beef.get("quantity").asInt()).isEqualTo(2);
        assertThat(beef.get("note").asText()).isEqualTo("少辣");
        assertThat(beef.get("modifiers").get(0).get("name").asText()).isEqualTo("加麵");
        assertThat(beef.get("modifiers").get(0).get("quantity").asInt()).isEqualTo(1);
        assertThat(orders.get(1).get("note").asText()).isEqualTo("不要香菜");
    }

    @Test
    void 查看訂單_不含內部編號_版本_取消原因_價格() throws Exception {
        long s = openSession();
        JsonNode staffOrder = submitStandardOrder(s, "staff-1");
        cancelItem(itemIdByName(staffOrder, "小菜"), PIN, "客人不要了");
        JsonNode body = body(viewOrders(s, tokenOf(s)));
        List<String> top = new ArrayList<>();
        body.fieldNames().forEachRemaining(top::add);
        assertThat(top).containsExactly("orders");
        List<String> orderFields = new ArrayList<>();
        body.get("orders").get(0).fieldNames().forEachRemaining(orderFields::add);
        assertThat(orderFields).containsExactlyInAnyOrder("batchNo", "submittedAt", "note", "items");
        for (JsonNode item : body.get("orders").get(0).get("items")) {
            List<String> itemFields = new ArrayList<>();
            item.fieldNames().forEachRemaining(itemFields::add);
            assertThat(itemFields).containsExactlyInAnyOrder("name", "quantity", "modifiers", "note", "status");
        }
        assertThat(body.toString()).doesNotContain("客人不要了");
    }

    @Test
    void 沒有正式單_回空列表_草稿不出現() throws Exception {
        long s = openSession();
        addDraft(s, sideId, 1);
        assertThat(body(viewOrders(s, tokenOf(s))).get("orders")).isEmpty();
    }

    @Test
    void 過期後仍可查看() throws Exception {
        long s = openSession();
        standardCustomerOrder(s, "c1");
        advanceSeconds(5 * 3600);
        MvcResult r = viewOrders(s, tokenOf(s));
        assertThat(status(r)).isEqualTo(200);
        assertThat(body(r).get("orders")).hasSize(1);
    }

    @Test
    void 多支手機用同一個token看到同一份訂單() throws Exception {
        long s = openSession();
        standardCustomerOrder(s, "phone-a");
        advanceSeconds(1);
        customerSubmit(s, tokenOf(s), "phone-b", List.of(line(sideId, 1, null)), null);
        JsonNode first = body(viewOrders(s, tokenOf(s)));
        JsonNode second = body(viewOrders(s, tokenOf(s)));
        assertThat(first.get("orders")).hasSize(2);
        assertThat(first).isEqualTo(second);
    }

    @Test
    void 查看訂單_token錯誤_401() throws Exception {
        long s = openSession();
        MvcResult r = viewOrders(s, "nope");
        assertThat(status(r)).isEqualTo(401);
        assertThat(errorCode(r)).isEqualTo("SESSION_TOKEN_INVALID");
        assertThat(errorCode(viewOrders(999999, tokenOf(s)))).isEqualTo("SESSION_TOKEN_INVALID");
    }

    @Test
    void 顧客菜單不需驗證() throws Exception {
        MvcResult r = mvc.perform(get("/api/customer/menu")).andReturn();
        assertThat(status(r)).isEqualTo(200);
    }

    // ---- S8 驗收 ----

    @Test
    void S8驗收_用token送單後KDS清單出現品項() throws Exception {
        long s = openSession();
        TestDevice kds = registerDevice(DeviceType.KDS);
        assertThat(body(verify(s, tokenOf(s))).get("canOrder").asBoolean()).isTrue();
        assertThat(status(standardCustomerOrder(s, "c1"))).isEqualTo(201);
        MvcResult list = mvc.perform(get("/api/kds/stations/K1/items").header("X-Device-Token", kds.token())).andReturn();
        assertThat(status(list)).isEqualTo(200);
        JsonNode items = body(list).get("items");
        assertThat(items).hasSize(1);
        assertThat(items.get(0).get("name").asText()).isEqualTo("牛肉麵");
        assertThat(items.get(0).get("quantity").asInt()).isEqualTo(2);
        assertThat(items.get(0).get("orderNote").asText()).isEqualTo("不要香菜");
        assertThat(body(viewOrders(s, tokenOf(s))).get("orders")).hasSize(1);
    }
}
