package Gestion.Clinique.Samake.Caisse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RecuCaisseRepository extends JpaRepository<RecuCaisse, Long> {
    Optional<RecuCaisse> findByReferenceSaisie(String referenceSaisie);

    @Query("select r from RecuCaisse r join fetch r.patient where r.emisLe >= :debut and r.emisLe < :fin order by r.id desc")
    List<RecuCaisse> duJour(@Param("debut") Instant debut, @Param("fin") Instant fin);

    @Query("select r from RecuCaisse r where r.patient.id = :patient order by r.id desc")
    List<RecuCaisse> duPatient(@Param("patient") Long patient);
}
