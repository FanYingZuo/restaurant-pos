package restaurant_pos.checkout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 卡 13.12：今日帳單 API（待決 #25 選 A；01-PLAN S7「今日帳單 API」）。
 * 預設時鐘 2026-03-02T00:00Z ＝ 台北 08:00，營業日 2026-03-02。
 */
class CheckoutListTest extends CheckoutTestBase {

    @Autowired
    EntityManagerFactory emf;

    private MvcResult list(String businessDate) throws Exception {
        return call(get(businessDate == null ? "/api/pos/checkouts" : "/api/pos/checkouts?businessDate=" + businessDate));
    }

    /** 開桌、送標準單、開始結帳並付清（440），回傳帳單編號。 */
    private long completedBill() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "req-" + s);
        long id = body(startCheckout(s)).get("id").asLong();
        payInFull(id);
        return id;
    }

    private static List<Long> ids(JsonNode rows) {
        List<Long> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.get("id").asLong()));
        return ids;
    }

    @Test
    void 指定營業日_四種狀態都列出_依編號遞增_欄位正確() throws Exception {
        long sA = openSession();
        submitStandardOrder(sA, "a");
        long completed = body(startCheckout(sA)).get("id").asLong();
        payInFull(completed);

        long sB = openSession();
        submitStandardOrder(sB, "b");
        long inProgress = body(startCheckout(sB)).get("id").asLong();

        long sC = openSession();
        submitStandardOrder(sC, "c");
        long abandoned = body(startCheckout(sC)).get("id").asLong();
        assertThat(status(abandon(abandoned))).isEqualTo(200);

        long sD = openSession();
        submitStandardOrder(sD, "d");
        long voided = body(startCheckout(sD)).get("id").asLong();
        payInFull(voided);
        assertThat(status(voidCheckout(voided, PIN, "打錯金額"))).isEqualTo(200);

        MvcResult r = list("2026-03-02");
        assertThat(status(r)).isEqualTo(200);
        JsonNode result = body(r);
        assertThat(result.get("businessDate").asText()).isEqualTo("2026-03-02");
        JsonNode rows = result.get("checkouts");
        assertThat(ids(rows)).containsExactly(completed, inProgress, abandoned, voided);

        JsonNode first = rows.get(0);
        List<String> fields = new ArrayList<>();
        first.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactly("id", "sessionId", "tableNo", "billNo", "status", "total", "createdAt",
                "completedAt", "voidable");
        assertThat(first.get("sessionId").asLong()).isEqualTo(sA);
        assertThat(first.get("tableNo").asText()).isEqualTo("T1");
        assertThat(first.get("billNo").asText()).isEqualTo("001");
        assertThat(first.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(first.get("total").asLong()).isEqualTo(440);
        assertThat(Instant.parse(first.get("createdAt").asText())).isEqualTo(clock.instant());
        assertThat(Instant.parse(first.get("completedAt").asText())).isEqualTo(clock.instant());
        assertThat(first.get("voidable").asBoolean()).as("已完成且為今天營業日").isTrue();

        JsonNode second = rows.get(1);
        assertThat(second.get("sessionId").asLong()).isEqualTo(sB);
        assertThat(second.get("tableNo").asText()).isEqualTo("T2");
        assertThat(second.get("billNo").asText()).isEqualTo("002");
        assertThat(second.get("status").asText()).isEqualTo("IN_PROGRESS");
        assertThat(second.get("completedAt").isNull()).as("未完成時 completedAt 照樣輸出 null").isTrue();

        assertThat(rows.get(2).get("status").asText()).isEqualTo("ABANDONED");
        assertThat(rows.get(3).get("status").asText()).isEqualTo("VOIDED");
        assertThat(rows.get(3).get("total").asLong()).isEqualTo(440);
        for (int i = 1; i < 4; i++) {
            assertThat(rows.get(i).get("voidable").asBoolean()).as("第 %d 筆不是已完成", i + 1).isFalse();
        }
    }

    @Test
    void 不給日期或空白_列出今天營業日_凌晨四點前仍算前一天() throws Exception {
        clock.set(Instant.parse("2026-03-02T19:30:00Z")); // 台北 3/3 03:30 → 營業日 3/2
        long id = completedBill();
        // 第三個是只有空白：MockMvc 會把網址編碼一次，所以直接寫空白字元（寫 %20 會被編成 %2520）
        for (String none : new String[] {null, "", " "}) {
            JsonNode result = body(list(none));
            assertThat(result.get("businessDate").asText()).as("參數：%s", none).isEqualTo("2026-03-02");
            assertThat(ids(result.get("checkouts"))).as("參數：%s", none).containsExactly(id);
        }

        clock.set(Instant.parse("2026-03-02T20:00:00Z")); // 台北 3/3 04:00 → 營業日 3/3
        JsonNode next = body(list(null));
        assertThat(next.get("businessDate").asText()).isEqualTo("2026-03-03");
        assertThat(next.get("checkouts")).isEmpty();
    }

    @Test
    void 只列該營業日_其他日期與未來日期回空清單() throws Exception {
        long id = completedBill();
        assertThat(ids(body(list("2026-03-02")).get("checkouts"))).containsExactly(id);

        JsonNode before = body(list("2026-03-01"));
        assertThat(before.get("businessDate").asText()).isEqualTo("2026-03-01");
        assertThat(before.get("checkouts")).isEmpty();
        assertThat(body(list("2026-03-03")).get("checkouts")).as("未來日期").isEmpty();
    }

    @Test
    void 已完成但不是今天營業日_不可作廢_與作廢API一致() throws Exception {
        long id = completedBill();
        clock.set(clock.instant().plus(Duration.ofDays(1)));

        JsonNode row = body(list("2026-03-02")).get("checkouts").get(0);
        assertThat(row.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(row.get("voidable").asBoolean()).isFalse();
        assertThat(errorCode(voidCheckout(id, PIN, "理由"))).isEqualTo("CHECKOUT_VOID_NOT_SAME_DAY");
    }

    @Test
    void 桌位已刪除_仍回原桌號() throws Exception {
        long s = openSession();
        submitStandardOrder(s, "a");
        long id = body(startCheckout(s)).get("id").asLong();
        payInFull(id);
        jdbc.update("UPDATE dining_table SET deleted_at = NOW(6) WHERE id = ?", tableOf(s));

        JsonNode row = body(list("2026-03-02")).get("checkouts").get(0);
        assertThat(row.get("tableNo").asText()).isEqualTo("T1");
    }

    @Test
    void 日期格式錯誤_回VALIDATION_ERROR() throws Exception {
        for (String bad : List.of("2026-13-01", "2026-02-30", "2026-3-2", "2026/03/02", "abc")) {
            MvcResult r = list(bad);
            assertThat(status(r)).as(bad).isEqualTo(400);
            assertThat(errorCode(r)).as(bad).isEqualTo("VALIDATION_ERROR");
        }
    }

    @Test
    void 查詢次數固定_不隨帳單數增加() throws Exception {
        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        completedBill();
        list(null); // 暖機
        stats.clear();
        list(null);
        long one = stats.getPrepareStatementCount();

        for (int i = 0; i < 4; i++) {
            completedBill();
        }
        stats.clear();
        JsonNode result = body(list(null));
        long five = stats.getPrepareStatementCount();

        assertThat(result.get("checkouts")).hasSize(5);
        assertThat(five).as("帳單增加後 SQL 數量相同").isEqualTo(one);
        assertThat(five).as("裝置驗證＋營業日設定兩項（時區、切換時間）＋帳單＋用餐紀錄＋桌位").isLessThanOrEqualTo(6);
    }

    @Test
    void 需要POS裝置憑證() throws Exception {
        assertThat(status(list(null))).isEqualTo(200);
        MvcResult r = mvc.perform(get("/api/pos/checkouts")).andReturn();
        assertThat(status(r)).isEqualTo(401);
    }
}
