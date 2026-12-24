package Gestion.Clinique.Samake.Caisse;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PrestationCaisseRepository extends JpaRepository<PrestationCaisse, Long> {
    Optional<PrestationCaisse> findBySource(String source);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PrestationCaisse p where p.id = :id")
    Optional<PrestationCaisse> verrouiller(@Param("id") Long id);

    /** Prestations non annulées qui ne sont pas encore entièrement réglées. */
    @Query("""
            select p from PrestationCaisse p where p.annuleLe is null and (:patient is null or p.patient.id = :patient) and p.montant >
              (select coalesce(sum(r.montant), 0) from ReglementPrestation r where r.prestation = p and r.annuleLe is null)
            order by p.creeLe asc""")
    List<PrestationCaisse> aRegler(@Param("patient") Long patient);

    List<PrestationCaisse> findByPatient_IdOrderByCreeLeDesc(Long patientId);
}
