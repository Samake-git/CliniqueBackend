package Gestion.Clinique.Samake.HorsLigne;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

public interface RequeteIdempotenteRepository extends JpaRepository<RequeteIdempotente, Long> {
    Optional<RequeteIdempotente> findByCleAndUtilisateurId(String cle, Long utilisateurId);

    @Modifying
    @Transactional
    @Query("delete from RequeteIdempotente r where r.creeLe < :avant")
    int purger(@Param("avant") Instant avant);
}
