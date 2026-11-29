package jp.splatoon.integration.placeholder;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OptionalDependencyBoundaryTest {

    @Test
    void pluginEntryPointLoadsWhenPlaceholderApiClassesAreUnavailable() throws Exception {
        URL[] classPath = Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
                .map(File::new)
                .map(File::toURI)
                .map(uri -> {
                    try {
                        return uri.toURL();
                    } catch (Exception ex) {
                        throw new IllegalStateException(ex);
                    }
                })
                .toArray(URL[]::new);

        try (URLClassLoader loader = new URLClassLoader(classPath, ClassLoader.getPlatformClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("me.clip.placeholderapi.")) {
                    throw new ClassNotFoundException("PlaceholderAPI intentionally hidden for test");
                }
                return super.loadClass(name, resolve);
            }
        }) {
            Class<?> pluginClass = Class.forName("jp.splatoon.SplatoonPlugin", false, loader);
            assertEquals("jp.splatoon.SplatoonPlugin", pluginClass.getName());
        }
    }
}
