package Gestion.Clinique.Samake.Depense;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

interface DepenseRecurrenteRepository extends JpaRepository<DepenseRecurrente, Long> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from DepenseRecurrente r where r.id = :id")
    Optional<DepenseRecurrente> verrouiller(@Param("id") Long id);

    List<DepenseRecurrente> findAllByOrderByJourAscLibelleAsc();
}
