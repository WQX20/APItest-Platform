package com.apitest.platform.support;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** 统一读取 classpath: 或磁盘上的文本文件，供 OpenAPI 与用例加载器复用。 */
public final class Locations {

    private static final String CLASSPATH_PREFIX = "classpath:";

    private Locations() {
    }

    public static String readText(String location) throws IOException {
        if (location == null || location.isBlank()) {
            throw new IOException("文件位置不能为空");
        }
        if (location.startsWith(CLASSPATH_PREFIX)) {
            String name = location.substring(CLASSPATH_PREFIX.length());
            ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
            if (classLoader == null) {
                classLoader = Locations.class.getClassLoader();
            }
            try (InputStream in = classLoader.getResourceAsStream(name)) {
                if (in == null) {
                    throw new IOException("classpath 中找不到文件: " + name);
                }
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        Path path = Path.of(location);
        if (!Files.isReadable(path)) {
            throw new IOException("文件不存在或不可读: " + location);
        }
        return Files.readString(path, StandardCharsets.UTF_8);
    }
}
