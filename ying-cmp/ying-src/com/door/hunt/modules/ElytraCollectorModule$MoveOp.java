/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  java.lang.runtime.ObjectMethods
 */
package com.door.hunt.modules;

import java.lang.invoke.MethodHandle;
import java.lang.runtime.ObjectMethods;

private record ElytraCollectorModule.MoveOp(int h, int i) {
    public final String toString() {
        return ObjectMethods.bootstrap("toString", new MethodHandle[]{ElytraCollectorModule.MoveOp.class, "source;target", "h", "i"}, this);
    }

    public final int hashCode() {
        return (int)ObjectMethods.bootstrap("hashCode", new MethodHandle[]{ElytraCollectorModule.MoveOp.class, "source;target", "h", "i"}, this);
    }

    public final boolean equals(Object o) {
        return (boolean)ObjectMethods.bootstrap("equals", new MethodHandle[]{ElytraCollectorModule.MoveOp.class, "source;target", "h", "i"}, this, o);
    }
}
