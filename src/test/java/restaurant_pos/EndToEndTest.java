package restaurant_pos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import restaurant_pos.shared.security.DeviceType;
import restaurant_pos.shared.security.UnlockFunction;
import restaurant_pos.staff.device.FirstStartPairing;
import restaurant_pos.support.AbstractIntegrationTest;

/**
 * S10 平板流程端到端驗收（卡 10.1 步驟 1～8、卡 10.2 步驟 9～16）：一個測試類別依序走完，全程不依賴出單機。
 * 全部透過 HTTP API；只有「首次啟動印配對碼」與「顧客 token 來自 QR」兩處直接取得（前者擷取主控台、後者讀 DB，
 * 模擬掃描 QR），兩者都不出現在斷言訊息中。
 */
class EndToEndTest extends AbstractIntegrationTest {

    private static final String PIN_B = "2468";

    @Autowired
    private FirstStartPairing firstStart;

    private String posToken;
    private String kdsToken;
    private long employeeB;
    private long tableA1;
    private long beefId;
    private long noodleId;
    private long sideId;
    private long sessionId;
    private long checkoutId;

    @Test
    void S10_步驟1到16() throws Exception {
        step1_配對POS與KDS();
        step2_新增員工B並上班();
        step3_建立桌位A1();
        step4_建立菜單();
        step5_開桌();
        step6_顧客送單();
        step7_服務員出單();
        step8_廚房製作();
        step9_已完成品項不能改或取消();
        step10_再送一項並以PIN取消();
        step11_開始結帳();
        step12_付款與收據();
        step13_營業額報表();
        step14_日結();
        step15_作廢與重新結帳();
        step16_下班與工時報表();
    }

    // ---- 卡 10.1：步驟 1～8 ----

    private void step1_配對POS與KDS() throws Exception {
        PrintStream original = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            firstStart.run(null);
        } finally {
            System.setOut(original);
        }
        Matcher m = Pattern.compile("：([A-Z0-9]{8})").matcher(captured.toString(StandardCharsets.UTF_8));
        assertThat(m.find()).as("首次啟動應印出配對碼").isTrue();
        MvcResult paired = json(post("/api/pairing"), null, null, "{\"pairingCode\":\"" + m.group(1) + "\"}");
        assertThat(status(paired)).isEqualTo(200);
        posToken = body(paired).get("deviceToken").asText();

        createEmployee("店長", "MANAGER", MANAGER_PIN);
        String deviceUnlock = unlock(new TestDevice(0, posToken, DeviceType.POS), UnlockFunction.DEVICE_MANAGE);
        JsonNode kds = body(json(post("/api/staff/devices"), posToken, deviceUnlock,
                "{\"name\":\"廚房\",\"deviceType\":\"KDS\"}"));
        MvcResult kdsPaired = json(post("/api/pairing"), null, null,
                "{\"pairingCode\":\"" + kds.get("pairingCode").asText() + "\"}");
        assertThat(status(kdsPaired)).isEqualTo(200);
        kdsToken = body(kdsPaired).get("deviceToken").asText();
    }

    private void step2_新增員工B並上班() throws Exception {
        String unlock = unlock(new TestDevice(0, posToken, DeviceType.POS), UnlockFunction.EMPLOYEE_MANAGE);
        MvcResult created = json(post("/api/staff/employees"), posToken, unlock,
                "{\"name\":\"B\",\"role\":\"STAFF\",\"pin\":\"" + PIN_B + "\"}");
        assertThat(status(created)).isEqualTo(201);
        employeeB = body(created).get("id").asLong();
        MvcResult in = json(post("/api/staff/clock-in"), posToken, null, "{\"pin\":\"" + PIN_B + "\"}");
        assertThat(body(in).get("state").asText()).isEqualTo("ON_DUTY");
    }

    private void step3_建立桌位A1() throws Exception {
        String unlock = unlock(new TestDevice(0, posToken, DeviceType.POS), UnlockFunction.TABLE_LAYOUT);
        MvcResult t = json(post("/api/pos/tables"), posToken, unlock,
                "{\"tableNo\":\"A1\",\"capacity\":4,\"shape\":\"SQUARE\",\"width\":64,\"height\":64,\"x\":10,\"y\":10}");
        assertThat(status(t)).isEqualTo(201);
        tableA1 = body(t).get("id").asLong();
    }

    private void step4_建立菜單() throws Exception {
        long category = body(pos(post("/api/pos/menu/categories"), "{\"name\":\"麵食\"}")).get("id").asLong();
        beefId = body(pos(post("/api/pos/menu/items"), "{\"categoryId\":" + category
                + ",\"name\":\"牛肉麵\",\"price\":150,\"station\":\"K1\",\"active\":true}")).get("id").asLong();
        long group = body(pos(post("/api/pos/menu/items/" + beefId + "/modifier-groups"),
                "{\"name\":\"加料\",\"minSelect\":0,\"maxSelect\":2,\"allowDuplicate\":false}")).get("id").asLong();
        noodleId = body(pos(post("/api/pos/menu/modifier-groups/" + group + "/modifiers"),
                "{\"name\":\"加麵\",\"priceDelta\":20}")).get("id").asLong();
        assertThat(status(pos(post("/api/pos/menu/modifier-groups/" + group + "/modifiers"),
                "{\"name\":\"加蛋\",\"priceDelta\":15}"))).isEqualTo(201);
        sideId = body(pos(post("/api/pos/menu/items"), "{\"categoryId\":" + category
                + ",\"name\":\"小菜\",\"price\":60,\"station\":\"K2\",\"active\":true}")).get("id").asLong();
        assertThat(body(mvc.perform(get("/api/customer/menu")).andReturn()).toString()).contains("牛肉麵", "小菜");
    }

    private void step5_開桌() throws Exception {
        MvcResult opened = pos(post("/api/pos/tables/" + tableA1 + "/open"), "{\"guestCount\":4}");
        assertThat(status(opened)).isEqualTo(201);
        JsonNode s = body(opened);
        assertThat(s.get("billNo").asText()).isEqualTo("001");
        sessionId = s.get("id").asLong();
        MvcResult qr = pos(get("/api/pos/sessions/" + sessionId + "/qr"), null);
        assertThat(status(qr)).isEqualTo(200);
        assertThat(qr.getResponse().getContentType()).isEqualTo("image/png");
    }

    private void step6_顧客送單() throws Exception {
        String token = jdbc.queryForObject("SELECT token FROM table_session WHERE id = ?", String.class, sessionId);
        MvcResult verify = mvc.perform(get("/api/customer/sessions/" + sessionId).header("X-Session-Token", token))
                .andReturn();
        assertThat(body(verify).get("canOrder").asBoolean()).isTrue();
        MvcResult sent = mvc.perform(post("/api/customer/sessions/" + sessionId + "/orders")
                .header("X-Session-Token", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestId\":\"cust-1\",\"items\":[{\"menuItemId\":" + beefId + ",\"quantity\":2,"
                        + "\"modifiers\":[{\"modifierId\":" + noodleId + ",\"quantity\":1}]}],\"note\":\"不要香菜\"}"))
                .andReturn();
        assertThat(status(sent)).isEqualTo(201);
        assertThat(body(sent).get("batchNo").asInt()).isEqualTo(1);
        assertThat(kdsItems("K1")).hasSize(1);
    }

    private void step7_服務員出單() throws Exception {
        assertThat(status(pos(post("/api/pos/sessions/" + sessionId + "/draft/items"),
                "{\"menuItemId\":" + sideId + ",\"quantity\":1,\"modifiers\":[]}"))).isIn(200, 201);
        MvcResult submitted = pos(post("/api/pos/sessions/" + sessionId + "/draft/submit"), "{\"requestId\":\"staff-1\"}");
        assertThat(body(submitted).get("batchNo").asInt()).isEqualTo(2);
        assertThat(kdsItems("K2")).hasSize(1);
    }

    private void step8_廚房製作() throws Exception {
        JsonNode beef = kdsItems("K1").get(0);
        JsonNode started = body(kds(post("/api/kds/stations/K1/items/" + beef.get("orderItemId").asLong() + "/start"),
                "{\"expectedVersion\":" + beef.get("version").asInt() + "}"));
        assertThat(started.get("status").asText()).isEqualTo("IN_PROGRESS");
        MvcResult done = kds(post("/api/kds/stations/K1/items/" + beef.get("orderItemId").asLong() + "/complete"),
                "{\"expectedVersion\":" + started.get("version").asInt() + "}");
        assertThat(status(done)).isEqualTo(200);
        JsonNode side = kdsItems("K2").get(0);
        assertThat(status(kds(post("/api/kds/stations/K2/items/" + side.get("orderItemId").asLong() + "/complete"),
                "{\"expectedVersion\":" + side.get("version").asInt() + "}"))).isEqualTo(200);
        assertThat(kdsItems("K1")).isEmpty();
        assertThat(kdsItems("K2")).isEmpty();
    }

    // ---- 卡 10.2：步驟 9～16 ----

    private long doneSideItemId;

    private void step9_已完成品項不能改或取消() throws Exception {
        doneSideItemId = itemIdOf("小菜", "DONE");
        MvcResult modify = pos(patch("/api/pos/order-items/" + doneSideItemId),
                "{\"expectedVersion\":2,\"quantity\":2,\"modifiers\":[]}");
        assertThat(status(modify)).isEqualTo(409);
        assertThat(body(modify).get("code").asText()).isEqualTo("ORDER_ITEM_ALREADY_READY");
        MvcResult cancel = pos(post("/api/pos/order-items/" + doneSideItemId + "/cancel"),
                "{\"pin\":\"" + PIN_B + "\",\"reason\":\"測試\"}");
        assertThat(status(cancel)).isEqualTo(409);
        assertThat(body(cancel).get("code").asText()).isEqualTo("ORDER_ITEM_ALREADY_READY");
    }

    private void step10_再送一項並以PIN取消() throws Exception {
        pos(post("/api/pos/sessions/" + sessionId + "/draft/items"),
                "{\"menuItemId\":" + sideId + ",\"quantity\":1,\"modifiers\":[]}");
        MvcResult submitted = pos(post("/api/pos/sessions/" + sessionId + "/draft/submit"), "{\"requestId\":\"staff-2\"}");
        assertThat(body(submitted).get("batchNo").asInt()).isEqualTo(3);
        long newSide = itemIdOf("小菜", "PENDING");
        MvcResult cancelled = pos(post("/api/pos/order-items/" + newSide + "/cancel"),
                "{\"pin\":\"" + PIN_B + "\",\"reason\":\"客人不要了\"}");
        assertThat(status(cancelled)).isEqualTo(200);
        assertThat(body(cancelled).get("status").asText()).isEqualTo("CANCELLED");
    }

    private void step11_開始結帳() throws Exception {
        MvcResult started = pos(post("/api/pos/sessions/" + sessionId + "/checkout"), null);
        assertThat(status(started)).isEqualTo(201);
        JsonNode c = body(started);
        checkoutId = c.get("id").asLong();
        assertThat(c.get("subtotal").asLong()).isEqualTo(400);
        assertThat(c.get("charges").get(0).get("amount").asLong()).isEqualTo(40);
        assertThat(c.get("total").asLong()).isEqualTo(440);
        assertThat(c.get("quickAmounts").toString()).isEqualTo("[440,500,1000]");
    }

    private void step12_付款與收據() throws Exception {
        JsonNode first = body(pay("pay-1", 200));
        assertThat(first.get("unpaid").asLong()).isEqualTo(240);
        JsonNode second = body(pay("pay-2", 500));
        assertThat(second.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(second.get("payments").get(1).get("appliedAmount").asLong()).isEqualTo(240);
        assertThat(second.get("change").asLong()).isEqualTo(260);
        JsonNode table = tableView();
        assertThat(table.get("inUse").asBoolean()).isFalse();
        JsonNode receipt = body(pos(get("/api/pos/checkouts/" + checkoutId + "/receipt"), null));
        assertThat(receipt.get("tableNo").asText()).isEqualTo("A1");
        assertThat(receipt.get("billNo").asText()).isEqualTo("001");
        assertThat(receipt.get("subtotal").asLong()).isEqualTo(400);
        assertThat(receipt.get("total").asLong()).isEqualTo(440);
        assertThat(receipt.get("change").asLong()).isEqualTo(260);
        assertThat(receipt.get("text").asText()).contains("桌號 A1", "總計  440", "找零  260");
    }

    private void step13_營業額報表() throws Exception {
        JsonNode day = revenueToday();
        assertThat(day.get("tableCount").asLong()).isEqualTo(1);
        assertThat(day.get("guestCount").asLong()).isEqualTo(4);
        assertThat(day.get("revenue").asLong()).isEqualTo(440);
        assertThat(day.get("cancelledItemCount").asLong()).isEqualTo(1);
    }

    private void step14_日結() throws Exception {
        MvcResult saved = pos(post("/api/pos/reports/day-close"),
                "{\"date\":\"2026-03-02\",\"reserveFund\":3000,\"countedCash\":3440,\"pin\":\"" + PIN_B + "\"}");
        assertThat(status(saved)).isEqualTo(201);
        assertThat(body(saved).get("expectedCash").asLong()).isEqualTo(3440);
        assertThat(body(saved).get("difference").asLong()).isZero();
    }

    private void step15_作廢與重新結帳() throws Exception {
        MvcResult voided = pos(post("/api/pos/checkouts/" + checkoutId + "/void"),
                "{\"pin\":\"" + PIN_B + "\",\"reason\":\"金額打錯\"}");
        assertThat(status(voided)).isEqualTo(200);
        assertThat(body(pos(get("/api/pos/sessions/" + sessionId), null)).get("session").get("status").asText())
                .isEqualTo("OPEN");
        checkoutId = body(pos(post("/api/pos/sessions/" + sessionId + "/checkout"), null)).get("id").asLong();
        assertThat(body(pay("pay-3", 440)).get("status").asText()).isEqualTo("COMPLETED");
        JsonNode day = revenueToday();
        assertThat(day.get("voidCount").asLong()).isEqualTo(1);
        assertThat(day.get("revenue").asLong()).isEqualTo(440);
    }

    private void step16_下班與工時報表() throws Exception {
        clock.set(clock.instant().plus(Duration.ofHours(8)));
        MvcResult out = json(post("/api/staff/clock-out"), posToken, null, "{\"pin\":\"" + PIN_B + "\"}");
        assertThat(status(out)).isEqualTo(200);
        JsonNode report = body(pos(get("/api/pos/reports/work-hours?from=2026-03-02&to=2026-03-02&employeeId="
                + employeeB), null));
        JsonNode row = report.get("groups").get(0).get("rows").get(0);
        assertThat(row.get("employeeName").asText()).isEqualTo("B");
        assertThat(row.get("shiftCount").asLong()).isEqualTo(1);
        assertThat(row.get("minutes").asLong()).isEqualTo(480);
        assertThat(report.get("anomalies")).isEmpty();
    }

    // ---- 輔助 ----

    private MvcResult json(MockHttpServletRequestBuilder request, String deviceToken, String unlockToken, String body)
            throws Exception {
        if (deviceToken != null) {
            request = request.header("X-Device-Token", deviceToken);
        }
        if (unlockToken != null) {
            request = request.header("X-Unlock-Token", unlockToken);
        }
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request).andReturn();
    }

    private MvcResult pos(MockHttpServletRequestBuilder request, String body) throws Exception {
        return json(request, posToken, null, body);
    }

    private MvcResult kds(MockHttpServletRequestBuilder request, String body) throws Exception {
        return json(request, kdsToken, null, body);
    }

    private JsonNode kdsItems(String station) throws Exception {
        return body(kds(get("/api/kds/stations/" + station + "/items"), null)).get("items");
    }

    private MvcResult pay(String key, long amount) throws Exception {
        return pos(post("/api/pos/checkouts/" + checkoutId + "/payments"),
                "{\"paymentKey\":\"" + key + "\",\"methodCode\":\"CASH\",\"receivedAmount\":" + amount + "}");
    }

    private JsonNode revenueToday() throws Exception {
        return body(pos(get("/api/pos/reports/revenue?from=2026-03-02&to=2026-03-02"), null)).get("days").get(0);
    }

    private JsonNode tableView() throws Exception {
        for (JsonNode t : body(pos(get("/api/pos/tables"), null))) {
            if (t.get("id").asLong() == tableA1) {
                return t;
            }
        }
        throw new AssertionError("找不到桌位 A1");
    }

    private long itemIdOf(String name, String status) throws Exception {
        for (JsonNode o : body(pos(get("/api/pos/sessions/" + sessionId), null)).get("orders")) {
            for (JsonNode i : o.get("items")) {
                if (i.get("name").asText().equals(name) && i.get("status").asText().equals(status)) {
                    return i.get("id").asLong();
                }
            }
        }
        throw new AssertionError("找不到品項 " + name + " " + status);
    }

    private int status(MvcResult r) {
        return r.getResponse().getStatus();
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }
}
