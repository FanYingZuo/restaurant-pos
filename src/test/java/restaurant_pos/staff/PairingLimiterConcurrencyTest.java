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
import restaurant_pos.shared.setting.AppSettingService;
import restaurant_pos.shared.time.BusinessDayService;
import restaurant_pos.staff.device.DeviceRepository;
import restaurant_pos.staff.device.PairingService;
import restaurant_pos.support.MutableClock;

/**
 * 抓 bug 迴圈 #7（與 PinLimiterConcurrencyTest 同一個原因）：配對防暴力（01-PLAN §4.5 裝置第 6 條
 * 「配對錯誤以來源 IP 計算：10 分鐘內錯 10 次鎖 10 分鐘」）不能被「同時送出」繞過。
 * 資料庫以替身代替（不需要 Docker）：查詢會等到所有請求都到齊才回「找不到」，穩定重現「同時」。
 */
class PairingLimiterConcurrencyTest {

    private static final int REQUESTS = 14;
    private static final int MAX_FAILURES = 10;
    /** 文件範例用的 IP（RFC 5737）。 */
    private static final String CLIENT_IP = "192.0.2.10";

    private final DeviceRepository devices = mock(DeviceRepository.class);
    private final HmacHasher hasher = mock(HmacHasher.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-03-02T00:00:00Z"));
    private final AppSettingService settings = mock(AppSettingService.class);
    private final PairingService pairing = new PairingService(devices, hasher, new BusinessDayService(clock, settings),
            settings, mock(AuditService.class), clock);

    @Test
    void 同一IP同時送出多組錯誤配對碼_最多只檢查10組_其餘回嘗試次數過多() throws Exception {
        CountDownLatch arrived = new CountDownLatch(REQUESTS);
        when(hasher.pairingCode(any())).thenAnswer(inv -> "hash-of-" + inv.getArgument(0));
        when(devices.lockByPairingCodeHash(any())).thenAnswer(inv -> {
            arrived.countDown();
            arrived.await(2, TimeUnit.SECONDS); // 修正前所有請求都會到這裡；修正後只有 10 個，等滿 2 秒就回
            return Optional.empty();
        });

        ExecutorService pool = Executors.newFixedThreadPool(REQUESTS);
        List<String> results = new ArrayList<>();
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < REQUESTS; i++) {
                String code = String.format("FAKE%02d", i); // 明顯假值
                futures.add(pool.submit(() -> {
                    try {
                        pairing.pair(code, CLIENT_IP);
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

        assertThat(results.stream().filter("PAIRING_CODE_INVALID"::equals).count()).isLessThanOrEqualTo(MAX_FAILURES);
        assertThat(results.stream().filter("PAIRING_LOCKED"::equals).count())
                .isGreaterThanOrEqualTo(REQUESTS - MAX_FAILURES);
        verify(devices, atMost(MAX_FAILURES)).lockByPairingCodeHash(any());
    }
}
