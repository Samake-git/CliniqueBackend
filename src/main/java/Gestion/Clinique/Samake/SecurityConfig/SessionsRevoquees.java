package Gestion.Clinique.Samake.SecurityConfig;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.time.Instant;

public interface SessionsRevoquees extends JpaRepository<SessionRevoquee, String> {
    @Modifying
    @Query("delete from SessionRevoquee s where s.expiration <= :maintenant")
    void purger(Instant maintenant);
}
