package restaurant_pos.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 健檢 P1-1（方案 A）：看板小計 API 一次查多個用餐紀錄的小計。
 * 小計必須與用餐詳情的小計完全相同（只算正式單未取消品項，不含草稿與服務費），查詢次數固定。
 */
class SessionSubtotalsTest extends OrderTestBase {

    @Autowired
    EntityManagerFactory emf;

    private MvcResult subtotalsCall(String ids) throws Exception {
        return call(get("/api/pos/sessions/subtotals?ids=" + ids));
    }

    /** 回應轉成「編號 → 小計」，保留回應順序。 */
    private Map<Long, Long> subtotals(long... ids) throws Exception {
        MvcResult r = subtotalsCall(LongStream.of(ids).mapToObj(Long::toString).collect(Collectors.joining(",")));
        assertThat(status(r)).isEqualTo(200);
        Map<Long, Long> result = new LinkedHashMap<>();
        for (JsonNode row : body(r)) {
            result.put(row.get("sessionId").asLong(), row.get("subtotal").asLong());
        }
        return result;
    }

    @Test
    void 小計與用餐詳情完全相同_涵蓋草稿取消選項多批次修改與沒有品項() throws Exception {
        long empty = openSession(); // 沒有草稿也沒有訂單

        long withDraft = openSession();
        submitStandardOrder(withDraft, "r1"); // 170×2 ＋ 60 ＝ 400
        addDraft(withDraft, beefId, 5); // 草稿不計

        long withCancel = openSession();
        JsonNode first = submitStandardOrder(withCancel, "r1");
        addDraft(withCancel, sideId, 2);
        long secondOrder = body(submit(withCancel, "r2", null)).get("orderId").asLong();
        cancelItem(itemIdByName(first, "小菜"), "x"); // 取消品項
        call(post("/api/pos/orders/" + secondOrder + "/cancel"), reasonOnly("全取消")); // 取消整單

        long withOptions = openSession();
        addDraft(withOptions, beefId, 2, noodleId, 1, eggId, 1); // (150＋20＋15)×2
        addDraft(withOptions, spicyId, 1, hotId, 1); // 120＋5
        submit(withOptions, "r1", null);
        addDraft(withOptions, sideId, 3); // 第二批 60×3
        submit(withOptions, "r2", null);
        long beefItem = itemIdByName(detail(withOptions).get("orders").get(0), "牛肉麵");
        assertThat(status(modify(beefItem, 0, 1, "", eggId, 1))).isEqualTo(200); // 改成 (150＋15)×1

        long closed = openSession();
        submitStandardOrder(closed, "r1");
        jdbc.update("UPDATE table_session SET status = 'CLOSED' WHERE id = ?", closed);

        long missing = 999_999_999L;
        long[] asked = {withOptions, empty, missing, withDraft, withCancel, closed, empty}; // 亂序、含重複
        Map<Long, Long> result = subtotals(asked);

        assertThat(new ArrayList<>(result.keySet())).as("每個編號一筆、依編號遞增")
                .containsExactlyElementsOf(LongStream.of(asked).boxed().distinct().sorted().toList());
        assertThat(result).containsEntry(empty, 0L).containsEntry(withDraft, 400L).containsEntry(withCancel, 340L)
                .containsEntry(withOptions, 165L + 125L + 180L).containsEntry(closed, 400L)
                .containsEntry(missing, 0L);
        for (long s : new long[] {empty, withDraft, withCancel, withOptions, closed}) {
            assertThat(result.get(s)).as("用餐紀錄 %d 與用餐詳情的小計相同", s)
                    .isEqualTo(detail(s).get("subtotal").asLong());
        }
    }

    @Test
    void 查詢次數固定_不隨用餐紀錄數增加() throws Exception {
        Statistics stats = emf.unwrap(SessionFactory.class).getStatistics();
        long a = openSession();
        submitStandardOrder(a, "r1");
        subtotals(a); // 暖機
        stats.clear();
        subtotals(a);
        long one = stats.getPrepareStatementCount();

        List<Long> ids = new ArrayList<>(List.of(a));
        for (int i = 0; i < 6; i++) {
            long s = openSession();
            submitStandardOrder(s, "r1");
            ids.add(s);
        }
        stats.clear();
        Map<Long, Long> many = subtotals(ids.stream().mapToLong(Long::longValue).toArray());
        long seven = stats.getPrepareStatementCount();

        assertThat(many).hasSize(7).allSatisfy((id, subtotal) -> assertThat(subtotal).isEqualTo(400L));
        assertThat(seven).as("用餐紀錄增加後 SQL 數量相同").isEqualTo(one);
        assertThat(seven).as("裝置驗證一次＋小計一次").isLessThanOrEqualTo(2);
    }

    @Test
    void 格式錯誤回VALIDATION_ERROR_編號最多100個() throws Exception {
        long s = openSession();
        MvcResult ok = subtotalsCall(String.valueOf(s));
        assertThat(status(ok)).isEqualTo(200);
        List<String> fields = new ArrayList<>();
        body(ok).get(0).fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactly("sessionId", "subtotal");

        String hundred = LongStream.rangeClosed(1, 100).mapToObj(Long::toString).collect(Collectors.joining(","));
        assertThat(status(subtotalsCall(hundred))).as("100 個可以").isEqualTo(200);

        Map<String, MvcResult> bad = new LinkedHashMap<>();
        bad.put("缺少 ids", call(get("/api/pos/sessions/subtotals")));
        bad.put("空白", subtotalsCall(""));
        bad.put("不是數字", subtotalsCall("abc"));
        bad.put("有空的項目", subtotalsCall("1,,2"));
        bad.put("超過 100 個", subtotalsCall(hundred + ",101"));
        bad.forEach((label, r) -> {
            assertThat(status(r)).as(label).isEqualTo(400);
            try {
                assertThat(errorCode(r)).as(label).isEqualTo("VALIDATION_ERROR");
            } catch (Exception e) {
                throw new AssertionError(label, e);
            }
        });
    }

    @Test
    void 需要POS裝置憑證() throws Exception {
        long s = openSession();
        assertThat(status(subtotalsCall(String.valueOf(s)))).isEqualTo(200);
        MvcResult r = mvc.perform(get("/api/pos/sessions/subtotals?ids=" + s)).andReturn();
        assertThat(status(r)).isEqualTo(401);
    }
}
