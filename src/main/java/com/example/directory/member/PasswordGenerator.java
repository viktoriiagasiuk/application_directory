package com.example.directory.member;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;

/** Creates temporary passwords that are easy to read aloud or type on a phone, e.g. "k7Qm-xP4t-Rz9a". */
@Component
public class PasswordGenerator {

    // No 0/O, 1/l/I — easy to confuse on a phone screen.
    private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private final SecureRandom random = new SecureRandom();

    public String temporaryPassword() {
        StringBuilder sb = new StringBuilder(14);
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) {
                sb.append('-');
            }
            sb.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
