package com.aaharya.platformservice;

import java.security.SecureRandom;
import java.util.HexFormat;

final class Ids {
    private static final SecureRandom RANDOM = new SecureRandom();
    private Ids() {}
    static String create() {
        byte[] bytes = new byte[12];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
