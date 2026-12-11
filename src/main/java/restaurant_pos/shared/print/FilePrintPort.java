package restaurant_pos.shared.print;

import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;

/**
 * PrintPort 檔案實作（S11 卡 11.5）：寫入 {@code logs/print.log}（logback 記錄器 {@code restaurant_pos.print.file}，
 * 依日與 50 MB 輪替，每筆由版面附時間）。每筆附類型與目標；顧客 token 一律遮蔽為 {@code #t=****}。
 */
@Component
public class FilePrintPort implements PrintPort {

    static final String LOGGER_NAME = "restaurant_pos.print.file";
    private static final Logger PRINT_LOG = LoggerFactory.getLogger(LOGGER_NAME);
    private static final Pattern TOKEN = Pattern.compile("#t=[^\\s]*");

    @Override
    public void print(PrintJobType type, String target, String content) {
        PRINT_LOG.info("[{}] {}\n{}", type, target, mask(content));
    }

    /** 把 QR 網址片段中的 token 遮蔽為 {@code #t=****}（03-BOUNDARIES §3.2 第 6 點）。 */
    public static String mask(String text) {
        return text == null ? null : TOKEN.matcher(text).replaceAll("#t=****");
    }
}
