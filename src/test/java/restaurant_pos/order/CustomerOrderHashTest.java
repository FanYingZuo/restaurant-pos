package restaurant_pos.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import restaurant_pos.order.CustomerOrderHash.HashItem;
import restaurant_pos.order.SelectionValidator.Selection;

/** 卡 8.2：顧客送單內容雜湊純函式（01-PLAN S8「內容雜湊」）。 */
class CustomerOrderHashTest {

    private static final List<HashItem> EXAMPLE = List.of(
            new HashItem(12, 2, "少辣", List.of(new Selection(8L, 1), new Selection(5L, 1))),
            new HashItem(30, 1, "", List.of()));

    @Test
    void 原文與規格範例相符_選項依編號排序() {
        assertThat(CustomerOrderHash.canonical(EXAMPLE, "不要香菜")).isEqualTo("12,2,少辣|5:1,8:1;30,1,|#不要香菜");
    }

    @Test
    void 雜湊為原文的SHA256十六進位() throws Exception {
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest("12,2,少辣|5:1,8:1;30,1,|#不要香菜".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(CustomerOrderHash.sha256(EXAMPLE, "不要香菜"))
                .isEqualTo(java.util.HexFormat.of().formatHex(digest)).hasSize(64);
    }

    @Test
    void 沒有訂單備註_結尾只有井號() {
        assertThat(CustomerOrderHash.canonical(List.of(new HashItem(1, 1, "", List.of())), ""))
                .isEqualTo("1,1,|#");
    }

    @Test
    void 內容不同雜湊不同_品項順序也算內容() {
        String a = CustomerOrderHash.sha256(EXAMPLE, "不要香菜");
        assertThat(CustomerOrderHash.sha256(EXAMPLE, "要香菜")).isNotEqualTo(a);
        assertThat(CustomerOrderHash.sha256(List.of(EXAMPLE.get(1), EXAMPLE.get(0)), "不要香菜")).isNotEqualTo(a);
    }
}
