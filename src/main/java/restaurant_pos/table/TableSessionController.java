package restaurant_pos.table;

import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import restaurant_pos.table.TableDtos.SessionSummary;

/** 用餐紀錄 API（合約 getSessionQr、updateGuestCount、setServiceCharge、listPendingRecheckout、moveSession）。 */
@RestController
@RequestMapping("/api/pos/sessions")
public class TableSessionController {

    public record GuestCountRequest(Integer guestCount) {
    }

    public record ServiceChargeRequest(Boolean enabled) {
    }

    public record MoveSessionRequest(Long tableId) {
    }

    private final TableSessionService sessions;

    public TableSessionController(TableSessionService sessions) {
        this.sessions = sessions;
    }

    @GetMapping("/pending-recheckout")
    public List<SessionSummary> pendingRecheckout() {
        return sessions.pendingRecheckout();
    }

    /** 需裝置憑證標頭，前端須以程式取得 blob 後顯示。圖片含顧客 token，不可被快取。 */
    @GetMapping(value = "/{sessionId}/qr", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qr(@PathVariable long sessionId) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff").body(sessions.qrImage(sessionId));
    }

    @PatchMapping("/{sessionId}/guest-count")
    public SessionSummary guestCount(@PathVariable long sessionId, @RequestBody GuestCountRequest request) {
        return sessions.updateGuestCount(sessionId, request.guestCount());
    }

    /** 換桌（卡 16.7）：換到另一張空桌，免 PIN。 */
    @PostMapping("/{sessionId}/move")
    public SessionSummary move(@PathVariable long sessionId, @RequestBody MoveSessionRequest request) {
        return sessions.move(sessionId, request.tableId());
    }

    @PutMapping("/{sessionId}/service-charge")
    public SessionSummary serviceCharge(@PathVariable long sessionId, @RequestBody ServiceChargeRequest request) {
        return sessions.setServiceCharge(sessionId, request.enabled());
    }
}
