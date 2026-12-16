package Gestion.Clinique.Samake.SecurityConfig;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;

/** TOTP RFC 6238 avec un secret Base32 issu d'un authentificateur. */
final class CodePlateforme {
    private final byte[] cle;
    private long dernierPas = Long.MIN_VALUE;

    CodePlateforme(String secret) {
        String base32 = secret.strip().toUpperCase(Locale.ROOT);
        if (base32.isEmpty()) {
            cle = new byte[0];
            return;
        }
        if (!base32.matches("[A-Z2-7]{32,128}")) {
            throw new IllegalArgumentException("KENEYASO_PLATFORM_TOTP_SECRET doit être une clé Base32 d'au moins 32 caractères.");
        }
        cle = new byte[base32.length() * 5 / 8];
        int bits = 0, tampon = 0, position = 0;
        for (char c : base32.toCharArray()) {
            tampon = (tampon << 5) | (c >= 'A' && c <= 'Z' ? c - 'A' : c - '2' + 26);
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                cle[position++] = (byte) (tampon >> bits);
                tampon &= (1 << bits) - 1;
            }
        }
    }

    String version() { return Base64.getEncoder().encodeToString(cle); }

    synchronized boolean accepter(String code, Instant maintenant) {
        if (cle.length == 0 || code == null || !code.matches("[0-9]{6}")) return false;
        long pas = maintenant.getEpochSecond() / 30;
        for (long candidat = pas - 1; candidat <= pas + 1; candidat++) {
            if (candidat > dernierPas && MessageDigest.isEqual(calculer(cle, candidat).getBytes(StandardCharsets.US_ASCII),
                    code.getBytes(StandardCharsets.US_ASCII))) {
                dernierPas = candidat;
                return true;
            }
        }
        return false;
    }

    static String calculer(byte[] cle, long pas) {
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(cle, "HmacSHA1"));
            byte[] empreinte = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(pas).array());
            int decalage = empreinte[empreinte.length - 1] & 0xf;
            int code = ByteBuffer.wrap(empreinte, decalage, Integer.BYTES).getInt() & 0x7fffffff;
            return String.format(Locale.ROOT, "%06d", code % 1_000_000);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Impossible de vérifier le code de connexion.", e);
        }
    }
}
