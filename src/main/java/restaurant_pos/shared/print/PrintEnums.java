package restaurant_pos.shared.print;

/** 列印工作的列舉（合約 PrintJobType、PrintJobStatus、PrintJobSource）。 */
public final class PrintEnums {

    private PrintEnums() {
    }

    /** QR 單、廚房單、修改單、取消單、收據、換桌單（卡 16.7）。 */
    public enum PrintJobType {
        QR,
        KITCHEN,
        MODIFY,
        CANCEL,
        RECEIPT,
        MOVE
    }

    /** 待列印、已列印、失敗。 */
    public enum PrintJobStatus {
        PENDING,
        PRINTED,
        FAILED
    }

    /** 業務事件、手動重印。 */
    public enum PrintJobSource {
        EVENT,
        REPRINT
    }

    /** 收據印表機的目標代碼（廚房單的目標為站別 K1、K2）。 */
    public static final String RECEIPT_PRINTER = "RECEIPT";
}
