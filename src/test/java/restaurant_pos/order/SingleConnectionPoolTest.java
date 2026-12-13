package restaurant_pos.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.kds.KdsMessage;
import restaurant_pos.shared.security.DeviceType;
import restaurant_pos.support.RecordingPusher;

/**
 * 待決 #31：一個請求同一時間只佔一條資料庫連線。
 * 連線池只留 1 條；若開桌、送單、開始製作途中還要第二條連線，就只能等到逾時，帳單號會失敗或推播會遺失。
 */
@TestPropertySource(properties = {
        "spring.datasource.hikari.maximum-pool-size=1",
        "spring.datasource.hikari.connection-timeout=2000"})
class SingleConnectionPoolTest extends OrderTestBase {

    @Autowired
    RecordingPusher recording;

    private TestDevice kds;

    @BeforeEach
    void kdsDevice() {
        kds = registerDevice(DeviceType.KDS);
        recording.clear();
    }

    /** 先建好今天（測試時鐘 2026-03-02）的帳單號流水列，讓下面的測試只檢查推播。 */
    private void todaySequenceExists() {
        jdbc.update("INSERT INTO daily_sequence (business_date, last_no) VALUES ('2026-03-02', 0)");
    }

    private MvcResult kdsCall(String path, String body) throws Exception {
        return mvc.perform(post(path).header("X-Device-Token", kds.token())
                .contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
    }

    @Test
    void 連線池只有一條時_當天第一次開桌仍拿到帳單號() throws Exception {
        long tableId = insert("INSERT INTO dining_table (table_no, capacity, shape, width, height, x, y, area, created_at) "
                + "VALUES ('A1', 4, 'SQUARE', 64, 64, 0, 0, '', NOW(6))");
        MvcResult r = call(post("/api/pos/tables/" + tableId + "/open"), "{\"guestCount\":2}");
        assertThat(status(r)).as("開桌回應").isBetween(200, 201);
        assertThat(body(r).get("billNo").asText()).isEqualTo("001");
    }

    @Test
    void 連線池只有一條時_送出訂單後兩站仍收到新增推播() throws Exception {
        todaySequenceExists();
        long s = openSession();
        recording.clear();
        submitStandardOrder(s, "r1");
        assertThat(recording.sent()).extracting(RecordingPusher.Sent::topic)
                .as("送單後的推播").containsExactlyInAnyOrder("/topic/kds/K1", "/topic/kds/K2");
        assertThat(recording.sent()).extracting(RecordingPusher.Sent::message)
                .allMatch(m -> m instanceof KdsMessage.ItemUpsert);
    }

    @Test
    void 連線池只有一條時_開始製作後仍收到更新推播() throws Exception {
        todaySequenceExists();
        long s = openSession();
        long beef = itemIdByName(submitStandardOrder(s, "r1"), "牛肉麵");
        recording.clear();
        MvcResult r = kdsCall("/api/kds/stations/K1/items/" + beef + "/start", "{\"expectedVersion\":0}");
        assertThat(status(r)).as("開始製作回應").isEqualTo(200);
        assertThat(recording.sent()).extracting(RecordingPusher.Sent::topic)
                .as("開始製作後的推播").containsExactly("/topic/kds/K1");
        KdsMessage.ItemUpsert upsert = (KdsMessage.ItemUpsert) recording.sent().get(0).message();
        assertThat(upsert.item().status()).isEqualTo(ItemStatus.IN_PROGRESS);
        assertThat(upsert.item().version()).isEqualTo(1);
    }
}
