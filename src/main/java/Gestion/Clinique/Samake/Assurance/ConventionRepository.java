package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ConventionRepository extends JpaRepository<Convention, Long> {
    @Query("select c from Convention c join fetch c.organisme order by c.organisme.nom, c.nom, c.id")
    List<Convention> toutes();
}
