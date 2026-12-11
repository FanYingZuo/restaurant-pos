package restaurant_pos.shared.print;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import restaurant_pos.shared.setting.AppSettingService;
import restaurant_pos.shared.setting.Setting;
import restaurant_pos.shared.time.BusinessDayService;

/**
 * 列印工作者（S11 卡 11.4；系統唯一的背景執行）：取出「待列印且到了下次嘗試時間」的工作，依建立順序交給 PrintPort。
 * <ul>
 *   <li>成功 → 已列印。</li>
 *   <li>失敗 → 嘗試次數 +1、記錯誤摘要；第 1～4 次失敗後分別等待 5、15、30、60 秒；嘗試滿上限（預設 5 次）→ 失敗，不再自動重試。</li>
 *   <li>某一筆等待重試時不擋後面的工作。單一執行緒、單一實例；重啟後未完成的工作自動繼續（狀態都在資料庫）。</li>
 * </ul>
 * 排程由 {@link PrintWorkerScheduler} 依設定 print.poll.seconds 觸發；測試中停用排程、手動呼叫 {@link #runOnce()}。
 */
@Component
public class PrintWorker {

    private static final Logger log = LoggerFactory.getLogger(PrintWorker.class);
    static final long[] WAIT_SECONDS = {5, 15, 30, 60};

    private final PrintJobRepository jobs;
    private final PrintPort port;
    private final AppSettingService settings;
    private final BusinessDayService time;
    private final TransactionTemplate tx;

    public PrintWorker(PrintJobRepository jobs, PrintPort port, AppSettingService settings, BusinessDayService time,
            TransactionTemplate tx) {
        this.jobs = jobs;
        this.port = port;
        this.settings = settings;
        this.time = time;
        this.tx = tx;
    }

    /** 處理一輪；回傳這一輪處理的工作數。 */
    public synchronized int runOnce() {
        List<PrintJob> due = jobs.findDue(time.now());
        for (PrintJob job : due) {
            process(job);
        }
        return due.size();
    }

    private void process(PrintJob job) {
        String error = null;
        try {
            port.print(job.getType(), job.getTarget(), job.getContent());
        } catch (Exception e) {
            error = summary(e);
        }
        String failure = error;
        tx.executeWithoutResult(status -> {
            PrintJob fresh = jobs.findById(job.getId()).orElseThrow();
            Instant now = time.now();
            if (failure == null) {
                fresh.markPrinted(now);
            } else {
                int attemptsAfter = fresh.getAttempts() + 1;
                int max = settings.getPositiveInt(Setting.PRINT_RETRY_MAX);
                Instant next = attemptsAfter >= max ? null : now.plus(Duration.ofSeconds(waitAfter(attemptsAfter)));
                fresh.markAttemptFailed(failure, next);
                log.warn("列印失敗：工作 {}，第 {} 次", fresh.getId(), attemptsAfter);
            }
            jobs.saveAndFlush(fresh);
        });
    }

    /** 第 n 次失敗後的等待秒數（n 從 1 起）；超出表格用最後一個值。 */
    static long waitAfter(int failedAttempts) {
        return WAIT_SECONDS[Math.min(failedAttempts, WAIT_SECONDS.length) - 1];
    }

    /** 錯誤摘要：例外類別與訊息（遮蔽 token、最多 255 字）。 */
    static String summary(Exception e) {
        String message = e.getMessage() == null ? "" : ": " + FilePrintPort.mask(e.getMessage());
        String text = e.getClass().getSimpleName() + message;
        return text.length() <= 255 ? text : text.substring(0, 255);
    }
}
