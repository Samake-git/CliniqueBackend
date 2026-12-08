package Gestion.Clinique.Samake.Maternite;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AccouchementRepository extends JpaRepository<Accouchement, Long> {
    Optional<Accouchement> findByGrossesse_Id(Long grossesse);

    List<Accouchement> findByGrossesse_IdIn(Collection<Long> grossesses);

    @Query("select a from Accouchement a where a.survenuLe >= :debut and a.survenuLe < :fin")
    List<Accouchement> entre(@Param("debut") Instant debut, @Param("fin") Instant fin);
}
