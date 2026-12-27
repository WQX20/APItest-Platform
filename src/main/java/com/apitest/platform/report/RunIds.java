package com.apitest.platform.report;

import java.security.SecureRandom;

/** 执行记录 ID：时间戳 base36 + 随机后缀，便于按时间排序阅读。 */
final class RunIds {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789";

    private RunIds() {
    }

    static String next() {
        StringBuilder id = new StringBuilder(Long.toString(System.currentTimeMillis(), 36));
        for (int i = 0; i < 4; i++) {
            id.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return id.toString();
    }
}
