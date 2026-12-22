package restaurant_pos.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 5.6、5.7：取消品項、取消整單、取消開桌（免 PIN，01-PLAN S5）。 */
class OrderCancelTest extends OrderTestBase {

    private long session;
    private JsonNode order;
    private long orderId;
    private long beefItem;
    private long sideItem;

    @BeforeEach
    void submitOne() throws Exception {
        session = openSession();
        order = submitStandardOrder(session, "req-1");
        orderId = order.get("id").asLong();
        beefItem = itemIdByName(order, "牛肉麵");
        sideItem = itemIdByName(order, "小菜");
        orderEvents.clear();
    }

    private MvcResult cancelOrder(long id, String reason) throws Exception {
        return call(post("/api/pos/orders/" + id + "/cancel"), reasonOnly(reason));
    }

    private MvcResult cancelSession(long id, String reason) throws Exception {
        return call(post("/api/pos/sessions/" + id + "/cancel"), reasonOnly(reason));
    }

    private String itemStatus(long itemId) {
        return jdbc.queryForObject("SELECT status FROM order_item WHERE id = ?", String.class, itemId);
    }

    // ---- 5.6 取消品項 ----

    @Test
    void 取消品項_記理由_不記員工_版本加1() throws Exception {
        MvcResult r = cancelItem(sideItem, "客人不要了");
        assertThat(status(r)).isEqualTo(200);
        JsonNode b = body(r);
        assertThat(b.get("status").asText()).isEqualTo("CANCELLED");
        assertThat(b.get("cancelReason").asText()).isEqualTo("客人不要了");
        assertThat(b.get("cancelledAt").asText()).isEqualTo("2026-03-02T00:00:00Z");
        assertThat(b.get("version").asInt()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT cancelled_by_employee FROM order_item WHERE id = ?", Long.class, sideItem)).isNull();
    }

    @Test
    void 取消品項_寫歷史_發佈品項取消事件_重算訂單狀態() throws Exception {
        cancelItem(sideItem, "點錯");
        Map<String, Object> h = jdbc.queryForMap("SELECT order_item_id, employee_id, reason, before_summary FROM order_history WHERE action = 'ITEM_CANCELLED'");
        assertThat(h).containsEntry("order_item_id", sideItem).containsEntry("employee_id", null).containsEntry("reason", "點錯");
        assertThat(h.get("before_summary").toString()).contains("小菜");
        assertThat(orderEvents.events).containsExactly("CANCELLED:" + sideItem);
        // 還有未取消品項，訂單維持已送出
        assertThat(detail(session).get("orders").get(0).get("status").asText()).isEqualTo("SUBMITTED");
        cancelItem(beefItem, "全部不要");
        assertThat(detail(session).get("orders").get(0).get("status").asText()).isEqualTo("CANCELLED");
    }

    @Test
    void 取消品項後小計不含該品項() throws Exception {
        assertThat(detail(session).get("subtotal").asLong()).isEqualTo(400); // 170×2 ＋ 60
        cancelItem(sideItem, "x");
        assertThat(detail(session).get("subtotal").asLong()).isEqualTo(340);
    }

    @Test
    void 已完成不可取消() throws Exception {
        setItemStatus(beefItem, "DONE");
        MvcResult r = cancelItem(beefItem, "x");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("ORDER_ITEM_ALREADY_READY");
        assertThat(itemStatus(beefItem)).isEqualTo("DONE");
    }

    @Test
    void 製作中可以取消() throws Exception {
        setItemStatus(beefItem, "IN_PROGRESS");
        assertThat(status(cancelItem(beefItem, "x"))).isEqualTo(200);
    }

    @Test
    void 已取消的品項不可再取消() throws Exception {
        cancelItem(sideItem, "x");
        assertThat(errorCode(cancelItem(sideItem, "y"))).isEqualTo("ORDER_ITEM_CANCELLED");
    }

    @Test
    void 狀態不符時回對應錯誤() throws Exception {
        setItemStatus(beefItem, "DONE");
        setItemStatus(sideItem, "CANCELLED");
        assertThat(errorCode(cancelItem(beefItem, "x"))).isEqualTo("ORDER_ITEM_ALREADY_READY");
        assertThat(errorCode(cancelItem(sideItem, "x"))).isEqualTo("ORDER_ITEM_CANCELLED");
        addDraft(session, sideId, 1);
        long draftItem = detail(session).get("draft").get("items").get(0).get("id").asLong();
        assertThat(errorCode(cancelItem(draftItem, "x"))).isEqualTo("ORDER_NOT_EDITABLE");
        jdbc.update("UPDATE table_session SET checkout_in_progress = TRUE WHERE id = ?", session);
        assertThat(errorCode(cancelItem(beefItem, "x"))).isEqualTo("CHECKOUT_IN_PROGRESS");
        jdbc.update("UPDATE table_session SET checkout_in_progress = FALSE, status = 'CLOSED' WHERE id = ?", session);
        assertThat(errorCode(cancelItem(beefItem, "x"))).isEqualTo("SESSION_NOT_OPEN");
        assertThat(errorCode(cancelItem(999999, "x"))).isEqualTo("ORDER_ITEM_NOT_FOUND");
    }

    @Test
    void 舊畫面多送的PIN欄位不影響取消() throws Exception {
        MvcResult r = call(post("/api/pos/order-items/" + sideItem + "/cancel"), "{\"pin\":\"0000\",\"reason\":\"x\"}");
        assertThat(status(r)).isEqualTo(200);
        assertThat(itemStatus(sideItem)).isEqualTo("CANCELLED");
    }

    @Test
    void 理由必填且先格式後業務() throws Exception {
        for (String reason : new String[] {null, "", "   ", "x".repeat(256)}) {
            MvcResult r = cancelItem(sideItem, reason);
            assertThat(status(r)).as(String.valueOf(reason)).isEqualTo(400);
            assertThat(errorCode(r)).isEqualTo("VALIDATION_ERROR");
        }
        // 格式錯誤先於狀態檢查
        setItemStatus(sideItem, "DONE");
        assertThat(errorCode(cancelItem(sideItem, ""))).isEqualTo("VALIDATION_ERROR");
        assertThat(itemStatus(sideItem)).isEqualTo("DONE");
    }

    // ---- 5.6 取消整單 ----

    @Test
    void 取消整單_逐項取消並各自寫歷史發事件() throws Exception {
        MvcResult r = cancelOrder(orderId, "客人離開");
        assertThat(status(r)).isEqualTo(200);
        JsonNode b = body(r);
        assertThat(b.get("status").asText()).isEqualTo("CANCELLED");
        for (JsonNode i : b.get("items")) {
            assertThat(i.get("status").asText()).isEqualTo("CANCELLED");
            assertThat(i.get("cancelReason").asText()).isEqualTo("客人離開");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_history WHERE action = 'ITEM_CANCELLED'", Integer.class)).isEqualTo(2);
        assertThat(orderEvents.events).containsExactlyInAnyOrder("CANCELLED:" + beefItem, "CANCELLED:" + sideItem);
        assertThat(detail(session).get("subtotal").asLong()).isZero();
    }

    @Test
    void 取消整單_已取消的品項不重複處理() throws Exception {
        cancelItem(sideItem, "先取消小菜");
        orderEvents.clear();
        cancelOrder(orderId, "再取消整單");
        assertThat(orderEvents.events).containsExactly("CANCELLED:" + beefItem);
        assertThat(jdbc.queryForObject("SELECT cancel_reason FROM order_item WHERE id = ?", String.class, sideItem)).isEqualTo("先取消小菜");
    }

    @Test
    void 有任何已完成品項不可取消整單() throws Exception {
        setItemStatus(sideItem, "DONE");
        MvcResult r = cancelOrder(orderId, "x");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("ORDER_ITEM_ALREADY_READY");
        assertThat(itemStatus(beefItem)).isEqualTo("PENDING"); // 沒有部分取消
        assertThat(orderEvents.events).isEmpty();
    }

    @Test
    void 取消整單_狀態不符時回對應錯誤() throws Exception {
        jdbc.update("UPDATE table_session SET checkout_in_progress = TRUE WHERE id = ?", session);
        assertThat(errorCode(cancelOrder(orderId, "x"))).isEqualTo("CHECKOUT_IN_PROGRESS");
        jdbc.update("UPDATE table_session SET checkout_in_progress = FALSE, status = 'CLOSED' WHERE id = ?", session);
        assertThat(errorCode(cancelOrder(orderId, "x"))).isEqualTo("SESSION_NOT_OPEN");
        assertThat(itemStatus(beefItem)).isEqualTo("PENDING");
    }

    @Test
    void 取消整單的其他錯誤() throws Exception {
        assertThat(errorCode(cancelOrder(999999, "x"))).isEqualTo("ORDER_NOT_FOUND");
        addDraft(session, sideId, 1);
        long draftId = detail(session).get("draft").get("orderId").asLong();
        assertThat(errorCode(cancelOrder(draftId, "x"))).isEqualTo("ORDER_NOT_EDITABLE");
        assertThat(errorCode(cancelOrder(orderId, ""))).isEqualTo("VALIDATION_ERROR");
    }

    // ---- 5.7 取消開桌 ----

    @Test
    void 有未取消的正式單品項不可取消開桌() throws Exception {
        MvcResult r = cancelSession(session, "x");
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("SESSION_HAS_SUBMITTED_ORDERS");
        assertThat(sessionStatus(session)).isEqualTo("OPEN");
    }

    @Test
    void 只有草稿_取消開桌後草稿實體刪除_用餐已取消_桌位回空桌() throws Exception {
        long fresh = openSession();
        addDraft(fresh, beefId, 1, noodleId, 1);
        long tableId = jdbc.queryForObject("SELECT table_id FROM table_session WHERE id = ?", Long.class, fresh);
        MvcResult r = cancelSession(fresh, "客人沒來");
        assertThat(status(r)).isEqualTo(200);
        assertThat(body(r).get("status").asText()).isEqualTo("CANCELLED");
        assertThat(body(r).get("occupiesTable").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE session_id = ?", Integer.class, fresh)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM order_item WHERE session_id = ?", Integer.class, fresh)).isZero();
        assertThat(jdbc.queryForObject("SELECT occupying_table_id FROM table_session WHERE id = ?", Object.class, fresh)).isNull();
        assertThat(tableEvents.cancelled).contains(fresh);
        assertThat(status(call(post("/api/pos/tables/" + tableId + "/open"), "{\"guestCount\":2}"))).isEqualTo(201); // 桌位可再開
        Map<String, Object> audit = jdbc.queryForMap("SELECT actor_employee_id, actor_device_id, reason FROM audit_log WHERE action = 'SESSION_CANCELLED'");
        assertThat(audit).containsEntry("actor_employee_id", null).containsEntry("actor_device_id", pos.id())
                .containsEntry("reason", "客人沒來");
    }

    @Test
    void 正式單品項全部取消後可以取消開桌() throws Exception {
        cancelOrder(orderId, "全部取消");
        MvcResult r = cancelSession(session, "不用餐了");
        assertThat(status(r)).isEqualTo(200);
        assertThat(sessionStatus(session)).isEqualTo("CANCELLED");
        // 已取消的正式單仍保留
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE session_id = ? AND batch_no IS NOT NULL", Integer.class, session)).isEqualTo(1);
    }

    @Test
    void 空的用餐紀錄可以取消() throws Exception {
        long fresh = openSession();
        assertThat(status(cancelSession(fresh, "x"))).isEqualTo(200);
    }

    /** 卡 16.3（待決 #36）：取消開桌不用理由；不帶內容、空物件、空白理由都可以，稽核的理由為空。 */
    @Test
    void 取消開桌不用理由_不帶內容或空白理由都可以() throws Exception {
        for (String body : new String[] {null, "{}", "{\"reason\":\"   \"}"}) {
            long fresh = openSession();
            MvcResult r = call(post("/api/pos/sessions/" + fresh + "/cancel"), body);
            assertThat(status(r)).as(String.valueOf(body)).isEqualTo(200);
            assertThat(sessionStatus(fresh)).isEqualTo("CANCELLED");
            assertThat(jdbc.queryForObject("SELECT reason FROM audit_log WHERE action = 'SESSION_CANCELLED' AND target_id = ?",
                    String.class, String.valueOf(fresh))).as(String.valueOf(body)).isNull();
        }
    }

    @Test
    void 取消開桌帶理由仍記入稽核且去前後空白() throws Exception {
        long fresh = openSession();
        assertThat(status(cancelSession(fresh, "  客人沒來  "))).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT reason FROM audit_log WHERE action = 'SESSION_CANCELLED' AND target_id = ?",
                String.class, String.valueOf(fresh))).isEqualTo("客人沒來");
    }

    @Test
    void 取消開桌的錯誤() throws Exception {
        long fresh = openSession();
        assertThat(errorCode(cancelSession(999999, "x"))).isEqualTo("SESSION_NOT_FOUND");
        assertThat(errorCode(cancelSession(fresh, "x".repeat(256)))).isEqualTo("VALIDATION_ERROR"); // 卡 16.3：理由可不帶，但帶了不可超過 255 字
        jdbc.update("UPDATE table_session SET checkout_in_progress = TRUE WHERE id = ?", fresh);
        assertThat(errorCode(cancelSession(fresh, "x"))).isEqualTo("CHECKOUT_IN_PROGRESS");
        jdbc.update("UPDATE table_session SET checkout_in_progress = FALSE, pending_recheckout = TRUE WHERE id = ?", fresh);
        assertThat(errorCode(cancelSession(fresh, "x"))).isEqualTo("SESSION_PENDING_RECHECKOUT");
        jdbc.update("UPDATE table_session SET pending_recheckout = FALSE, status = 'CLOSED' WHERE id = ?", fresh);
        assertThat(errorCode(cancelSession(fresh, "x"))).isEqualTo("SESSION_NOT_OPEN");
    }

    @Test
    void 取消開桌被拒時草稿保留() throws Exception {
        long fresh = openSession();
        addDraft(fresh, beefId, 1);
        jdbc.update("UPDATE table_session SET checkout_in_progress = TRUE WHERE id = ?", fresh);
        assertThat(errorCode(cancelSession(fresh, "x"))).isEqualTo("CHECKOUT_IN_PROGRESS");
        assertThat(detail(fresh).get("draft").get("items")).hasSize(1);
        assertThat(tableEvents.cancelled).doesNotContain(fresh);
    }
}
