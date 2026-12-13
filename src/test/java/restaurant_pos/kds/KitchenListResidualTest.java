package restaurant_pos.kds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import restaurant_pos.order.OrderItem;
import restaurant_pos.order.OrderTestBase;
import restaurant_pos.shared.security.DeviceType;

/** 廚房清單只讀取會列出的品項：前幾個營業日已結束的用餐紀錄留下的待處理／製作中品項，不列也不載入。 */
class KitchenListResidualTest extends OrderTestBase {

    @Autowired
    EntityManagerFactory emf;

    private TestDevice kds;

    @BeforeEach
    void kdsDevice() {
        kds = registerDevice(DeviceType.KDS);
    }

    private JsonNode items(String station) throws Exception {
        return body(mvc.perform(get("/api/kds/stations/" + station + "/items").header("X-Device-Token", kds.token()))
                .andReturn()).get("items");
    }

    private List<Long> ids(JsonNode items) {
        List<Long> ids = new ArrayList<>();
        items.forEach(i -> ids.add(i.get("orderItemId").asLong()));
        return ids;
    }

    /** 把用餐紀錄改成「前一個營業日已結束」，模擬打烊時沒有在 KDS 按完成的品項。 */
    private void closeOnPreviousDay(long sessionId) {
        jdbc.update("UPDATE table_session SET status = 'CLOSED', occupying_table_id = NULL, "
                + "business_date = '2026-03-01', closed_at = NOW(6) WHERE id = ?", sessionId);
    }

    @Test
    void 前幾天殘留的品項不列在清單_也不載入() throws Exception {
        long today = openSession();
        JsonNode order = submitStandardOrder(today, "r1");
        long todayBeef = itemIdByName(order, "牛肉麵");
        long todaySide = itemIdByName(order, "小菜");
        for (int i = 0; i < 3; i++) {
            long old = openSession();
            submitStandardOrder(old, "r1");
            closeOnPreviousDay(old);
        }
        items("K1"); // 暖機
        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();

        JsonNode k1 = items("K1");

        assertThat(ids(k1)).containsExactly(todayBeef);
        assertThat(stats.getEntityStatistics(OrderItem.class.getName()).getLoadCount())
                .as("只載入清單上的品項，不載入前幾天殘留的 3 筆").isEqualTo(1);
        assertThat(ids(items("K2"))).containsExactly(todaySide);
    }

    @Test
    void 今天已結束與使用中的品項照常列出_殘留增加時查詢次數不變() throws Exception {
        long open = openSession();
        long openBeef = itemIdByName(submitStandardOrder(open, "r1"), "牛肉麵");
        long closedToday = openSession();
        long closedBeef = itemIdByName(submitStandardOrder(closedToday, "r1"), "牛肉麵");
        jdbc.update("UPDATE table_session SET status = 'CLOSED', occupying_table_id = NULL, closed_at = NOW(6) WHERE id = ?",
                closedToday);
        items("K1"); // 暖機
        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.clear();
        assertThat(ids(items("K1"))).containsExactly(openBeef, closedBeef);
        long before = stats.getPrepareStatementCount();

        for (int i = 0; i < 5; i++) {
            long old = openSession();
            submitStandardOrder(old, "r1");
            closeOnPreviousDay(old);
        }
        stats.clear();
        assertThat(ids(items("K1"))).containsExactly(openBeef, closedBeef);
        assertThat(stats.getPrepareStatementCount()).as("殘留增加後 SQL 數量相同").isEqualTo(before);
        assertThat(stats.getPrepareStatementCount()).as("含裝置驗證在內的固定上限").isLessThanOrEqualTo(10);
    }
}
