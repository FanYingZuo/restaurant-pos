package restaurant_pos.print;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 11.1 print_job 實體、卡 11.3 列印監聽器五種事件（01-PLAN §4.7、S11）。預設時間台北 2026-03-02 08:00。 */
class PrintListenerTest extends PrintTestBase {

    @Test
    void 用餐開始_QR單_存完整內容含token_狀態待列印() throws Exception {
        long s = openSession();
        assertThat(jobs()).containsExactly("QR:RECEIPT:PENDING");
        long id = lastJobId("QR");
        String table = jdbc.queryForObject("SELECT t.table_no FROM dining_table t JOIN table_session s ON s.table_id = t.id "
                + "WHERE s.id = ?", String.class, s);
        assertThat(maskedContent(id)).contains("桌號 " + table, "帳單 001", "開桌時間 2026-03-02 08:00", "請掃描下方連結點餐")
                .endsWith("/customer/order/" + s + "#t=****\n");
        assertThat(rawContent(id).contains("#t=" + tokenOf(s))).as("print_job 存完整內容（含 token）").isTrue();
        assertThat(jobRows("QR").get(0).get("source")).isEqualTo("EVENT");
        assertThat(((Number) jobRows("QR").get(0).get("related_id")).longValue()).isEqualTo(s);
        assertThat(((Number) jobRows("QR").get(0).get("attempts")).intValue()).isZero();
    }

    @Test
    void 訂單送出_依站別分組的廚房單() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        assertThat(jobs()).containsExactly("QR:RECEIPT:PENDING", "KITCHEN:K1:PENDING", "KITCHEN:K2:PENDING");
        String k1 = maskedContent(((Number) jobRows("KITCHEN").get(0).get("id")).longValue());
        assertThat(k1).contains("第 1 批　08:00", "2 x 牛肉麵", "    + 加麵 x1").doesNotContain("小菜");
        String k2 = maskedContent(((Number) jobRows("KITCHEN").get(1).get("id")).longValue());
        assertThat(k2).contains("1 x 小菜").doesNotContain("牛肉麵");
        assertThat(((Number) jobRows("KITCHEN").get(0).get("related_id")).longValue()).isEqualTo(order.get("id").asLong());
    }

    @Test
    void 訂單備註印在最後() throws Exception {
        long s = openSession();
        addDraft(s, sideId, 1);
        submit(s, "r1", "不要香菜");
        assertThat(maskedContent(lastJobId("KITCHEN"))).contains("訂單備註：不要香菜");
    }

    @Test
    void 品項修改_修改單標註修改後() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        long beef = itemIdByName(order, "牛肉麵");
        clock.set(clock.instant().plusSeconds(300));
        assertThat(status(modify(beef, 0, 3, "少辣", noodleId, 1))).isEqualTo(200);
        long id = lastJobId("MODIFY");
        assertThat(jobRows("MODIFY").get(0).get("target")).isEqualTo("K1");
        assertThat(maskedContent(id)).contains("【修改後】", "08:05", "3 x 牛肉麵", "備註：少辣");
    }

    @Test
    void 品項取消_取消單加取消原因() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        cancelItem(itemIdByName(order, "小菜"), "客人不要了");
        assertThat(jobRows("CANCEL")).hasSize(1);
        assertThat(jobRows("CANCEL").get(0).get("target")).isEqualTo("K2");
        assertThat(maskedContent(lastJobId("CANCEL"))).contains("【取消】", "1 x 小菜", "取消原因：客人不要了");
    }

    @Test
    void 取消整單_每項各一張取消單() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        call(post("/api/pos/orders/" + order.get("id").asLong() + "/cancel"), reasonOnly("全部不要"));
        assertThat(jobRows("CANCEL")).hasSize(2);
    }

    // ---- 卡 16.7 換桌單 ----

    private long emptyTable(String tableNo) {
        return insert("INSERT INTO dining_table (table_no, capacity, shape, width, height, x, y, area, created_at) "
                + "VALUES (?, 4, 'SQUARE', 64, 64, 0, 0, '', NOW(6))", tableNo);
    }

    private String tableNoOf(long sessionId) {
        return jdbc.queryForObject("SELECT t.table_no FROM table_session s JOIN dining_table t ON t.id = s.table_id "
                + "WHERE s.id = ?", String.class, sessionId);
    }

    private MvcResult moveTo(long sessionId, long tableId) throws Exception {
        return call(post("/api/pos/sessions/" + sessionId + "/move"), "{\"tableId\":" + tableId + "}");
    }

    @Test
    void 換桌_有未完成品項的站別各印一張換桌單() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1"); // K1 牛肉麵、K2 小菜
        String from = tableNoOf(s);
        assertThat(status(moveTo(s, emptyTable("Z9")))).isEqualTo(200);
        assertThat(jobRows("MOVE")).hasSize(2);
        assertThat(jobRows("MOVE").get(0).get("target")).isEqualTo("K1");
        assertThat(jobRows("MOVE").get(1).get("target")).isEqualTo("K2");
        assertThat(((Number) jobRows("MOVE").get(0).get("related_id")).longValue()).isEqualTo(s);
        assertThat(maskedContent(lastJobId("MOVE"))).contains("【換桌】桌號 " + from + " → Z9", "帳單 001　08:00");
    }

    @Test
    void 換桌_已完成或已取消的品項不算_沒有未完成品項就不印() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        cancelItem(itemIdByName(order, "小菜"), "不要了");
        moveTo(s, emptyTable("Z8"));
        assertThat(jobRows("MOVE")).hasSize(1);
        assertThat(jobRows("MOVE").get(0).get("target")).isEqualTo("K1");
        jdbc.update("UPDATE order_item SET status = 'DONE' WHERE id = ?", itemIdByName(order, "牛肉麵"));
        moveTo(s, emptyTable("Z7"));
        assertThat(jobRows("MOVE")).hasSize(1);
    }

    @Test
    void 換桌_只有草稿不印換桌單() throws Exception {
        long s = openSession();
        addDraft(s, sideId, 1);
        assertThat(status(moveTo(s, emptyTable("Z9")))).isEqualTo(200);
        assertThat(jobRows("MOVE")).isEmpty();
    }

    @Test
    void 結帳完成_收據內容與收據預覽相同() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long c = startCheckout(s);
        payCash(c, "p1", 500);
        assertThat(jobRows("RECEIPT")).hasSize(1);
        String text = body(call(get("/api/pos/checkouts/" + c + "/receipt"))).get("text").asText();
        assertThat(rawContent(lastJobId("RECEIPT"))).isEqualTo(text);
        assertThat(((Number) jobRows("RECEIPT").get(0).get("related_id")).longValue()).isEqualTo(c);
    }

    @Test
    void 部分付款與作廢不列印() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long c = startCheckout(s);
        payCash(c, "p1", 100);
        assertThat(jobRows("RECEIPT")).isEmpty();
        payCash(c, "p2", 340);
        call(post("/api/pos/checkouts/" + c + "/void"), pinReason(PIN, "打錯"));
        assertThat(jobRows("RECEIPT")).hasSize(1);
    }

    @Test
    void 內容在建立時固定_之後改單不影響已建立的廚房單() throws Exception {
        long s = openSession();
        JsonNode order = submitStandardOrder(s, "r1");
        long k1 = ((Number) jobRows("KITCHEN").get(0).get("id")).longValue();
        String before = rawContent(k1);
        modify(itemIdByName(order, "牛肉麵"), 0, 5, null);
        assertThat(rawContent(k1)).isEqualTo(before);
    }

    @Test
    void 監聽器失敗時整筆業務交易回滾() throws Exception {
        jdbc.execute("RENAME TABLE print_job TO print_job_hidden");
        try {
            long tableId = insert("INSERT INTO dining_table (table_no, capacity, shape, width, height, x, y, area, created_at) "
                    + "VALUES ('RB1', 4, 'SQUARE', 64, 64, 0, 0, '', NOW(6))");
            MvcResult r = call(post("/api/pos/tables/" + tableId + "/open"), "{\"guestCount\":2}");
            assertThat(status(r)).isEqualTo(500);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM table_session WHERE table_id = ?", Integer.class, tableId))
                    .isZero();
        } finally {
            jdbc.execute("RENAME TABLE print_job_hidden TO print_job");
        }
    }
}
