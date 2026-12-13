package restaurant_pos.table;

import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 帳單號流水（§4.2、S4）：每營業日從 1 開始；遞增時鎖住該營業日的列（命中主鍵）；取消不回收。
 * 鎖順序：桌位 → 每日帳單號流水（§4.6），呼叫者必須已在交易中且先鎖了桌位。
 * 建立與遞增都在呼叫者的同一個交易、同一條連線裡完成（待決 #31）。
 */
@Service
public class DailySequenceService {

    private final DailySequenceRepository repository;

    public DailySequenceService(DailySequenceRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public int nextBillNo(LocalDate businessDate) {
        repository.increment(businessDate);
        return repository.lockedLastNo(businessDate);
    }
}
