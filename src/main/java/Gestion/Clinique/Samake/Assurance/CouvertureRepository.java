package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CouvertureRepository extends JpaRepository<Couverture, Long> {
    @Query("select c from Couverture c join fetch c.convention v join fetch v.organisme where c.patient.id = :patient order by c.id desc")
    List<Couverture> duPatient(@Param("patient") Long patient);
}
