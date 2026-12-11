package restaurant_pos.shared.print;

import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import restaurant_pos.shared.setting.AppSettingService;
import restaurant_pos.shared.setting.Setting;

/**
 * 依設定 print.poll.seconds（預設 2 秒）定期觸發列印工作者；每次執行完才排下一次（單一執行緒、不重疊）。
 * 測試以 {@code restaurantpos.print.worker.enabled=false} 停用，改為手動觸發。
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "restaurantpos.print.worker.enabled", havingValue = "true", matchIfMissing = true)
public class PrintWorkerScheduler implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(PrintWorkerScheduler.class);

    private final PrintWorker worker;
    private final AppSettingService settings;

    public PrintWorkerScheduler(PrintWorker worker, AppSettingService settings) {
        this.worker = worker;
        this.settings = settings;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addTriggerTask(() -> {
            try {
                worker.runOnce();
            } catch (RuntimeException e) {
                log.error("列印工作者執行失敗：{}", e.getClass().getSimpleName());
            }
        }, context -> {
            Instant last = context.lastCompletion();
            Duration poll = Duration.ofSeconds(settings.getPositiveInt(Setting.PRINT_POLL_SECONDS));
            return (last == null ? Instant.now() : last).plus(poll);
        });
    }
}
