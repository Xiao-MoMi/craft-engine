package net.momirealms.craftengine.proxy.betterhud;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

public final class BetterHudProxy {
    private BetterHudProxy() {
    }

    public static <T> String defaultKey(Class<T> api, T instance) {
        // 共享代理看不到插件类，直接调用又会重定位返回类型 Key。仅在构建混淆包时按 API 自身的类加载器解析。
        try {
            MethodHandle getter = MethodHandles.publicLookup().unreflect(api.getMethod("getDefaultKey"));
            return getter.invoke(instance).toString();
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("Cannot read the BetterHud default font key", e);
        }
    }
}
