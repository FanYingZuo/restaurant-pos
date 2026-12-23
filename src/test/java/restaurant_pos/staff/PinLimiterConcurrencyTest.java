package restaurant_pos.staff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import restaurant_pos.shared.audit.AuditService;
import restaurant_pos.shared.error.ApiException;
import restaurant_pos.shared.security.HmacHasher;
import restaurant_pos.staff.employee.EmployeeRepository;
import restaurant_pos.staff.employee.PinService;
import restaurant_pos.support.MutableClock;

/**
 * 抓 bug 迴圈 #7：PIN 防暴力（01-PLAN §4.5「同裝置 5 分鐘內錯 5 次 → 該裝置鎖 5 分鐘」）不能被「同時送出」繞過。
 * 原本先問「鎖了沒」、查完資料庫才記失敗，同時送出的請求都會通過檢查，一次能猜遠多於 5 組 PIN。
 * 資料庫以替身代替（不需要 Docker）：查詢會等到所有請求都到齊才回「找不到」，穩定重現「同時」。
 */
class PinLimiterConcurrencyTest {

    private static final int REQUESTS = 12;
    private static final int MAX_FAILURES = 5;

    private final EmployeeRepository employees = mock(EmployeeRepository.class);
    private final HmacHasher hasher = mock(HmacHasher.class);
    private final PinService pins = new PinService(employees, hasher, mock(AuditService.class),
            new MutableClock(Instant.parse("2026-03-02T00:00:00Z")));

    @Test
    void 同時送出多組錯誤PIN_最多只檢查5組_其餘回嘗試次數過多() throws Exception {
        CountDownLatch arrived = new CountDownLatch(REQUESTS);
        when(hasher.pin(any())).thenAnswer(inv -> "hash-of-" + inv.getArgument(0));
        when(employees.findActiveByPinHash(any())).thenAnswer(inv -> {
            arrived.countDown();
            arrived.await(2, TimeUnit.SECONDS); // 修正前所有請求都會到這裡；修正後只有 5 個，等滿 2 秒就回
            return Optional.empty();
        });

        ExecutorService pool = Executors.newFixedThreadPool(REQUESTS);
        List<String> results = new ArrayList<>();
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                String pin = String.format("%04d", 1000 + i); // 明顯假值
                futures.add(pool.submit(() -> {
                    try {
                        pins.verify(pin);
                        return "OK";
                    } catch (ApiException e) {
                        return e.code().name();
                    }
                }));
            }
            for (Future<String> f : futures) {
                results.add(f.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(results.stream().filter("INVALID_PIN"::equals).count()).isLessThanOrEqualTo(MAX_FAILURES);
        assertThat(results.stream().filter("PIN_LOCKED"::equals).count()).isGreaterThanOrEqualTo(REQUESTS - MAX_FAILURES);
        verify(employees, atMost(MAX_FAILURES)).findActiveByPinHash(any());
    }
}
