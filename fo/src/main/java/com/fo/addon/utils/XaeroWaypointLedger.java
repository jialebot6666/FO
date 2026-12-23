package com.fo.addon.utils;

import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Xaero 航点台账：只记录本模块写成功的航点，关闭模块时按 scope 精确清理。
 *
 * <p>scope = 服务器地址（单人则「单人:主世界种子」）+ 维度。带上服务器和维度后，
 * 切服/切维度/换单人存档再关模块，不会把当前世界同坐标的航点误删。
 *
 * <p><b>线程约束</b>：只在客户端线程（渲染线程）访问。写入发生在 {@code mc.execute(...)}，
 * 清理发生在模块的 {@code onDeactivate()}，二者都在客户端线程，不需要额外加锁。
 */
public final class XaeroWaypointLedger {

    /** 删除一条航点；返回是否真的删掉。 */
    @FunctionalInterface
    public interface Remover {
        boolean remove(int x, int z);
    }

    public record Entry(int x, int z, String scope) {
    }

    private final Set<Entry> entries = new LinkedHashSet<>();

    /**
     * 记录一个写成功的航点。
     *
     * @return 是否新记入（同 scope 同坐标重复记录返回 false）
     */
    public boolean record(int x, int z, String scope) {
        if (scope == null || scope.isEmpty()) {
            return false;
        }
        return entries.add(new Entry(x, z, scope));
    }

    /**
     * 清理指定 scope 的全部航点。
     *
     * <p>无论 remover 是否删成功，对应台账条目都会移除：模块已经关闭，留着也无法重试；
     * 只有 remover 返回 true 才计入返回值，方便聊天里报「实际删掉几个」。
     *
     * @return 真正删掉的数量
     */
    public int clearScope(String scope, Remover remover) {
        if (scope == null || scope.isEmpty() || remover == null) {
            return 0;
        }
        int removed = 0;
        Iterator<Entry> it = entries.iterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            if (!entry.scope().equals(scope)) {
                continue;
            }
            if (remover.remove(entry.x(), entry.z())) {
                removed++;
            }
            it.remove();
        }
        return removed;
    }

    public int size() {
        return entries.size();
    }
}
