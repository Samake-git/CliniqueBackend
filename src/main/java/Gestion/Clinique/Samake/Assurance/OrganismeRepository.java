package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrganismeRepository extends JpaRepository<Organisme, Long> {
    List<Organisme> findAllByOrderByNomAscIdAsc();
}
