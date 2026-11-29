package restaurant_pos.customer;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/** 卡 8.1：顧客 token 驗證＋驗證用餐紀錄 API（01-PLAN S8「顧客驗證」「可點餐」、§4.5 顧客 token）。 */
class CustomerVerifyTest extends CustomerTestBase {

    @Test
    void 正確token_回狀態桌號到期與可點餐() throws Exception {
        long s = openSession();
        MvcResult r = verify(s, tokenOf(s));
        assertThat(status(r)).isEqualTo(200);
        JsonNode b = body(r);
        assertThat(b.get("sessionId").asLong()).isEqualTo(s);
        assertThat(b.get("status").asText()).isEqualTo("OPEN");
        assertThat(b.get("tableNo").asText()).startsWith("T");
        assertThat(b.get("qrExpiresAt").asText()).isEqualTo("2026-03-02T04:00:00Z");
        assertThat(b.get("expired").asBoolean()).isFalse();
        assertThat(b.get("canOrder").asBoolean()).isTrue();
        assertThat(b.get("serviceChargeEnabled").asBoolean()).isTrue();
    }

    @Test
    void 回應欄位固定_不含token() throws Exception {
        long s = openSession();
        List<String> names = new ArrayList<>();
        body(verify(s, tokenOf(s))).fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("sessionId", "status", "tableNo", "qrExpiresAt", "expired",
                "canOrder", "serviceChargeEnabled");
    }

    @Test
    void 缺token_長度不符_token不符_用餐紀錄不存在_回完全相同的SESSION_TOKEN_INVALID() throws Exception {
        long s = openSession();
        String good = tokenOf(s);
        String wrongSameLength = (good.charAt(0) == 'A' ? "B" : "A") + good.substring(1);
        List<MvcResult> results = List.of(
                verify(s, null),
                verify(s, "short"),
                verify(s, good + "x"),
                verify(s, wrongSameLength),
                verify(999999, good));
        String first = null;
        for (MvcResult r : results) {
            assertThat(status(r)).isEqualTo(401);
            JsonNode b = body(r);
            assertThat(b.get("code").asText()).isEqualTo("SESSION_TOKEN_INVALID");
            String shape = b.get("code").asText() + "|" + b.get("message").asText() + "|" + fieldNames(b);
            if (first == null) {
                first = shape;
            }
            assertThat(shape).isEqualTo(first);
        }
    }

    @Test
    void 另一桌的token不能用() throws Exception {
        long a = openSession();
        long b = openSession();
        assertThat(errorCode(verify(a, tokenOf(b)))).isEqualTo("SESSION_TOKEN_INVALID");
    }

    @Test
    void 驗證不檢查狀態_已結束仍回200但不可點餐() throws Exception {
        long s = openSession();
        jdbc.update("UPDATE table_session SET status = 'CLOSED', occupying_table_id = NULL WHERE id = ?", s);
        JsonNode b = body(verify(s, tokenOf(s)));
        assertThat(b.get("status").asText()).isEqualTo("CLOSED");
        assertThat(b.get("canOrder").asBoolean()).isFalse();
    }

    @Test
    void 驗證不檢查過期_過期仍回200_expired為真不可點餐() throws Exception {
        long s = openSession();
        clock.set(clock.instant().plusSeconds(4 * 3600));
        JsonNode b = body(verify(s, tokenOf(s)));
        assertThat(b.get("expired").asBoolean()).isTrue();
        assertThat(b.get("canOrder").asBoolean()).isFalse();
    }

    @Test
    void 結帳中不可點餐() throws Exception {
        long s = openSession();
        jdbc.update("UPDATE table_session SET checkout_in_progress = TRUE WHERE id = ?", s);
        assertThat(body(verify(s, tokenOf(s))).get("canOrder").asBoolean()).isFalse();
    }

    @Test
    void 待重新結帳不可點餐() throws Exception {
        long s = openSession();
        jdbc.update("UPDATE table_session SET pending_recheckout = TRUE, occupying_table_id = NULL WHERE id = ?", s);
        assertThat(body(verify(s, tokenOf(s))).get("canOrder").asBoolean()).isFalse();
    }

    @Test
    void 顧客API不需要裝置憑證_帶了裝置憑證也不影響() throws Exception {
        long s = openSession();
        MvcResult r = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/customer/sessions/" + s).header("X-Session-Token", tokenOf(s))
                .header("X-Device-Token", pos.token())).andReturn();
        assertThat(status(r)).isEqualTo(200);
    }

    private static String fieldNames(JsonNode b) {
        List<String> names = new ArrayList<>();
        b.fieldNames().forEachRemaining(names::add);
        return String.join(",", names);
    }
}
