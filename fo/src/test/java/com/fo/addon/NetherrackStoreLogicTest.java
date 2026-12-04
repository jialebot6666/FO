package com.fo.addon;

import com.fo.addon.utils.NetherrackStoreLogic;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherrackStoreLogicTest {

    @Test
    void 没有下界岩不存() {
        assertFalse(NetherrackStoreLogic.shouldStore(0, 6, true, 0));
        assertFalse(NetherrackStoreLogic.shouldStore(0, 6, false, 0));
    }

    @Test
    void 点清空且有收获就存() {
        assertTrue(NetherrackStoreLogic.shouldStore(20, 6, true, 1));
        assertTrue(NetherrackStoreLogic.shouldStore(20, 6, true, 64));
    }

    @Test
    void 空格阈值边界() {
        assertTrue(NetherrackStoreLogic.shouldStore(6, 6, false, 64));
        assertTrue(NetherrackStoreLogic.shouldStore(0, 6, false, 64));
        assertFalse(NetherrackStoreLogic.shouldStore(7, 6, false, 64));
    }

    @Test
    void 未清点也可以提前存() {
        assertTrue(NetherrackStoreLogic.shouldStore(2, 6, false, 10));
        assertFalse(NetherrackStoreLogic.shouldStore(10, 6, false, 10));
    }
}
