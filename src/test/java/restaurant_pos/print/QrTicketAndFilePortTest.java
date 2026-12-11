package restaurant_pos.print;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import restaurant_pos.shared.print.FilePrintPort;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;
import restaurant_pos.table.QrTicketFormatter;

/** 卡 11.2 QR 單內容純函式、卡 11.5 PrintPort 檔案實作（01-PLAN S11）。 */
class QrTicketAndFilePortTest {

    private static final String FAKE_URL = "https://pos.example/customer/order/7#t=test-token-xxxx";

    @Test
    void QR單_分隔線_桌號_帳單號_開桌時間_提示_最後一行為網址() {
        String text = QrTicketFormatter.format("A1", "001", "2026-03-02 08:05", FAKE_URL);
        assertThat(text).isEqualTo("""
                ================================
                桌號 A1
                帳單 001
                開桌時間 2026-03-02 08:05
                --------------------------------
                請掃描下方連結點餐
                https://pos.example/customer/order/7#t=test-token-xxxx
                """);
        String[] lines = text.split("\n");
        assertThat(lines[lines.length - 1]).startsWith("https://");
    }

    @Test
    void 遮蔽_token一律變成井號t等於四個星號() {
        assertThat(FilePrintPort.mask(FAKE_URL)).isEqualTo("https://pos.example/customer/order/7#t=****");
        assertThat(FilePrintPort.mask("第一行\n網址 x#t=abc_DEF-123\n下一行")).isEqualTo("第一行\n網址 x#t=****\n下一行");
        assertThat(FilePrintPort.mask("沒有網址")).isEqualTo("沒有網址");
        assertThat(FilePrintPort.mask(null)).isNull();
    }

    @Test
    void 檔案實作_寫入print_log記錄器_附類型與目標_token已遮蔽() {
        Logger logger = (Logger) LoggerFactory.getLogger("restaurant_pos.print.file");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            new FilePrintPort().print(PrintJobType.QR, "RECEIPT", QrTicketFormatter.format("A1", "001", "2026-03-02 08:05", FAKE_URL));
        } finally {
            logger.detachAppender(appender);
        }
        assertThat(appender.list).hasSize(1);
        String message = appender.list.get(0).getFormattedMessage();
        assertThat(message).startsWith("[QR] RECEIPT\n").contains("桌號 A1").contains("#t=****");
        assertThat(message.contains("test-token-xxxx")).as("print.log 不得含 token").isFalse();
        assertThat(logger.isAdditive()).as("print.log 記錄器不進 pos.log 與主控台").isFalse();
    }
}
