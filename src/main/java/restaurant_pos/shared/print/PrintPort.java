package restaurant_pos.shared.print;

import restaurant_pos.shared.print.PrintEnums.PrintJobType;

/**
 * 印表機介面（S11）。本規劃以寫入檔案模擬（{@link FilePrintPort}）；接真實印表機時新增實作即可。
 * 丟出任何例外都視為這次列印失敗，由列印工作者決定重試。
 */
public interface PrintPort {

    void print(PrintJobType type, String target, String content) throws Exception;
}
