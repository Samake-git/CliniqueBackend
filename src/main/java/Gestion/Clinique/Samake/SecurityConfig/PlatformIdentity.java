package Gestion.Clinique.Samake.SecurityConfig;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class PlatformIdentity {
    private final String email;
    private final String hash;
    private final PasswordEncoder encoder;
    public PlatformIdentity(@Value("${keneyaso.platform.email:}") String email,
                            @Value("${keneyaso.platform.password-hash:}") String hash) {
        this.email = email;
        this.hash = hash;
        this.encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
    }
    public PlatformPrincipal authenticate(String email, String password) {
        return enabled() && this.email.equalsIgnoreCase(email) && password != null && encoder.matches(password, hash)
            ? new PlatformPrincipal(this.email) : null;
    }
    public PlatformPrincipal resolve(String subject) {
        return enabled() && ("plateforme:" + email).equals(subject) ? new PlatformPrincipal(email) : null;
    }
    private boolean enabled() { return !email.isBlank() && !hash.isBlank(); }
}
