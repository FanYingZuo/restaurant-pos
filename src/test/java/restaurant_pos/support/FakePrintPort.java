package restaurant_pos.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;
import restaurant_pos.shared.print.PrintPort;

/**
 * 測試專用記憶體假列印（01-PLAN S11「測試」）：記錄每次成功列印，可設定「前 N 次失敗」。只存在於 src/test。
 * 內容可能含顧客 token：測試只能對內容做布林判斷或先遮蔽再比對，不可把原文放進斷言訊息。
 */
@Component
@Primary
public class FakePrintPort implements PrintPort {

    public record Printed(PrintJobType type, String target, String content) {
        @Override
        public String toString() {
            return "Printed[" + type + ", " + target + "]";
        }
    }

    public final List<Printed> printed = new CopyOnWriteArrayList<>();
    private volatile int failRemaining;
    public volatile int calls;

    /** 接下來 n 次呼叫失敗。 */
    public void failNext(int n) {
        this.failRemaining = n;
    }

    @Override
    public void print(PrintJobType type, String target, String content) throws Exception {
        calls++;
        if (failRemaining > 0) {
            failRemaining--;
            throw new java.io.IOException("印表機離線");
        }
        printed.add(new Printed(type, target, content));
    }

    public void reset() {
        printed.clear();
        failRemaining = 0;
        calls = 0;
    }
}
