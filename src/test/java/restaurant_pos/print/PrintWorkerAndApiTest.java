package restaurant_pos.print;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;

/** 卡 11.4 列印工作者與重試、卡 11.6 列印問題 API 與重印 API（01-PLAN S11）。 */
class PrintWorkerAndApiTest extends PrintTestBase {

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("SELECT status, attempts, next_attempt_at, last_error, printed_at FROM print_job WHERE id = ?", id);
    }

    private Instant nextAttempt(long id) {
        return ((java.time.LocalDateTime) row(id).get("next_attempt_at")).toInstant(java.time.ZoneOffset.UTC);
    }

    // ---- 11.4 列印工作者 ----

    @Test
    void 依建立順序列印_成功標已列印() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        assertThat(worker.runOnce()).isEqualTo(3);
        assertThat(printer.printed).extracting(p -> p.type() + ":" + p.target())
                .containsExactly("QR:RECEIPT", "KITCHEN:K1", "KITCHEN:K2");
        assertThat(jobs()).containsOnly("QR:RECEIPT:PRINTED", "KITCHEN:K1:PRINTED", "KITCHEN:K2:PRINTED");
        assertThat(row(lastJobId("QR")).get("printed_at")).isNotNull();
        assertThat(worker.runOnce()).isZero();
    }

    @Test
    void 失敗_嘗試次數加1_記錯誤摘要_等待5秒_不擋後面的工作() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        printer.failNext(1);
        worker.runOnce();
        long qr = lastJobId("QR");
        assertThat(row(qr).get("status")).isEqualTo("PENDING");
        assertThat(((Number) row(qr).get("attempts")).intValue()).isEqualTo(1);
        assertThat((String) row(qr).get("last_error")).isEqualTo("IOException: 印表機離線");
        assertThat(nextAttempt(qr)).isEqualTo(clock.instant().plusSeconds(5));
        assertThat(jobs()).containsExactly("QR:RECEIPT:PENDING", "KITCHEN:K1:PRINTED", "KITCHEN:K2:PRINTED");

        assertThat(worker.runOnce()).as("還沒到下次嘗試時間").isZero();
        clock.set(clock.instant().plusSeconds(5));
        worker.runOnce();
        assertThat(row(qr).get("status")).isEqualTo("PRINTED");
    }

    @Test
    void 等待依序5_15_30_60秒_嘗試滿5次標失敗不再重試() throws Exception {
        openSession();
        long qr = lastJobId("QR");
        printer.failNext(100);
        long[] waits = {5, 15, 30, 60};
        for (int i = 0; i < 4; i++) {
            worker.runOnce();
            assertThat(((Number) row(qr).get("attempts")).intValue()).isEqualTo(i + 1);
            assertThat(nextAttempt(qr)).isEqualTo(clock.instant().plusSeconds(waits[i]));
            clock.set(clock.instant().plusSeconds(waits[i]));
        }
        worker.runOnce();
        assertThat(row(qr).get("status")).isEqualTo("FAILED");
        assertThat(((Number) row(qr).get("attempts")).intValue()).isEqualTo(5);
        assertThat(row(qr).get("next_attempt_at")).isNull();
        clock.set(clock.instant().plusSeconds(3600));
        int callsBefore = printer.calls;
        worker.runOnce();
        assertThat(printer.calls).isEqualTo(callsBefore);
    }

    @Test
    void 嘗試上限依設定() throws Exception {
        jdbc.update("INSERT INTO app_setting (setting_key, setting_value, updated_at) VALUES ('print.retry.max', '2', NOW(6))");
        openSession();
        long qr = lastJobId("QR");
        printer.failNext(100);
        worker.runOnce();
        clock.set(clock.instant().plusSeconds(5));
        worker.runOnce();
        assertThat(row(qr).get("status")).isEqualTo("FAILED");
    }

    // ---- 11.6 列印問題 API ----

    @Test
    void 列印問題_列出失敗與等待超過30秒_不回內容() throws Exception {
        openSession();
        long failed = lastJobId("QR");
        jdbc.update("UPDATE print_job SET status = 'FAILED', attempts = 5, last_error = 'IOException', next_attempt_at = NULL WHERE id = ?", failed);
        openSession(); // 剛建立，不算問題
        long waiting = lastJobId("QR");
        JsonNode now = body(call(get("/api/pos/print/problems")));
        assertThat(now).hasSize(1);
        assertThat(now.get(0).get("id").asLong()).isEqualTo(failed);
        clock.set(clock.instant().plusSeconds(31));
        JsonNode later = body(call(get("/api/pos/print/problems")));
        assertThat(later).hasSize(2);
        assertThat(later.get(1).get("id").asLong()).isEqualTo(waiting);
        List<String> fields = new ArrayList<>();
        later.get(0).fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactlyInAnyOrder("id", "type", "target", "status", "attempts", "nextAttemptAt",
                "lastError", "source", "relatedId", "createdAt", "printedAt");
        assertThat(later.toString().contains("#t=")).as("列印問題不回內容").isFalse();
    }

    @Test
    void 已列印的工作不算問題() throws Exception {
        openSession();
        worker.runOnce();
        clock.set(clock.instant().plusSeconds(60));
        assertThat(body(call(get("/api/pos/print/problems")))).isEmpty();
    }

    // ---- 11.6 重印 ----

    @Test
    void 重印工作_建立新工作_原工作保留_內容完全相同() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long k1 = ((Number) jobRows("KITCHEN").get(0).get("id")).longValue();
        MvcResult r = call(post("/api/pos/print/jobs/" + k1 + "/reprint"));
        assertThat(status(r)).isEqualTo(201);
        JsonNode job = body(r);
        assertThat(job.get("id").asLong()).isNotEqualTo(k1);
        assertThat(job.get("source").asText()).isEqualTo("REPRINT");
        assertThat(job.get("type").asText()).isEqualTo("KITCHEN");
        assertThat(job.get("target").asText()).isEqualTo("K1");
        assertThat(job.get("status").asText()).isEqualTo("PENDING");
        assertThat(job.has("content")).isFalse();
        assertThat(rawContent(job.get("id").asLong())).isEqualTo(rawContent(k1));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM print_job WHERE id = ?", Integer.class, k1)).isEqualTo(1);
    }

    @Test
    void 重印不存在的工作_PRINT_JOB_NOT_FOUND() throws Exception {
        MvcResult r = call(post("/api/pos/print/jobs/999999/reprint"));
        assertThat(status(r)).isEqualTo(404);
        assertThat(errorCode(r)).isEqualTo("PRINT_JOB_NOT_FOUND");
    }

    @Test
    void 重印QR_不產生新token_內容與原QR單相同() throws Exception {
        long s = openSession();
        String tokenBefore = tokenOf(s);
        long original = lastJobId("QR");
        MvcResult r = call(post("/api/pos/sessions/" + s + "/reprint-qr"));
        assertThat(status(r)).isEqualTo(201);
        assertThat(body(r).get("type").asText()).isEqualTo(PrintJobType.QR.name());
        assertThat(body(r).get("source").asText()).isEqualTo("REPRINT");
        assertThat(tokenOf(s).equals(tokenBefore)).as("token 不變").isTrue();
        assertThat(rawContent(body(r).get("id").asLong())).isEqualTo(rawContent(original));
    }

    @Test
    void 重印QR_非使用中_SESSION_NOT_OPEN_不存在_SESSION_NOT_FOUND() throws Exception {
        long s = openSession();
        jdbc.update("UPDATE table_session SET status = 'CLOSED', occupying_table_id = NULL WHERE id = ?", s);
        MvcResult r = call(post("/api/pos/sessions/" + s + "/reprint-qr"));
        assertThat(status(r)).isEqualTo(409);
        assertThat(errorCode(r)).isEqualTo("SESSION_NOT_OPEN");
        assertThat(errorCode(call(post("/api/pos/sessions/999999/reprint-qr")))).isEqualTo("SESSION_NOT_FOUND");
    }

    @Test
    void 重印收據_以收據純函式重新產生_不存在回CHECKOUT_NOT_FOUND() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "r1");
        long c = startCheckout(s);
        payCash(c, "p1", 440);
        long original = lastJobId("RECEIPT");
        MvcResult r = call(post("/api/pos/checkouts/" + c + "/reprint-receipt"));
        assertThat(status(r)).isEqualTo(201);
        assertThat(body(r).get("source").asText()).isEqualTo("REPRINT");
        assertThat(rawContent(body(r).get("id").asLong())).isEqualTo(rawContent(original));
        assertThat(errorCode(call(post("/api/pos/checkouts/999999/reprint-receipt")))).isEqualTo("CHECKOUT_NOT_FOUND");
    }
}
