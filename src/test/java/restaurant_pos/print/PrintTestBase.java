package restaurant_pos.print;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.order.OrderTestBase;
import restaurant_pos.shared.print.FilePrintPort;
import restaurant_pos.shared.print.PrintWorker;
import restaurant_pos.support.FakePrintPort;

/**
 * 列印測試輔助。print_job.content 可能含顧客 token：讀出後一律先以 {@link FilePrintPort#mask} 遮蔽再做比對，
 * 只有「是否含 token」用布林判斷（03-BOUNDARIES §3.2 第 3 點）。
 */
abstract class PrintTestBase extends OrderTestBase {

    @Autowired
    protected FakePrintPort printer;

    @Autowired
    protected PrintWorker worker;

    @BeforeEach
    void resetPrinter() {
        printer.reset();
    }

    /** 依建立順序列出工作的「類型:目標:狀態」。 */
    protected List<String> jobs() {
        return jdbc.queryForList("SELECT CONCAT(job_type, ':', target, ':', status) FROM print_job ORDER BY id",
                String.class);
    }

    protected List<Map<String, Object>> jobRows(String type) {
        return jdbc.queryForList("SELECT id, job_type, target, status, attempts, source, related_id, last_error, "
                + "next_attempt_at FROM print_job WHERE job_type = ? ORDER BY id", type);
    }

    /** 已遮蔽 token 的內容。 */
    protected String maskedContent(long jobId) {
        return FilePrintPort.mask(rawContent(jobId));
    }

    /** 原文（含 token）：只用於布林判斷或相等比較，不可放進斷言訊息。 */
    protected String rawContent(long jobId) {
        return jdbc.queryForObject("SELECT content FROM print_job WHERE id = ?", String.class, jobId);
    }

    protected long lastJobId(String type) {
        return jdbc.queryForObject("SELECT MAX(id) FROM print_job WHERE job_type = ?", Long.class, type);
    }

    protected String tokenOf(long sessionId) {
        return jdbc.queryForObject("SELECT token FROM table_session WHERE id = ?", String.class, sessionId);
    }

    protected long startCheckout(long sessionId) throws Exception {
        return body(call(post("/api/pos/sessions/" + sessionId + "/checkout"))).get("id").asLong();
    }

    protected MvcResult payCash(long checkoutId, String key, long amount) throws Exception {
        return call(post("/api/pos/checkouts/" + checkoutId + "/payments"),
                json.writeValueAsString(Map.of("paymentKey", key, "methodCode", "CASH", "receivedAmount", amount)));
    }
}
