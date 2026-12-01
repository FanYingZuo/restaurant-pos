package restaurant_pos.shared.trace;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;
import restaurant_pos.shared.error.ErrorCode;
import restaurant_pos.shared.security.DeviceContext;
import restaurant_pos.shared.security.DevicePrincipal;

/**
 * 追蹤編號（01-PLAN §4.4）：每個 /api 請求取得或產生 {@code X-Request-Id}，放進回應標頭與日誌環境（MDC），
 * 結束時記一行摘要。摘要只含方法、路徑（不含查詢字串）、狀態碼、錯誤碼、耗時、裝置編號，
 * 不記標頭與請求、回應內容。與冪等鍵 requestId、paymentKey 無關。
 * 本類別刻意不是 Spring Bean，由 RequestTraceConfig 註冊在安全過濾鏈之前。
 */
public class RequestIdFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Request-Id";
    private static final String MDC_REQUEST_ID = "requestId";
    private static final String MDC_ERROR_CODE = "errorCode";
    /** 只接受這個格式，避免用戶端藉換行等字元偽造日誌內容。 */
    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);

    /** 錯誤回應的產生者呼叫，讓摘要帶上錯誤碼；不在追蹤中的請求不記，避免殘留在執行緒上。 */
    public static void recordError(ErrorCode code) {
        if (MDC.get(MDC_REQUEST_ID) != null) {
            MDC.put(MDC_ERROR_CODE, code.name());
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !(path.equals("/api") || path.startsWith("/api/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long startedAt = System.nanoTime(); // 只量耗時，不是業務上的「現在」
        String incoming = request.getHeader(HEADER);
        String requestId = incoming != null && VALID.matcher(incoming).matches()
                ? incoming
                : UUID.randomUUID().toString().replace("-", "");
        MDC.put(MDC_REQUEST_ID, requestId);
        response.setHeader(HEADER, requestId);
        boolean completed = false;
        try {
            chain.doFilter(request, response);
            completed = true;
        } finally {
            try {
                String errorCode = MDC.get(MDC_ERROR_CODE);
                Object device = request.getAttribute(DeviceContext.ATTRIBUTE);
                log.info("{} {} {} {} {}ms device={}",
                        request.getMethod(),
                        request.getRequestURI(),
                        completed ? response.getStatus() : HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                        errorCode == null ? "-" : errorCode,
                        (System.nanoTime() - startedAt) / 1_000_000,
                        device instanceof DevicePrincipal principal ? principal.deviceId() : "-");
            } finally {
                MDC.remove(MDC_REQUEST_ID);
                MDC.remove(MDC_ERROR_CODE);
            }
        }
    }
}
