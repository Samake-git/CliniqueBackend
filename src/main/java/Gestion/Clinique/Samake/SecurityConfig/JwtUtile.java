package Gestion.Clinique.Samake.SecurityConfig;


import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import Gestion.Clinique.Samake.Model.Utilisateur;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtUtile {

    private final SecretKey cle;
    private final SessionsRevoquees sessions;
    /** Un seul lecteur de jetons pour toute l'application : il ne garde aucun état et sert à chaque demande. */
    private final JwtParser lecteur;

    public JwtUtile(@Value("${keneyaso.jwt.secret}") String secret, SessionsRevoquees sessions) {
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("KENEYASO_JWT_SECRET doit être une clé en base64.");
        }
        if (keyBytes.length < 32) {
            throw new IllegalStateException("KENEYASO_JWT_SECRET doit contenir au moins 32 octets après décodage.");
        }
        this.cle = new SecretKeySpec(keyBytes, "HmacSHA256");
        this.sessions = sessions;
        this.lecteur = Jwts.parser().verifyWith(cle).build();
    }

    public String generateToken(Utilisateur compte) {
        Instant maintenant = Instant.now();
        return Jwts.builder()
                .claim("structure", compte.getTenantId())
                .claim("version", version(compte))
                .claim("usage", usage(compte))
                .id(UUID.randomUUID().toString())
                .subject(compte.getUsername())
                .issuedAt(Date.from(maintenant))
                .expiration(Date.from(maintenant.plus(duree(compte))))
                .signWith(cle)
                .compact();
    }

    static Duration duree(Utilisateur compte) {
        if (compte.doitChangerMotDePasse()) return Duration.ofMinutes(15);
        return compte instanceof PlatformPrincipal ? Duration.ofMinutes(30) : Duration.ofHours(2);
    }

    /** Contenu d'un jeton dont la signature et la date sont bonnes ; une exception sinon. */
    public Claims lire(String token) {
        return lecteur.parseSignedClaims(token).getPayload();
    }

    /** Le jeton déjà lu appartient-il toujours à ce compte (même structure, même mot de passe, session non fermée) ? */
    public boolean isTokenValid(Claims claims, Utilisateur compte) {
        Number structure = claims.get("structure", Number.class);
        String version = claims.get("version", String.class);
        return claims.getId() != null && claims.getExpiration() != null
                && structure != null && compte.getTenantId() != null && structure.longValue() == compte.getTenantId()
                && compte.getUsername().equals(claims.getSubject()) && usage(compte).equals(claims.get("usage"))
                && version != null && MessageDigest.isEqual(version(compte).getBytes(StandardCharsets.UTF_8),
                        version.getBytes(StandardCharsets.UTF_8)) && !sessions.existsById(claims.getId());
    }

    @Transactional
    public void revoquer(String token) {
        Claims claims = lire(token);
        sessions.purger(Instant.now());
        sessions.save(new SessionRevoquee(claims.getId(), claims.getExpiration().toInstant()));
    }

    private static String usage(Utilisateur compte) {
        return compte.doitChangerMotDePasse() ? "initialisation" : "session";
    }

    /** Empreinte à clé : le changement de mot de passe invalide tous les anciens jetons. */
    private String version(Utilisateur compte) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(cle);
            String contexte = "keneyaso-session\n" + compte.getId() + "\n" + compte.getUsername() + "\n" + compte.getPassword();
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(contexte.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Impossible de vérifier la session.", e);
        }
    }
}
