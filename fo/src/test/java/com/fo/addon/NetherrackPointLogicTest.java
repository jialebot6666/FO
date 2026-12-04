package com.fo.addon;

import com.fo.addon.utils.NetherrackPointLogic;
import com.fo.addon.utils.NetherrackPointLogic.Offset;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetherrackPointLogicTest {

    @Test
    void 方形螺旋按八格推进() {
        List<Offset> points = NetherrackPointLogic.spiral(9, 8);
        assertEquals(new Offset(0, 0), points.get(0));
        assertEquals(new Offset(8, 0), points.get(1));
        assertEquals(new Offset(8, 8), points.get(2));
        assertEquals(new Offset(0, 8), points.get(3));
        assertEquals(new Offset(-8, 8), points.get(4));
        assertEquals(new Offset(-8, 0), points.get(5));
        assertEquals(new Offset(-8, -8), points.get(6));
        assertEquals(new Offset(0, -8), points.get(7));
        assertEquals(new Offset(8, -8), points.get(8));
    }

    @Test
    void 空表与单点() {
        assertTrue(NetherrackPointLogic.spiral(0, 8).isEmpty());
        assertEquals(List.of(new Offset(0, 0)), NetherrackPointLogic.spiral(1, 8));
    }

    @Test
    void 间距为一时的螺旋() {
        List<Offset> points = NetherrackPointLogic.spiral(5, 1);
        assertEquals(new Offset(0, 0), points.get(0));
        assertEquals(new Offset(1, 0), points.get(1));
        assertEquals(new Offset(1, 1), points.get(2));
        assertEquals(new Offset(0, 1), points.get(3));
        assertEquals(new Offset(-1, 1), points.get(4));
    }

    @Test
    void 点有效性四项全满足() {
        assertTrue(NetherrackPointLogic.isValidPoint(true, true, true, true));
        assertFalse(NetherrackPointLogic.isValidPoint(false, true, true, true));
        assertFalse(NetherrackPointLogic.isValidPoint(true, false, true, true));
        assertFalse(NetherrackPointLogic.isValidPoint(true, true, false, true));
        assertFalse(NetherrackPointLogic.isValidPoint(true, true, true, false));
    }
}
