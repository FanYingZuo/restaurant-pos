package restaurant_pos.support;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 併發測試工具（抓 bug 迴圈）：另一個交易先寫入、暫不提交，這時執行要測的呼叫，過一會兒才讓那個交易提交。
 *
 * <p>用來穩定重現「先查再寫」的競爭：沒上鎖的程式看不到還沒提交的資料、也不會等，會用舊資料做完；
 * 有上鎖的程式會等到那個交易提交，讀到最新資料。修正後的結果與時間長短無關；修正前要在等待時間內做完才看得出錯。
 */
public final class HeldWrite {

    /** 另一個交易保持不提交的時間：讓「沒上鎖」的路徑在這段時間內跑完。 */
    private static final long HOLD_MILLIS = 1000;

    private HeldWrite() {
    }

    /** 在另一個交易裡執行 {@code write} 並暫不提交，期間執行 {@code call}；回傳 {@code call} 的結果。 */
    public static <T> T whileUncommitted(TransactionTemplate tx, Runnable write, Callable<T> call) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch written = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Future<?> other = pool.submit(() -> tx.executeWithoutResult(status -> {
                write.run();
                written.countDown();
                await(release);
            }));
            if (!written.await(10, TimeUnit.SECONDS)) {
                other.get(1, TimeUnit.SECONDS); // 寫入失敗時把原因丟出來
                throw new IllegalStateException("另一個交易沒有完成寫入");
            }
            Future<T> result = pool.submit(call);
            Thread.sleep(HOLD_MILLIS);
            release.countDown();
            other.get(30, TimeUnit.SECONDS);
            return result.get(60, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
