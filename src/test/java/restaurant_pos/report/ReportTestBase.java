package restaurant_pos.report;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.order.OrderTestBase;

/** 報表測試輔助：結帳流程走 HTTP，班次以 SQL 直接寫入。 */
abstract class ReportTestBase extends OrderTestBase {

    /** 開桌、送標準單（小計 400、服務費 40、總計 440）、開始結帳，回傳帳單編號。 */
    protected long startStandardCheckout(long sessionId) throws Exception {
        submitStandardOrder(sessionId, "r-" + sessionId);
        return body(call(post("/api/pos/sessions/" + sessionId + "/checkout"))).get("id").asLong();
    }

    protected JsonNode pay(long checkoutId, String key, String method, long amount) throws Exception {
        return body(call(post("/api/pos/checkouts/" + checkoutId + "/payments"),
                json.writeValueAsString(Map.of("paymentKey", key, "methodCode", method, "receivedAmount", amount))));
    }

    /** 一桌完整結帳：現金 200 再 500（入帳 240、找零 260）。回傳帳單編號。 */
    protected long completedTable() throws Exception {
        long s = openSession();
        long c = startStandardCheckout(s);
        pay(c, "a", "CASH", 200);
        pay(c, "b", "CASH", 500);
        return c;
    }

    protected MvcResult getReport(String path) throws Exception {
        return call(get("/api/pos/reports/" + path));
    }

    protected void shift(long employeeId, String businessDate, String in, String out, boolean corrected) {
        jdbc.update("INSERT INTO work_shift (employee_id, business_date, clock_in_at, clock_out_at, corrected, created_at) "
                + "VALUES (?, ?, ?, ?, ?, NOW(6))", employeeId, businessDate, in, out, corrected);
    }
}
