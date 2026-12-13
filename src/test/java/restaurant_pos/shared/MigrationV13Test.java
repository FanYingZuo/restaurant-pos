package restaurant_pos.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import restaurant_pos.support.AbstractIntegrationTest;

/**
 * 健檢 P2-3（D6）：V13 為 checkout 加上（營業日，狀態）索引。
 * 今日概況、日結現金與營業額報表都依營業日查詢 checkout，沒有這個索引時是全表掃描。
 */
class MigrationV13Test extends AbstractIntegrationTest {

    @Test
    void V13已成功套用() {
        Integer success = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '13' AND success = 1", Integer.class);
        assertThat(success).isEqualTo(1);
    }

    @Test
    void checkout有營業日與狀態的索引_營業日在前() {
        List<String> columns = jdbc.queryForList(
                "SELECT column_name FROM information_schema.statistics WHERE table_schema = DATABASE() "
                        + "AND table_name = 'checkout' AND index_name = 'idx_checkout_business_date' "
                        + "ORDER BY seq_in_index",
                String.class);
        assertThat(columns).containsExactly("business_date", "status");
    }
}
