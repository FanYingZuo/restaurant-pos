package restaurant_pos.table;

/**
 * QR 單內容（純函式，S11 卡 11.2）：分隔線、桌號、帳單號、開桌時間（台北，到分鐘）、「請掃描下方連結點餐」、
 * 最後一行為網址。開桌時間由呼叫者先轉成台北時間「yyyy-MM-dd HH:mm」字串傳入。
 *
 * <pre>
 * ================================
 * 桌號 A1
 * 帳單 001
 * 開桌時間 2026-03-02 08:00
 * --------------------------------
 * 請掃描下方連結點餐
 * https://店家網址/customer/order/1#t=…
 * </pre>
 * 網址含顧客 token（機密）：內容只存進 print_job，寫 print.log 時由 PrintPort 遮蔽。
 */
public final class QrTicketFormatter {

    private static final String DOUBLE_LINE = "================================";
    private static final String SINGLE_LINE = "--------------------------------";

    private QrTicketFormatter() {
    }

    public static String format(String tableNo, String billNo, String openedAtText, String url) {
        return DOUBLE_LINE + '\n'
                + "桌號 " + tableNo + '\n'
                + "帳單 " + billNo + '\n'
                + "開桌時間 " + openedAtText + '\n'
                + SINGLE_LINE + '\n'
                + "請掃描下方連結點餐" + '\n'
                + url + '\n';
    }
}
