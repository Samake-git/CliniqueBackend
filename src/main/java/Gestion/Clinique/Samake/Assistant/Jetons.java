package Gestion.Clinique.Samake.Assistant;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/** Jetons de confirmation à usage unique : 128 bits aléatoires, comparés en temps constant. */
final class Jetons {
    private static final SecureRandom HASARD = new SecureRandom();

    private Jetons() {}

    static String nouveau() {
        byte[] octets = new byte[16];
        HASARD.nextBytes(octets);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(octets);
    }

    static boolean egaux(String attendu, String recu) {
        if (attendu == null || recu == null) return false;
        return MessageDigest.isEqual(attendu.getBytes(StandardCharsets.UTF_8), recu.getBytes(StandardCharsets.UTF_8));
    }
}
