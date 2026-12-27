package net.momirealms.craftengine.proxy.minecraft.commands.suggestions;

import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.momirealms.sparrow.reflection.proxy.ASMProxyFactory;
import net.momirealms.sparrow.reflection.proxy.annotation.MethodInvoker;
import net.momirealms.sparrow.reflection.proxy.annotation.ReflectionProxy;
import net.momirealms.sparrow.reflection.proxy.annotation.Type;

@ReflectionProxy(name = "net.minecraft.commands.suggestions.SuggestionProviders", activeIf = "min_version=26.4 && !has_patch=paper")
public interface SuggestionProvidersProxy {
    SuggestionProvidersProxy INSTANCE = ASMProxyFactory.create(SuggestionProvidersProxy.class);

    @MethodInvoker(name = "serverOnly", isStatic = true)
    SuggestionProvider<Object> serverOnly(@Type(name = "net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion") Object provider);
}
