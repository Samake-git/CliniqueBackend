package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface BordereauRepository extends JpaRepository<Bordereau, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Bordereau b where b.id = :id")
    Optional<Bordereau> verrouiller(@Param("id") Long id);

    @Query("select b from Bordereau b join fetch b.organisme order by b.creeLe desc, b.id desc")
    List<Bordereau> tous();

    long countByNumeroStartingWith(String prefixe);
}
