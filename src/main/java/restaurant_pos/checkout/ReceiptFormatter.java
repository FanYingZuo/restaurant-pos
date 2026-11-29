package restaurant_pos.checkout;

import java.math.BigDecimal;
import java.util.List;

/**
 * 收據文字（純函式，S7 卡 7.9；S11 直接用來列印）。結帳時間由呼叫者先轉成台北時間字串傳入，本類別不依賴時鐘或時區。
 *
 * <p>格式：
 * <pre>
 * ================================
 * 餐廳
 * 桌號 A1　帳單 001
 * 結帳時間 2026-03-02 08:30
 * --------------------------------
 * 2 x 牛肉麵  @170  340
 *     加麵 x1 +20
 * 1 x 小菜  @60  60
 * --------------------------------
 * 小計  400
 * 服務費（10%）  40
 * 總計  440
 * --------------------------------
 * 現金  實收 200  入帳 200
 * 現金  實收 500  入帳 240
 * 找零  260
 * ================================
 * </pre>
 * 未完成（payments 為 null）時省略「結帳時間」與付款區塊。
 */
public final class ReceiptFormatter {

    private static final String DOUBLE_LINE = "================================";
    private static final String SINGLE_LINE = "--------------------------------";
    private static final String INDENT = "    ";

    private ReceiptFormatter() {
    }

    public record Modifier(String name, int quantity, long priceDelta) {
    }

    public record Line(String name, int quantity, long unitPrice, long lineTotal, List<Modifier> modifiers) {
    }

    public record Charge(String name, BigDecimal rate, long amount) {
    }

    public record PaymentRow(String methodName, long receivedAmount, long appliedAmount) {
    }

    /**
     * @param completedAtText 台北時間「yyyy-MM-dd HH:mm」；未完成為 null
     * @param payments        成功付款；未完成為 null（省略付款區塊）
     * @param change          找零；未完成為 null
     */
    public record Data(String storeName, String tableNo, String billNo, String completedAtText, List<Line> lines,
            long subtotal, List<Charge> charges, long total, List<PaymentRow> payments, Long change) {
    }

    /** 選項的顯示文字：「名稱 x數量」，加價大於 0 時接「 +加價」。收據 API 的 modifiers 欄位也用它。 */
    public static String modifierText(Modifier m) {
        String text = m.name() + " x" + m.quantity();
        return m.priceDelta() > 0 ? text + " +" + m.priceDelta() : text;
    }

    /** 費率顯示為百分比：0.1 → 10%、0.125 → 12.5%。 */
    public static String percent(BigDecimal rate) {
        return rate.multiply(BigDecimal.valueOf(100)).stripTrailingZeros().toPlainString() + "%";
    }

    public static String text(Data d) {
        StringBuilder sb = new StringBuilder();
        sb.append(DOUBLE_LINE).append('\n');
        sb.append(d.storeName()).append('\n');
        sb.append("桌號 ").append(d.tableNo()).append("　帳單 ").append(d.billNo()).append('\n');
        if (d.completedAtText() != null) {
            sb.append("結帳時間 ").append(d.completedAtText()).append('\n');
        }
        sb.append(SINGLE_LINE).append('\n');
        for (Line line : d.lines()) {
            sb.append(line.quantity()).append(" x ").append(line.name()).append("  @").append(line.unitPrice())
                    .append("  ").append(line.lineTotal()).append('\n');
            for (Modifier m : line.modifiers()) {
                sb.append(INDENT).append(modifierText(m)).append('\n');
            }
        }
        sb.append(SINGLE_LINE).append('\n');
        sb.append("小計  ").append(d.subtotal()).append('\n');
        for (Charge c : d.charges()) {
            sb.append(c.name()).append("（").append(percent(c.rate())).append("）  ").append(c.amount()).append('\n');
        }
        sb.append("總計  ").append(d.total()).append('\n');
        if (d.payments() != null) {
            sb.append(SINGLE_LINE).append('\n');
            for (PaymentRow p : d.payments()) {
                sb.append(p.methodName()).append("  實收 ").append(p.receivedAmount()).append("  入帳 ")
                        .append(p.appliedAmount()).append('\n');
            }
            sb.append("找零  ").append(d.change() == null ? 0 : d.change()).append('\n');
        }
        sb.append(DOUBLE_LINE).append('\n');
        return sb.toString();
    }
}
