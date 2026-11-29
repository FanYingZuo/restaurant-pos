package restaurant_pos.customer;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import restaurant_pos.order.OrderTestBase;

/**
 * 顧客端測試輔助。顧客 token 是測試中開桌時隨機產生的值，只從資料庫讀出放進標頭，
 * 不出現在任何斷言訊息或輸出中（03-BOUNDARIES §3）。
 */
abstract class CustomerTestBase extends OrderTestBase {

    protected String tokenOf(long sessionId) {
        return jdbc.queryForObject("SELECT token FROM table_session WHERE id = ?", String.class, sessionId);
    }

    /** 顧客呼叫：不帶裝置憑證；token 為 null 時不帶標頭。 */
    protected MvcResult customer(MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        if (token != null) {
            request = request.header("X-Session-Token", token);
        }
        if (body != null) {
            request = request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request).andReturn();
    }

    protected MvcResult verify(long sessionId, String token) throws Exception {
        return customer(get("/api/customer/sessions/" + sessionId), token, null);
    }

    protected MvcResult viewOrders(long sessionId, String token) throws Exception {
        return customer(get("/api/customer/sessions/" + sessionId + "/orders"), token, null);
    }

    /** 一個品項：菜單品項、數量、備註、選項（「選項編號, 數量」成對）。 */
    protected Map<String, Object> line(long menuItemId, int quantity, String note, long... mods) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("menuItemId", menuItemId);
        m.put("quantity", quantity);
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i + 1 < mods.length; i += 2) {
            list.add(Map.of("modifierId", mods[i], "quantity", mods[i + 1]));
        }
        m.put("modifiers", list);
        if (note != null) {
            m.put("note", note);
        }
        return m;
    }

    protected MvcResult customerSubmit(long sessionId, String token, String requestId, List<Map<String, Object>> lines,
            String note) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        if (requestId != null) {
            body.put("requestId", requestId);
        }
        if (lines != null) {
            body.put("items", lines);
        }
        if (note != null) {
            body.put("note", note);
        }
        return customer(post("/api/customer/sessions/" + sessionId + "/orders"), token, json.writeValueAsString(body));
    }

    /** 標準顧客單：牛肉麵×2（加麵）＋備註「少辣」，訂單備註「不要香菜」。 */
    protected MvcResult standardCustomerOrder(long sessionId, String requestId) throws Exception {
        return customerSubmit(sessionId, tokenOf(sessionId), requestId, List.of(line(beefId, 2, "少辣", noodleId, 1)),
                "不要香菜");
    }

    protected void advanceSeconds(long seconds) {
        clock.set(clock.instant().plusSeconds(seconds));
    }
}
