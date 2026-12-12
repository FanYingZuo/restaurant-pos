package restaurant_pos.staff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import restaurant_pos.shared.security.DevicePrincipal;
import restaurant_pos.shared.security.DeviceType;
import restaurant_pos.shared.security.HmacHasher;
import restaurant_pos.shared.setting.AppSettingService;
import restaurant_pos.shared.time.BusinessDayService;
import restaurant_pos.staff.device.Device;
import restaurant_pos.staff.device.DeviceAuthService;
import restaurant_pos.staff.device.DeviceRepository;
import restaurant_pos.support.MutableClock;

/**
 * 裝置憑證驗證的單元測試（01-PLAN §4.5 裝置第 5、8 條）：最後使用時間以分鐘為單位更新、撤銷立即生效。
 * 同一分鐘內不再送 UPDATE（減少每個請求的 SQL 與裝置列的鎖）。
 * 資料庫以替身代替，不需要 Docker；實際 SQL 與資料庫內容由 DeviceFilterTest（整合測試）涵蓋。
 */
class DeviceAuthServiceTest {

    private static final String TOKEN = "test-device-token-unit";
    private static final String TOKEN_HASH = "test-hash-of-device-token";
    private static final long DEVICE_ID = 42L;
    private static final DevicePrincipal PRINCIPAL = new DevicePrincipal(DEVICE_ID, DeviceType.POS);

    private final DeviceRepository devices = mock(DeviceRepository.class);
    private final HmacHasher hasher = mock(HmacHasher.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-03-02T00:00:40Z"));
    private final DeviceAuthService service =
            new DeviceAuthService(devices, hasher, new BusinessDayService(clock, mock(AppSettingService.class)));

    @BeforeEach
    void stubHasher() {
        when(hasher.deviceCredential(TOKEN)).thenReturn(TOKEN_HASH);
    }

    /** 資料庫中有一台未撤銷、已配對的裝置，最後使用時間為指定值。 */
    private void storedDevice(Instant lastUsedAt) {
        Device device = new Device(DeviceType.POS, "測試裝置", Instant.parse("2026-03-01T00:00:00Z"));
        ReflectionTestUtils.setField(device, "id", DEVICE_ID);
        ReflectionTestUtils.setField(device, "lastUsedAt", lastUsedAt);
        when(devices.findActiveByCredentialHash(TOKEN_HASH)).thenReturn(Optional.of(device));
    }

    @Test
    void 第一次使用_最後使用時間寫入當下分鐘() {
        storedDevice(null);

        assertThat(service.authenticate(TOKEN)).contains(PRINCIPAL);
        verify(devices).touch(DEVICE_ID, Instant.parse("2026-03-02T00:00:00Z"));
    }

    @Test
    void 同一分鐘內再次驗證_不送UPDATE() {
        storedDevice(Instant.parse("2026-03-02T00:00:00Z")); // 這一分鐘已經記錄過
        clock.set(Instant.parse("2026-03-02T00:00:50Z"));

        assertThat(service.authenticate(TOKEN)).contains(PRINCIPAL);
        verify(devices, never()).touch(any(), any());
    }

    @Test
    void 跨到下一分鐘_更新為新的分鐘() {
        storedDevice(Instant.parse("2026-03-02T00:00:00Z"));
        clock.set(Instant.parse("2026-03-02T00:01:05Z"));

        assertThat(service.authenticate(TOKEN)).contains(PRINCIPAL);
        verify(devices, times(1)).touch(DEVICE_ID, Instant.parse("2026-03-02T00:01:00Z"));
    }

    @Test
    void 記錄的時間比現在晚_不往回寫() {
        storedDevice(Instant.parse("2026-03-02T00:05:00Z")); // 例如系統時鐘被往回調
        clock.set(Instant.parse("2026-03-02T00:01:05Z"));

        assertThat(service.authenticate(TOKEN)).contains(PRINCIPAL);
        verify(devices, never()).touch(any(), any());
    }

    @Test
    void 不存在或已撤銷_回空且不送UPDATE() {
        // 查詢只找未撤銷的裝置：不存在與已撤銷同樣查不到
        when(devices.findActiveByCredentialHash(TOKEN_HASH)).thenReturn(Optional.empty());

        assertThat(service.authenticate(TOKEN)).isEmpty();
        verify(devices, never()).touch(any(), any());
    }

    @Test
    void 撤銷立即生效_下一次驗證就失敗() {
        storedDevice(Instant.parse("2026-03-02T00:00:00Z"));
        assertThat(service.authenticate(TOKEN)).contains(PRINCIPAL);

        // 撤銷之後，查詢未撤銷裝置就找不到它
        when(devices.findActiveByCredentialHash(TOKEN_HASH)).thenReturn(Optional.empty());

        assertThat(service.authenticate(TOKEN)).isEmpty();
    }
}
