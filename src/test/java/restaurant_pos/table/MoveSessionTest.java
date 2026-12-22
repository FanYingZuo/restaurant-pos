package restaurant_pos.table;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 16.7 換桌（待決 #37；01-PLAN S4「換桌」、§4.6 鎖順序）。 */
class MoveSessionTest extends TableTestBase {

    private MvcResult move(long sessionId, String body) throws Exception {
        return call(post("/api/pos/sessions/" + sessionId + "/move"), body);
    }

    private MvcResult move(long sessionId, long tableId) throws Exception {
        return move(sessionId, "{\"tableId\":" + tableId + "}");
    }

    private Map<String, Object> sessionRow(long sessionId) {
        return jdbc.queryForMap("SELECT table_id, occupying_table_id, bill_no, token, status FROM table_session WHERE id = ?",
                sessionId);
    }

    @Test
    void 換到空桌_桌位與占桌改為新桌_帳單號與token不變() throws Exception {
        long a1 = table("A1");
        long b2 = table("B2");
        JsonNode opened = open(a1, 2);
        long s = opened.get("id").asLong();
        Map<String, Object> before = sessionRow(s);

        MvcResult r = move(s, b2);

        assertThat(status(r)).isEqualTo(200);
        assertThat(body(r).get("id").asLong()).isEqualTo(s);
        assertThat(body(r).get("tableId").asLong()).isEqualTo(b2);
        assertThat(body(r).get("tableNo").asText()).isEqualTo("B2");
        assertThat(body(r).get("billNo").asText()).isEqualTo(opened.get("billNo").asText());
        assertThat(body(r).get("occupiesTable").asBoolean()).isTrue();
        assertThat(body(r).has("token")).isFalse();
        Map<String, Object> after = sessionRow(s);
        assertThat(((Number) after.get("table_id")).longValue()).isEqualTo(b2);
        assertThat(((Number) after.get("occupying_table_id")).longValue()).isEqualTo(b2);
        assertThat(after.get("bill_no")).isEqualTo(before.get("bill_no"));
        assertThat(after.get("token")).isEqualTo(before.get("token"));
        assertThat(after.get("status")).isEqualTo("OPEN");
    }

    @Test
    void 換桌後原桌變空桌可以再開_新桌顯示使用中() throws Exception {
        long a1 = table("A1");
        long b2 = table("B2");
        long s = open(a1, 2).get("id").asLong();
        move(s, b2);
        for (JsonNode t : tableList()) {
            if (t.get("id").asLong() == a1) {
                assertThat(t.get("inUse").asBoolean()).isFalse();
            }
            if (t.get("id").asLong() == b2) {
                assertThat(t.get("inUse").asBoolean()).isTrue();
                assertThat(t.get("session").get("id").asLong()).isEqualTo(s);
            }
        }
        assertThat(status(call(post("/api/pos/tables/" + a1 + "/open"), "{\"guestCount\":3}"))).isEqualTo(201);
    }

    @Test
    void 換桌寫稽核_只記裝置與前後桌號_並發佈用餐換桌事件() throws Exception {
        long a1 = table("A1");
        long b2 = table("B2");
        long s = open(a1, 2).get("id").asLong();
        move(s, b2);
        Map<String, Object> audit = jdbc.queryForMap("SELECT target_type, target_id, before_value, after_value, "
                + "actor_employee_id, actor_device_id FROM audit_log WHERE action = 'SESSION_MOVED'");
        assertThat(audit).containsEntry("target_type", "table_session").containsEntry("target_id", String.valueOf(s))
                .containsEntry("before_value", "A1").containsEntry("after_value", "B2")
                .containsEntry("actor_employee_id", null).containsEntry("actor_device_id", pos.id());
        assertThat(events.moved).containsExactly(s);
    }

    @Test
    void 目標桌使用中回TABLE_OCCUPIED_兩桌都不變() throws Exception {
        long a1 = table("A1");
        long b2 = table("B2");
        long s1 = open(a1, 2).get("id").asLong();
        long s2 = open(b2, 2).get("id").asLong();
        MvcResult r = move(s1, b2);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("TABLE_OCCUPIED");
        assertThat(((Number) sessionRow(s1).get("occupying_table_id")).longValue()).isEqualTo(a1);
        assertThat(((Number) sessionRow(s2).get("occupying_table_id")).longValue()).isEqualTo(b2);
        assertThat(events.moved).isEmpty();
    }

    @Test
    void 請求格式與目標桌的錯誤() throws Exception {
        long a1 = table("A1");
        long b2 = table("B2");
        long s = open(a1, 2).get("id").asLong();
        assertThat(errorCode(move(s, a1))).isEqualTo("VALIDATION_ERROR"); // 換到原桌
        assertThat(errorCode(move(s, "{}"))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(move(s, 999999))).isEqualTo("TABLE_NOT_FOUND");
        jdbc.update("UPDATE dining_table SET deleted_at = NOW(6) WHERE id = ?", b2);
        assertThat(errorCode(move(s, b2))).isEqualTo("TABLE_NOT_FOUND");
        assertThat(((Number) sessionRow(s).get("occupying_table_id")).longValue()).isEqualTo(a1);
    }

    @Test
    void 用餐紀錄狀態的錯誤() throws Exception {
        long a1 = table("A1");
        long b2 = table("B2");
        long s = open(a1, 2).get("id").asLong();
        assertThat(errorCode(move(999999, b2))).isEqualTo("SESSION_NOT_FOUND");
        jdbc.update("UPDATE table_session SET checkout_in_progress = TRUE WHERE id = ?", s);
        assertThat(errorCode(move(s, b2))).isEqualTo("CHECKOUT_IN_PROGRESS");
        jdbc.update("UPDATE table_session SET checkout_in_progress = FALSE, pending_recheckout = TRUE, "
                + "occupying_table_id = NULL WHERE id = ?", s);
        assertThat(errorCode(move(s, b2))).isEqualTo("SESSION_PENDING_RECHECKOUT");
        jdbc.update("UPDATE table_session SET pending_recheckout = FALSE, status = 'CLOSED' WHERE id = ?", s);
        MvcResult r = move(s, b2);
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("SESSION_NOT_OPEN");
        assertThat(events.moved).isEmpty();
    }

    // ---- 併發（§4.6：目標桌位上鎖＋占桌唯一索引） ----

    private List<MvcResult> runTogether(List<Callable<MvcResult>> calls) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(calls.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        for (Callable<MvcResult> c : calls) {
            futures.add(pool.submit(() -> {
                start.await();
                return c.call();
            }));
        }
        start.countDown();
        List<MvcResult> results = new ArrayList<>();
        for (Future<MvcResult> f : futures) {
            results.add(f.get());
        }
        pool.shutdown();
        return results;
    }

    private void assertOnlyOneSucceeded(List<MvcResult> results, int okStatus) throws Exception {
        int ok = 0;
        for (MvcResult r : results) {
            if (status(r) == okStatus) {
                ok++;
            } else {
                assertThat(status(r)).as(r.getResponse().getContentAsString()).isEqualTo(409);
                assertThat(errorCode(r)).isIn("TABLE_OCCUPIED", "CONCURRENT_MODIFICATION");
            }
        }
        assertThat(ok).isEqualTo(1);
    }

    @Test
    void 同時把多桌換到同一張空桌只有一個成功() throws Exception {
        long target = table("Z9");
        List<Long> sessions = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            sessions.add(open(table("T" + i), 2).get("id").asLong());
        }
        List<Callable<MvcResult>> calls = new ArrayList<>();
        for (long s : sessions) {
            calls.add(() -> move(s, target));
        }
        assertOnlyOneSucceeded(runTogether(calls), 200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM table_session WHERE occupying_table_id = ?", Integer.class,
                target)).isEqualTo(1);
        assertThat(events.moved).hasSize(1);
    }

    @Test
    void 同時開桌與換桌到同一張桌只有一個成功() throws Exception {
        long target = table("Z9");
        long s = open(table("A1"), 2).get("id").asLong();
        List<MvcResult> results = runTogether(List.of(
                () -> move(s, target),
                () -> call(post("/api/pos/tables/" + target + "/open"), "{\"guestCount\":2}")));
        int ok = (status(results.get(0)) == 200 ? 1 : 0) + (status(results.get(1)) == 201 ? 1 : 0);
        assertThat(ok).as(results.get(0).getResponse().getContentAsString() + " / "
                + results.get(1).getResponse().getContentAsString()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM table_session WHERE occupying_table_id = ?", Integer.class,
                target)).isEqualTo(1);
    }
}
