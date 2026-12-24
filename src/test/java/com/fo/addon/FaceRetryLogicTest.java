package com.fo.addon;

import com.fo.addon.vault.FaceRetryLogic;
import com.fo.addon.vault.FaceRetryLogic.Decision;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 盾构机一面施工结束后「等待同步 → 自动重试 → 暂停」的判定测试。 */
public class FaceRetryLogicTest {

    @Test
    void completeWinsImmediately() {
        assertEquals(Decision.COMPLETE, FaceRetryLogic.decide(true, 0, 0, 3));
        assertEquals(Decision.COMPLETE, FaceRetryLogic.decide(true, 100, 10, 0));
    }

    @Test
    void waitsForSettleTicksBeforeJudging() {
        assertEquals(Decision.WAIT, FaceRetryLogic.decide(false, 0, 0, 3));
        assertEquals(Decision.WAIT, FaceRetryLogic.decide(false, 9, 0, 3));
        assertEquals(Decision.RETRY, FaceRetryLogic.decide(false, 10, 0, 3));
    }

    @Test
    void retriesUntilMaxThenPauses() {
        assertEquals(Decision.RETRY, FaceRetryLogic.decide(false, 10, 0, 3));
        assertEquals(Decision.RETRY, FaceRetryLogic.decide(false, 10, 2, 3));
        assertEquals(Decision.PAUSE, FaceRetryLogic.decide(false, 10, 3, 3));
        assertEquals(Decision.PAUSE, FaceRetryLogic.decide(false, 10, 4, 3));
    }

    @Test
    void zeroRetriesPausesAfterSettle() {
        assertEquals(Decision.WAIT, FaceRetryLogic.decide(false, 0, 0, 0));
        assertEquals(Decision.PAUSE, FaceRetryLogic.decide(false, 10, 0, 0));
    }

    @Test
    void builderPauseRetryGate() {
        assertTrue(FaceRetryLogic.shouldRetry(0, 3));
        assertTrue(FaceRetryLogic.shouldRetry(2, 3));
        assertFalse(FaceRetryLogic.shouldRetry(3, 3));
        assertFalse(FaceRetryLogic.shouldRetry(0, 0));
        assertFalse(FaceRetryLogic.shouldRetry(0, -1));
    }
}
