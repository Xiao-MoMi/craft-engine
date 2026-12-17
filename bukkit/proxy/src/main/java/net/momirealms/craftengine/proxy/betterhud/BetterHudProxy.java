package net.momirealms.craftengine.proxy.betterhud;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

public final class BetterHudProxy {
    private BetterHudProxy() {
    }

    public static String defaultKey(Object keys) {
        return key(keys, "getDefaultKey");
    }

    public static String spaceKey(Object keys) {
        return key(keys, "getSpaceKey");
    }

    public static String imageKey(Object owner) {
        return key(owner, "getImageKey");
    }

    private static String key(Object keys, String method) {
        // 共享代理看不到插件类，直接调用又会重定位返回类型 Key。仅在加载时读取已生成的键。
        try {
            MethodHandle getter = MethodHandles.publicLookup().unreflect(keys.getClass().getMethod(method));
            return getter.invoke(keys).toString();
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("Cannot read BetterHud font key via " + method, e);
        }
    }
}
