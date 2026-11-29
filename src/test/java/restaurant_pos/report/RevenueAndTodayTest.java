package restaurant_pos.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 9.1 營業額報表、卡 9.2 今日總覽（01-PLAN S9）。預設營業日 2026-03-02。 */
class RevenueAndTodayTest extends ReportTestBase {

    @Test
    void 逐日_沒資料的日子回0_合計列() throws Exception {
        completedTable();
        MvcResult r = getReport("revenue?from=2026-03-01&to=2026-03-03");
        assertThat(status(r)).isEqualTo(200);
        JsonNode b = body(r);
        assertThat(b.get("from").asText()).isEqualTo("2026-03-01");
        assertThat(b.get("to").asText()).isEqualTo("2026-03-03");
        JsonNode days = b.get("days");
        assertThat(days).hasSize(3);
        assertThat(days.get(0).get("businessDate").asText()).isEqualTo("2026-03-01");
        assertThat(days.get(0).get("revenue").asLong()).isZero();
        assertThat(days.get(0).get("tableCount").asLong()).isZero();
        JsonNode today = days.get(1);
        assertThat(today.get("tableCount").asLong()).isEqualTo(1);
        assertThat(today.get("guestCount").asLong()).isEqualTo(2);
        assertThat(today.get("revenue").asLong()).isEqualTo(440);
        assertThat(today.get("subtotal").asLong()).isEqualTo(400);
        assertThat(today.get("serviceCharge").asLong()).isEqualTo(40);
        assertThat(days.get(2).get("revenue").asLong()).isZero();
        JsonNode total = b.get("total");
        assertThat(total.get("revenue").asLong()).isEqualTo(440);
        assertThat(total.get("tableCount").asLong()).isEqualTo(1);
        assertThat(total.has("businessDate")).isFalse();
    }

    @Test
    void 未完成帳單不計營業額() throws Exception {
        long s = openSession();
        startStandardCheckout(s);
        JsonNode day = body(getReport("revenue?from=2026-03-02&to=2026-03-02")).get("days").get(0);
        assertThat(day.get("revenue").asLong()).isZero();
        assertThat(day.get("tableCount").asLong()).isZero();
    }

    @Test
    void 作廢數_放棄數_退回付款數_取消品項數() throws Exception {
        // 作廢一張
        long voided = completedTable();
        call(post("/api/pos/checkouts/" + voided + "/void"), pinReason(PIN, "打錯"));
        // 放棄一張（先付再退回，計一筆退回）
        long s2 = openSession();
        long c2 = startStandardCheckout(s2);
        long paymentId = pay(c2, "x", "CASH", 100).get("payments").get(0).get("id").asLong();
        call(post("/api/pos/checkouts/" + c2 + "/payments/" + paymentId + "/refund"), pinReason(PIN, "退"));
        call(post("/api/pos/checkouts/" + c2 + "/abandon"));
        // 取消一個品項
        long s3 = openSession();
        JsonNode order = submitStandardOrder(s3, "r3");
        cancelItem(itemIdByName(order, "小菜"), PIN, "客人不要了");

        JsonNode day = body(getReport("revenue?from=2026-03-02&to=2026-03-02")).get("days").get(0);
        assertThat(day.get("voidCount").asLong()).isEqualTo(1);
        assertThat(day.get("abandonCount").asLong()).isEqualTo(1);
        assertThat(day.get("refundCount").asLong()).isEqualTo(1);
        assertThat(day.get("cancelledItemCount").asLong()).isEqualTo(1);
        assertThat(day.get("revenue").asLong()).isZero();
    }

    @Test
    void 範圍92天邊界_91天可以_92天不行() throws Exception {
        assertThat(status(getReport("revenue?from=2026-01-01&to=2026-04-02"))).isEqualTo(200); // 相差 91 天
        MvcResult r = getReport("revenue?from=2026-01-01&to=2026-04-03");
        assertThat(status(r)).isEqualTo(400);
        assertThat(errorCode(r)).isEqualTo("INVALID_DATE_RANGE");
        assertThat(errorCode(getReport("revenue?from=2026-03-03&to=2026-03-02"))).isEqualTo("INVALID_DATE_RANGE");
    }

    @Test
    void 缺參數或格式錯誤_VALIDATION_ERROR() throws Exception {
        assertThat(errorCode(getReport("revenue?from=2026-03-01"))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(getReport("revenue?from=2026/03/01&to=2026-03-02"))).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void 報表不改資料() throws Exception {
        completedTable();
        Integer before = jdbc.queryForObject("SELECT COUNT(*) FROM audit_log", Integer.class);
        getReport("revenue?from=2026-03-01&to=2026-03-03");
        getReport("today");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_log", Integer.class)).isEqualTo(before);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM day_close", Integer.class)).isZero();
    }

    // ---- 9.2 今日總覽 ----

    @Test
    void 今日總覽_營業額_使用中桌數_上班中人數_即時正確() throws Exception {
        JsonNode empty = body(getReport("today"));
        assertThat(empty.get("businessDate").asText()).isEqualTo("2026-03-02");
        assertThat(empty.get("revenue").asLong()).isZero();
        assertThat(empty.get("openTableCount").asLong()).isZero();
        assertThat(empty.get("onDutyCount").asLong()).isZero();

        long s = openSession();
        openSession();
        shift(employeeId, "2026-03-02", "2026-03-01 23:00:00", null, false);
        JsonNode mid = body(getReport("today"));
        assertThat(mid.get("openTableCount").asLong()).isEqualTo(2);
        assertThat(mid.get("onDutyCount").asLong()).isEqualTo(1);

        long c = startStandardCheckout(s);
        pay(c, "full", "CASH", 440);
        JsonNode after = body(getReport("today"));
        assertThat(after.get("revenue").asLong()).isEqualTo(440);
        assertThat(after.get("openTableCount").asLong()).isEqualTo(1);
    }

    @Test
    void 今日總覽_前一營業日沒下班的班次不算上班中_已下班不算() throws Exception {
        long other = createEmployee("小華", "STAFF", "5678");
        shift(employeeId, "2026-03-01", "2026-02-28 23:00:00", null, false);
        shift(other, "2026-03-02", "2026-03-01 22:00:00", "2026-03-01 23:00:00", false);
        assertThat(body(getReport("today")).get("onDutyCount").asLong()).isZero();
    }

    @Test
    void 今日總覽_昨天營業日的營業額不算() throws Exception {
        completedTable();
        clock.set(clock.instant().plusSeconds(24 * 3600));
        JsonNode b = body(getReport("today"));
        assertThat(b.get("businessDate").asText()).isEqualTo("2026-03-03");
        assertThat(b.get("revenue").asLong()).isZero();
    }
}
