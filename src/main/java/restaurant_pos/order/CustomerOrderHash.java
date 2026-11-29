package restaurant_pos.order;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.Collectors;
import restaurant_pos.order.SelectionValidator.Selection;

/**
 * 顧客送單內容雜湊（純函式，S8 卡 8.2）。
 *
 * <p>每品項組成「菜單品項編號,數量,品項備註」，後接 {@code |} 與依編號排序的「選項編號:數量」（逗號連接）；
 * 品項之間以 {@code ;} 連接；最後加 {@code #} 與訂單備註；整串 SHA-256（64 字元小寫十六進位）；請求編號不納入。
 * 例：{@code 12,2,少辣|5:1,8:1;30,1,|#不要香菜}。備註由呼叫者先去頭尾空白。
 */
public final class CustomerOrderHash {

    private CustomerOrderHash() {
    }

    /** 雜湊用的一個品項（備註已清理）。 */
    public record HashItem(long menuItemId, int quantity, String note, List<Selection> modifiers) {
    }

    /** 雜湊前的原文（測試與除錯用）。 */
    public static String canonical(List<HashItem> items, String orderNote) {
        String body = items.stream().map(CustomerOrderHash::itemText).collect(Collectors.joining(";"));
        return body + "#" + (orderNote == null ? "" : orderNote);
    }

    public static String sha256(List<HashItem> items, String orderNote) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical(items, orderNote).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String itemText(HashItem item) {
        String mods = item.modifiers().stream()
                .sorted(Comparator.comparing(Selection::modifierId))
                .map(s -> s.modifierId() + ":" + s.quantity())
                .collect(Collectors.joining(","));
        return item.menuItemId() + "," + item.quantity() + "," + (item.note() == null ? "" : item.note()) + "|" + mods;
    }
}
