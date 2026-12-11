package restaurant_pos.shared.print;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import restaurant_pos.shared.print.PrintEnums.PrintJobSource;
import restaurant_pos.shared.print.PrintEnums.PrintJobStatus;
import restaurant_pos.shared.print.PrintEnums.PrintJobType;

/**
 * 列印工作（print_job，outbox）。內容在建立時固定，重印內容完全相同。
 * 內容可能含 QR 網址的顧客 token（機密）：不提供輸出內容的 toString，也不放進任何 DTO。
 */
@Entity
@Table(name = "print_job")
public class PrintJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "job_type", nullable = false, length = 16)
    private PrintJobType type;

    @Column(nullable = false, length = 16)
    private String target;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PrintJobStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 255)
    private String lastError;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PrintJobSource source;

    @Column(name = "related_id")
    private Long relatedId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "printed_at")
    private Instant printedAt;

    protected PrintJob() {
    }

    public PrintJob(PrintJobType type, String target, String content, PrintJobSource source, Long relatedId,
            Instant now) {
        this.type = type;
        this.target = target;
        this.content = content;
        this.status = PrintJobStatus.PENDING;
        this.attempts = 0;
        this.nextAttemptAt = now;
        this.source = source;
        this.relatedId = relatedId;
        this.createdAt = now;
    }

    public Long getId() {
        return id;
    }

    public PrintJobType getType() {
        return type;
    }

    public String getTarget() {
        return target;
    }

    /** 完整內容（機密，可能含 token）：只給列印工作者與重印使用。 */
    String getContent() {
        return content;
    }

    public PrintJobStatus getStatus() {
        return status;
    }

    public int getAttempts() {
        return attempts;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public PrintJobSource getSource() {
        return source;
    }

    public Long getRelatedId() {
        return relatedId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPrintedAt() {
        return printedAt;
    }

    public void markPrinted(Instant now) {
        this.status = PrintJobStatus.PRINTED;
        this.printedAt = now;
        this.nextAttemptAt = null;
    }

    /** 一次失敗：嘗試次數 +1、記錯誤摘要；下次時間為 null 表示不再自動重試（失敗）。 */
    public void markAttemptFailed(String errorSummary, Instant nextAttempt) {
        this.attempts++;
        this.lastError = errorSummary;
        if (nextAttempt == null) {
            this.status = PrintJobStatus.FAILED;
            this.nextAttemptAt = null;
        } else {
            this.nextAttemptAt = nextAttempt;
        }
    }

    @Override
    public String toString() {
        return "PrintJob[id=" + id + ", type=" + type + ", status=" + status + "]";
    }
}
