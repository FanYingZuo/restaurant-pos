package restaurant_pos.print;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;

/**
 * 卡 11.7：S11 驗收（01-PLAN S11 完成條件）。依 S10 的流程加列印驗證：開桌有 QR 單、第 7 步有 K2 廚房單、
 * 第 10 步有取消單、第 12 步有收據，經列印工作者後狀態皆為已列印；假列印設為失敗後重印一張收據、重試後成功。
 */
class S11AcceptanceTest extends PrintTestBase {

    @Test
    void S10流程加列印驗證_重印收據失敗後重試成功() throws Exception {
        // 開桌 → QR 單
        long s = openSession();
        // 第 6 步（以服務員代替顧客送牛肉麵）與第 7 步：小菜 → K2 廚房單
        addDraft(s, beefId, 2, noodleId, 1);
        submit(s, "b1", null);
        addDraft(s, sideId, 1);
        JsonNode batch2 = body(submit(s, "b2", null));
        assertThat(batch2.get("batchNo").asInt()).isEqualTo(2);
        // 第 10 步：再一項小菜並以 PIN 取消 → 取消單
        addDraft(s, sideId, 1);
        submit(s, "b3", null);
        long third = detail(s).get("orders").get(2).get("items").get(0).get("id").asLong();
        assertThat(status(cancelItem(third, "客人不要了"))).isEqualTo(200);
        // 第 11、12 步：結帳付清 → 收據
        long c = startCheckout(s);
        payCash(c, "p1", 200);
        payCash(c, "p2", 500);

        worker.runOnce();
        assertThat(jobs()).containsExactly(
                "QR:RECEIPT:PRINTED",
                "KITCHEN:K1:PRINTED",
                "KITCHEN:K2:PRINTED",
                "KITCHEN:K2:PRINTED",
                "CANCEL:K2:PRINTED",
                "RECEIPT:RECEIPT:PRINTED");
        assertThat(printer.printed).extracting(p -> p.type()).contains(PrintJobType.QR, PrintJobType.KITCHEN,
                PrintJobType.CANCEL, PrintJobType.RECEIPT);

        // 假列印設為失敗 → 重印收據 → 第一次失敗、等待 5 秒後重試成功
        printer.failNext(1);
        MvcResult reprint = call(post("/api/pos/checkouts/" + c + "/reprint-receipt"));
        long jobId = body(reprint).get("id").asLong();
        worker.runOnce();
        assertThat(jdbc.queryForObject("SELECT status FROM print_job WHERE id = ?", String.class, jobId)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT attempts FROM print_job WHERE id = ?", Integer.class, jobId)).isEqualTo(1);
        clock.set(clock.instant().plusSeconds(5));
        worker.runOnce();
        assertThat(jdbc.queryForObject("SELECT status FROM print_job WHERE id = ?", String.class, jobId)).isEqualTo("PRINTED");
        assertThat(printer.printed.get(printer.printed.size() - 1).content()).isEqualTo(rawContent(jobId));
    }
}
