package restaurant_pos.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 9.3 日結預覽與存檔、卡 9.4 工時報表 ＋ S9 驗收（01-PLAN S9）。預設營業日 2026-03-02。 */
class DayCloseAndWorkHoursTest extends ReportTestBase {

    @AfterEach
    void restorePaymentMethods() {
        jdbc.update("DELETE FROM payment_method WHERE code <> 'CASH'");
    }

    private MvcResult saveDayClose(String date, Object reserve, Object counted, String pin) throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", date);
        m.put("reserveFund", reserve);
        m.put("countedCash", counted);
        if (pin != null) {
            m.put("pin", pin);
        }
        return call(post("/api/pos/reports/day-close"), json.writeValueAsString(m));
    }

    // ---- 9.3 日結 ----

    @Test
    void 預覽免PIN_預期現金為備用金加現金入帳_不含找零() throws Exception {
        completedTable(); // 現金入帳 200 ＋ 240，找零 260
        MvcResult r = getReport("day-close/preview?date=2026-03-02&reserveFund=3000&countedCash=3440");
        assertThat(status(r)).isEqualTo(200);
        JsonNode b = body(r);
        assertThat(b.get("businessDate").asText()).isEqualTo("2026-03-02");
        assertThat(b.get("reserveFund").asLong()).isEqualTo(3000);
        assertThat(b.get("cashReceived").asLong()).isEqualTo(440);
        assertThat(b.get("expectedCash").asLong()).isEqualTo(3440);
        assertThat(b.get("countedCash").asLong()).isEqualTo(3440);
        assertThat(b.get("difference").asLong()).isZero();
        assertThat(body(getReport("day-close/preview?date=2026-03-02&reserveFund=3000&countedCash=3400"))
                .get("difference").asLong()).isEqualTo(-40);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM day_close", Integer.class)).isZero();
    }

    @Test
    void 現金入帳_只算已完成帳單的現金_不含其他付款方式與未完成帳單() throws Exception {
        jdbc.update("INSERT INTO payment_method (code, name, enabled, display_order) VALUES ('FAKE', '測試', TRUE, 9)");
        long s = openSession();
        long c = startStandardCheckout(s);
        pay(c, "cash", "CASH", 100);
        pay(c, "fake", "FAKE", 340); // 完成：現金 100、FAKE 340
        long s2 = openSession();
        long c2 = startStandardCheckout(s2);
        pay(c2, "partial", "CASH", 50); // 未完成
        JsonNode b = body(getReport("day-close/preview?date=2026-03-02&reserveFund=0&countedCash=0"));
        assertThat(b.get("cashReceived").asLong()).isEqualTo(100);
    }

    @Test
    void 預覽與存檔_未來日期_DAY_CLOSE_FUTURE_DATE() throws Exception {
        MvcResult r = getReport("day-close/preview?date=2026-03-03&reserveFund=0&countedCash=0");
        assertThat(status(r)).isEqualTo(400);
        assertThat(errorCode(r)).isEqualTo("DAY_CLOSE_FUTURE_DATE");
        assertThat(errorCode(saveDayClose("2026-03-03", 0, 0, PIN))).isEqualTo("DAY_CLOSE_FUTURE_DATE");
    }

    @Test
    void 存檔_先檢查日期再驗PIN_未來日期配錯PIN仍回日期錯誤() throws Exception {
        assertThat(errorCode(saveDayClose("2026-03-03", 0, 0, "0000"))).isEqualTo("DAY_CLOSE_FUTURE_DATE");
    }

    @Test
    void 存檔需PIN_201_記錄員工_同一天可多筆() throws Exception {
        completedTable();
        MvcResult r = saveDayClose("2026-03-02", 3000, 3440, PIN);
        assertThat(status(r)).isEqualTo(201);
        JsonNode b = body(r);
        assertThat(b.get("id").asLong()).isPositive();
        assertThat(b.get("employeeId").asLong()).isEqualTo(employeeId);
        assertThat(b.get("employeeName").asText()).isEqualTo("小明");
        assertThat(b.get("difference").asLong()).isZero();
        assertThat(b.get("closedAt").asText()).isEqualTo("2026-03-02T00:00:00Z");
        assertThat(status(saveDayClose("2026-03-02", 3000, 3500, PIN))).isEqualTo(201);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM day_close WHERE business_date = '2026-03-02'",
                Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT difference FROM day_close ORDER BY id DESC LIMIT 1",
                java.math.BigDecimal.class)).isEqualByComparingTo("60");
    }

    @Test
    void 存檔_PIN錯誤_INVALID_PIN_不存檔() throws Exception {
        MvcResult r = saveDayClose("2026-03-02", 0, 0, "0000");
        assertThat(status(r)).isEqualTo(403);
        assertThat(errorCode(r)).isEqualTo("INVALID_PIN");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM day_close", Integer.class)).isZero();
    }

    @Test
    void 格式錯誤_VALIDATION_ERROR() throws Exception {
        assertThat(errorCode(saveDayClose("2026-03-02", -1, 0, PIN))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(saveDayClose("2026-03-02", 0, 0, null))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(saveDayClose(null, 0, 0, PIN))).isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(getReport("day-close/preview?date=2026-03-02&reserveFund=-5&countedCash=0")))
                .isEqualTo("VALIDATION_ERROR");
        assertThat(errorCode(getReport("day-close/preview?date=2026-03-02&reserveFund=0"))).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void 過去日期可日結() throws Exception {
        assertThat(status(saveDayClose("2026-02-20", 1000, 1000, PIN))).isEqualTo(201);
    }

    // ---- 9.4 工時報表 ----

    private long hua;

    /** 今天設為 2026-03-20。小明：3/2 60 分、3/4 90 分 30 秒（已更正）、3/3 上班未打卡、今天上班中；
     *  小華（已停用）：3/10 30 分、3/9 下班未打卡。 */
    private void seedShifts() {
        clock.set(java.time.Instant.parse("2026-03-20T00:00:00Z"));
        hua = createEmployee("小華", "STAFF", "5678");
        jdbc.update("UPDATE employee SET deactivated_at = NOW(6), pin_hash = NULL WHERE id = ?", hua);
        shift(employeeId, "2026-03-02", "2026-03-02 01:00:00", "2026-03-02 02:00:00", false);
        shift(employeeId, "2026-03-04", "2026-03-04 01:00:00", "2026-03-04 02:30:30", true);
        shift(employeeId, "2026-03-03", null, "2026-03-03 05:00:00", false);
        shift(employeeId, "2026-03-20", "2026-03-19 23:00:00", null, false);
        shift(hua, "2026-03-10", "2026-03-10 01:00:00", "2026-03-10 01:30:59", false);
        shift(hua, "2026-03-09", "2026-03-09 01:00:00", null, false);
    }

    @Test
    void 依日分組_只計完整班次_分鐘捨去() throws Exception {
        seedShifts();
        JsonNode b = body(getReport("work-hours?from=2026-03-01&to=2026-03-20"));
        assertThat(b.get("groupBy").asText()).isEqualTo("DAY");
        JsonNode groups = b.get("groups");
        assertThat(groups).hasSize(3);
        assertThat(groups.get(0).get("periodStart").asText()).isEqualTo("2026-03-02");
        assertThat(groups.get(0).get("periodEnd").asText()).isEqualTo("2026-03-02");
        assertThat(groups.get(0).get("rows").get(0).get("minutes").asLong()).isEqualTo(60);
        assertThat(groups.get(1).get("rows").get(0).get("minutes").asLong()).isEqualTo(90);
        assertThat(groups.get(1).get("rows").get(0).get("includesCorrected").asBoolean()).isTrue();
        assertThat(groups.get(2).get("rows").get(0).get("minutes").asLong()).isEqualTo(30);
    }

    @Test
    void 依週分組_週一起算_已更正標示_停用員工名稱仍顯示() throws Exception {
        seedShifts();
        JsonNode groups = body(getReport("work-hours?from=2026-03-01&to=2026-03-20&groupBy=WEEK")).get("groups");
        assertThat(groups).hasSize(2);
        JsonNode week1 = groups.get(0);
        assertThat(week1.get("periodStart").asText()).isEqualTo("2026-03-02");
        assertThat(week1.get("periodEnd").asText()).isEqualTo("2026-03-08");
        JsonNode ming = week1.get("rows").get(0);
        assertThat(ming.get("employeeName").asText()).isEqualTo("小明");
        assertThat(ming.get("minutes").asLong()).isEqualTo(150);
        assertThat(ming.get("shiftCount").asLong()).isEqualTo(2);
        assertThat(ming.get("includesCorrected").asBoolean()).isTrue();
        JsonNode week2 = groups.get(1);
        assertThat(week2.get("periodStart").asText()).isEqualTo("2026-03-09");
        assertThat(week2.get("rows").get(0).get("employeeName").asText()).isEqualTo("小華");
        assertThat(week2.get("rows").get(0).get("includesCorrected").asBoolean()).isFalse();
    }

    @Test
    void 依月分組_裁切到查詢範圍() throws Exception {
        seedShifts();
        JsonNode groups = body(getReport("work-hours?from=2026-03-01&to=2026-03-20&groupBy=MONTH")).get("groups");
        assertThat(groups).hasSize(1);
        assertThat(groups.get(0).get("periodStart").asText()).isEqualTo("2026-03-01");
        assertThat(groups.get(0).get("periodEnd").asText()).isEqualTo("2026-03-20");
        assertThat(groups.get(0).get("rows")).hasSize(2);
    }

    @Test
    void 異常清單_上班未打卡與下班未打卡_今天上班中不列() throws Exception {
        seedShifts();
        JsonNode anomalies = body(getReport("work-hours?from=2026-03-01&to=2026-03-20")).get("anomalies");
        assertThat(anomalies).hasSize(2);
        assertThat(anomalies.get(0).get("state").asText()).isEqualTo("MISSING_CLOCK_IN");
        assertThat(anomalies.get(0).get("businessDate").asText()).isEqualTo("2026-03-03");
        assertThat(anomalies.get(0).get("minutes").isNull()).isTrue();
        assertThat(anomalies.get(1).get("state").asText()).isEqualTo("MISSING_CLOCK_OUT");
        assertThat(anomalies.get(1).get("employeeName").asText()).isEqualTo("小華");
    }

    @Test
    void 依員工篩選_不存在回EMPLOYEE_NOT_FOUND() throws Exception {
        seedShifts();
        JsonNode b = body(getReport("work-hours?from=2026-03-01&to=2026-03-20&groupBy=MONTH&employeeId=" + hua));
        assertThat(b.get("groups").get(0).get("rows")).hasSize(1);
        assertThat(b.get("groups").get(0).get("rows").get(0).get("employeeId").asLong()).isEqualTo(hua);
        assertThat(b.get("anomalies")).hasSize(1);
        MvcResult r = getReport("work-hours?from=2026-03-01&to=2026-03-20&employeeId=999999");
        assertThat(status(r)).isEqualTo(404);
        assertThat(errorCode(r)).isEqualTo("EMPLOYEE_NOT_FOUND");
    }

    @Test
    void 工時範圍與分組參數檢查() throws Exception {
        assertThat(errorCode(getReport("work-hours?from=2026-01-01&to=2026-04-03"))).isEqualTo("INVALID_DATE_RANGE");
        assertThat(errorCode(getReport("work-hours?from=2026-03-01&to=2026-03-02&groupBy=YEAR")))
                .isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void 沒有班次_回空分組與空異常() throws Exception {
        JsonNode b = body(getReport("work-hours?from=2026-03-01&to=2026-03-02"));
        assertThat(b.get("groups")).isEmpty();
        assertThat(b.get("anomalies")).isEmpty();
    }
}
