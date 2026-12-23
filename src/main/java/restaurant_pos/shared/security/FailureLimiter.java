package restaurant_pos.shared.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 記憶體內的失敗次數限制（防暴力，§4.5）：視窗期間內失敗達上限就鎖定一段時間；
 * 鎖定期間**任何**嘗試（含正確的）都視為被鎖。成功不清除失敗計數。重啟後歸零（已接受的限制 1）。
 *
 * <p>達到上限的那一次失敗本身仍回報一般錯誤，之後的嘗試才回報「被鎖」。
 *
 * <p>用法：{@link #tryBegin} 先佔名額再檢查，檢查完呼叫 {@link #finish}。「已記的失敗＋進行中的嘗試」達上限就視為被鎖，
 * 所以同時送出的嘗試在視窗內最多也只會檢查上限次數（抓 bug 迴圈 #7：原本先問「鎖了沒」、檢查完才記失敗，同時送出就能多猜）。
 */
public class FailureLimiter {

    private final int maxFailures;
    private final Duration window;
    private final Duration lockDuration;
    private final Clock clock;
    private final Map<String, State> states = new ConcurrentHashMap<>();

    public FailureLimiter(int maxFailures, Duration window, Duration lockDuration, Clock clock) {
        this.maxFailures = maxFailures;
        this.window = window;
        this.lockDuration = lockDuration;
        this.clock = clock;
    }

    private static final class State {
        final Deque<Instant> failures = new ArrayDeque<>();
        Instant lockedUntil;
        /** 已開始（tryBegin）、還沒結束（finish）的嘗試數。 */
        int inFlight;
    }

    /**
     * 開始一次嘗試：鎖定中，或「視窗內已記的失敗＋進行中的嘗試」已達上限 → 回 false（呼叫者當作被鎖）；
     * 否則佔一個名額並回 true，呼叫者檢查完之後必須呼叫 {@link #finish}。
     */
    public boolean tryBegin(String key) {
        State state = states.computeIfAbsent(key, k -> new State());
        synchronized (state) {
            Instant now = clock.instant();
            if (state.lockedUntil != null) {
                if (state.lockedUntil.isAfter(now)) {
                    return false;
                }
                state.lockedUntil = null; // 鎖定已過期：清空狀態
                state.failures.clear();
            }
            dropExpired(state, now);
            if (state.failures.size() + state.inFlight >= maxFailures) {
                return false;
            }
            state.inFlight++;
            return true;
        }
    }

    /** 結束 {@link #tryBegin} 開始的嘗試：釋放名額；失敗時記一次失敗，回傳是否因此進入鎖定。成功不清除失敗計數。 */
    public boolean finish(String key, boolean failed) {
        State state = states.computeIfAbsent(key, k -> new State());
        synchronized (state) {
            if (state.inFlight > 0) {
                state.inFlight--;
            }
            return failed && recordFailure(state, clock.instant());
        }
    }

    /** 記錄一次失敗；回傳是否因此進入鎖定。 */
    private boolean recordFailure(State state, Instant now) {
        dropExpired(state, now);
        state.failures.addLast(now);
        if (state.failures.size() >= maxFailures) {
            state.lockedUntil = now.plus(lockDuration);
            state.failures.clear();
            return true;
        }
        return false;
    }

    /** 丟掉視窗以外的失敗紀錄。 */
    private void dropExpired(State state, Instant now) {
        Instant cutoff = now.minus(window);
        while (!state.failures.isEmpty() && state.failures.peekFirst().isBefore(cutoff)) {
            state.failures.pollFirst();
        }
    }

    /** 清除全部狀態（模擬重啟與測試用）。 */
    public void clear() {
        states.clear();
    }
}
