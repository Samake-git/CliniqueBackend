package Gestion.Clinique.Samake.SecurityConfig;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class PlatformIdentity {
    private final String email;
    private final String hash;
    private final PasswordEncoder encoder;
    private final CodePlateforme secondFacteur;
    public PlatformIdentity(@Value("${keneyaso.platform.email:}") String email,
                            @Value("${keneyaso.platform.password-hash:}") String hash,
                            @Value("${keneyaso.platform.totp-secret:}") String secret) {
        this.email = email;
        this.hash = hash;
        this.encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
        this.secondFacteur = new CodePlateforme(secret);
    }
    public PlatformPrincipal authenticate(String email, String password, String code) {
        return enabled() && this.email.equalsIgnoreCase(email) && password != null && encoder.matches(password, hash)
            && secondFacteur.accepter(code, java.time.Instant.now()) ? principal() : null;
    }
    public PlatformPrincipal resolve(String subject) {
        return enabled() && ("plateforme:" + email).equals(subject) ? principal() : null;
    }
    private PlatformPrincipal principal() {
        var principal = new PlatformPrincipal(email);
        principal.setPassword(hash + ':' + secondFacteur.version());
        return principal;
    }
    private boolean enabled() { return !email.isBlank() && !hash.isBlank() && !secondFacteur.version().isEmpty(); }
}
