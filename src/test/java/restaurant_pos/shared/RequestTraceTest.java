package restaurant_pos.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.core.AppenderBase;
import ch.qos.logback.core.OutputStreamAppender;
import jakarta.servlet.FilterChain;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import restaurant_pos.shared.security.DeviceType;
import restaurant_pos.shared.trace.RequestIdFilter;
import restaurant_pos.support.AbstractIntegrationTest;

/** 卡 12.0：追蹤編號 X-Request-Id 與每請求一行摘要日誌（01-PLAN §4.4）。 */
class RequestTraceTest extends AbstractIntegrationTest {

    private static final String HEADER = "X-Request-Id";
    private static final String VALID = "[A-Za-z0-9_-]{1,64}";

    private final List<ILoggingEvent> events = new CopyOnWriteArrayList<>();

    private final AppenderBase<ILoggingEvent> capture = new AppenderBase<>() {
        @Override
        protected void append(ILoggingEvent event) {
            event.prepareForDeferredProcessing(); // MDC 在寫日誌當下固定
            events.add(event);
        }
    };

    private static Logger root() {
        return (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    }

    @BeforeEach
    void startCapture() {
        capture.setContext(root().getLoggerContext());
        capture.start();
        root().addAppender(capture);
    }

    @AfterEach
    void stopCapture() {
        root().detachAppender(capture);
        capture.stop();
    }

    private MvcResult run(MockHttpServletRequestBuilder request) throws Exception {
        events.clear();
        return mvc.perform(request).andReturn();
    }

    private static String idOf(MvcResult r) {
        return r.getResponse().getHeader(HEADER);
    }

    private List<ILoggingEvent> summaries() {
        return events.stream().filter(e -> e.getLoggerName().equals(RequestIdFilter.class.getName())).toList();
    }

    private ILoggingEvent summary() {
        assertThat(summaries()).hasSize(1);
        return summaries().get(0);
    }

    private static String mdcId(ILoggingEvent e) {
        return e.getMDCPropertyMap().get("requestId");
    }

    private String allLogText() {
        StringBuilder all = new StringBuilder();
        for (ILoggingEvent e : events) {
            all.append(e.getFormattedMessage()).append(' ').append(e.getMDCPropertyMap()).append('\n');
        }
        return all.toString();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "abc-123_XYZ", "0123456789012345678901234567890123456789012345678901234567890123"})
    void T1_合法編號沿用(String id) throws Exception {
        MvcResult r = run(get("/api/test/errors/param").param("n", "1").header(HEADER, id));
        assertThat(idOf(r)).isEqualTo(id);
        assertThat(mdcId(summary())).isEqualTo(id);
    }

    @Test
    void T2_沒傳編號時後端產生且每次不同() throws Exception {
        MvcResult first = run(get("/api/test/errors/param").param("n", "1"));
        assertThat(idOf(first)).matches(VALID);
        assertThat(mdcId(summary())).isEqualTo(idOf(first));
        MvcResult second = run(get("/api/test/errors/param").param("n", "1"));
        assertThat(idOf(second)).matches(VALID).isNotEqualTo(idOf(first));
        assertThat(mdcId(summary())).isEqualTo(idOf(second));
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "01234567890123456789012345678901234567890123456789012345678901234",
            "中文編號", "bad value", "bad\r\nFORGED-LINE", "bad;value"})
    void T3_不合法的值換新且原值不進日誌(String bad) throws Exception {
        MvcResult r = run(get("/api/test/errors/param").param("n", "1").header(HEADER, bad));
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(idOf(r)).matches(VALID).isNotEqualTo(bad);
        assertThat(mdcId(summary())).isEqualTo(idOf(r));
        if (!bad.isBlank()) {
            assertThat(allLogText()).doesNotContain(bad);
        }
    }

    private void assertTraced(MvcResult r, int status, String code) {
        assertThat(r.getResponse().getStatus()).isEqualTo(status);
        assertThat(idOf(r)).isEqualTo("trace-t4");
        ILoggingEvent line = summary();
        assertThat(mdcId(line)).isEqualTo("trace-t4");
        assertThat(line.getFormattedMessage()).contains(" " + status + " " + code + " ");
    }

    @Test
    void T4_提早拒絕的請求也可追蹤() throws Exception {
        TestDevice kds = registerDevice(DeviceType.KDS);
        assertTraced(run(get("/api/pos/test-ping").header(HEADER, "trace-t4")), 401, "DEVICE_TOKEN_INVALID");
        assertTraced(run(get("/api/pos/test-ping").header(HEADER, "trace-t4").header("X-Device-Token", kds.token())),
                403, "DEVICE_TYPE_FORBIDDEN");
        assertTraced(run(get("/api/test/errors/no-such-path").header(HEADER, "trace-t4")), 404, "NOT_FOUND");
        assertTraced(run(get(URI.create("/api/test/errors/a;b=1")).header(HEADER, "trace-t4")),
                400, "VALIDATION_ERROR");
    }

    @Test
    void T5_業務與格式錯誤的日誌同一編號且回應內容不變() throws Exception {
        for (String[] c : new String[][] {
                {"/api/test/errors/api?code=TABLE_OCCUPIED", "409", "TABLE_OCCUPIED", "業務錯誤"},
                {"/api/test/errors/param?n=abc", "400", "VALIDATION_ERROR", "請求格式錯誤"}}) {
            MvcResult r = run(get(URI.create(c[0])).header(HEADER, "trace-t5"));
            assertThat(r.getResponse().getStatus()).isEqualTo(Integer.parseInt(c[1]));
            ILoggingEvent error = events.stream().filter(e -> e.getFormattedMessage().startsWith(c[3]))
                    .findFirst().orElseThrow();
            assertThat(mdcId(error)).isEqualTo("trace-t5");
            assertThat(mdcId(summary())).isEqualTo("trace-t5");
            assertThat(summary().getFormattedMessage()).contains(" " + c[1] + " " + c[2] + " ");
            List<String> fields = new ArrayList<>();
            json.readTree(r.getResponse().getContentAsString()).fieldNames().forEachRemaining(fields::add);
            assertThat(fields).containsExactly("code", "message", "timestamp");
        }
    }

    @Test
    void T6_成功請求剛好一行摘要() throws Exception {
        TestDevice pos = registerDevice(DeviceType.POS);
        MvcResult r = run(get("/api/pos/test-ping").header("X-Device-Token", pos.token()));
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(summary().getLevel()).isEqualTo(Level.INFO);
        assertThat(summary().getFormattedMessage())
                .matches("GET /api/pos/test-ping 200 - \\d+ms device=" + pos.id());
    }

    @Test
    void T6_沒有裝置時裝置欄為橫線() throws Exception {
        run(get("/api/test/errors/param").param("n", "1"));
        assertThat(summary().getFormattedMessage()).matches("GET /api/test/errors/param 200 - \\d+ms device=-");
    }

    @Test
    void T7_未預期錯誤的堆疊日誌與摘要同一編號() throws Exception {
        MvcResult r = run(get("/api/test/errors/runtime").header(HEADER, "trace-t7"));
        assertThat(r.getResponse().getStatus()).isEqualTo(500);
        ILoggingEvent stack = events.stream().filter(e -> e.getThrowableProxy() != null).findFirst().orElseThrow();
        assertThat(mdcId(stack)).isEqualTo("trace-t7");
        assertThat(mdcId(summary())).isEqualTo("trace-t7");
        assertThat(summary().getFormattedMessage()).contains(" 500 INTERNAL_ERROR ");
    }

    @Test
    void T8_例外越過錯誤處理時記500摘要並照常往外丟() {
        events.clear();
        RuntimeException boom = new IllegalStateException("boom");
        FilterChain chain = (request, response) -> {
            throw boom;
        };
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/pos/anything");
        assertThatThrownBy(() -> new RequestIdFilter().doFilter(request, new MockHttpServletResponse(), chain))
                .isSameAs(boom);
        assertThat(summary().getFormattedMessage()).matches("GET /api/pos/anything 500 - \\d+ms device=-");
        assertThat(mdcId(summary())).matches(VALID);
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void T9_摘要與日誌不含查詢字串標頭與內容() throws Exception {
        run(post("/api/test/errors/body?secret=fake-query-value")
                .header("X-Device-Token", "test-token-fake-device")
                .header("X-Session-Token", "test-token-fake-session")
                .header("X-Unlock-Token", "test-token-fake-unlock")
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"fake-body-value\"}"));
        assertThat(summary().getFormattedMessage()).matches("POST /api/test/errors/body 200 - \\d+ms device=-");
        assertThat(allLogText()).doesNotContain("fake-query-value").doesNotContain("test-token-fake")
                .doesNotContain("fake-body-value");
    }

    @Test
    void T10_請求結束後不殘留編號與錯誤碼() throws Exception {
        for (String path : List.of("/api/test/errors/param?n=1", "/api/test/errors/runtime", "/api/pos/test-ping")) {
            run(get(URI.create(path)));
            events.clear();
            LoggerFactory.getLogger(getClass()).info("請求之後的日誌");
            assertThat(events).hasSize(1);
            assertThat(events.get(0).getMDCPropertyMap()).doesNotContainKeys("requestId", "errorCode");
        }
        MvcResult ok = run(get("/api/test/errors/param").param("n", "1"));
        assertThat(ok.getResponse().getStatus()).isEqualTo(200);
        assertThat(summary().getFormattedMessage()).contains(" 200 - ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/not-api", "/apix/thing"})
    void T11_非API路徑不處理(String path) throws Exception {
        MvcResult r = run(get(path).header(HEADER, "trace-t11"));
        assertThat(idOf(r)).isNull();
        assertThat(summaries()).isEmpty();
        assertThat(MDC.get("requestId")).isNull();
        assertThat(MDC.get("errorCode")).isNull();
    }

    private static PatternLayoutEncoder encoderOf(Logger logger, String appender) {
        OutputStreamAppender<ILoggingEvent> a = (OutputStreamAppender<ILoggingEvent>) logger.getAppender(appender);
        return (PatternLayoutEncoder) a.getEncoder();
    }

    private static String format(PatternLayoutEncoder encoder) {
        LoggingEvent event = new LoggingEvent("fqcn", root(), Level.INFO, "格式測試", null, null);
        event.prepareForDeferredProcessing();
        return encoder.getLayout().doLayout(event);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONSOLE", "POS_FILE"})
    void T12_主控台與pos日誌有追蹤編號欄位(String appender) {
        assertThat(format(encoderOf(root(), appender))).contains(" [-] ");
        MDC.put("requestId", "trace-t12");
        try {
            assertThat(format(encoderOf(root(), appender))).contains(" [trace-t12] ");
        } finally {
            MDC.remove("requestId");
        }
    }

    @Test
    void T12_print日誌格式不變() {
        Logger print = ((LoggerContext) LoggerFactory.getILoggerFactory()).getLogger("restaurant_pos.print.file");
        assertThat(encoderOf(print, "PRINT_FILE").getPattern())
                .isEqualTo("%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX,UTC} %msg%n");
    }
}
