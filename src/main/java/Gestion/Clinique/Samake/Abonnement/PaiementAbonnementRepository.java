package Gestion.Clinique.Samake.Abonnement;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaiementAbonnementRepository extends JpaRepository<PaiementAbonnement, Long> {
    java.util.List<PaiementAbonnement> findTop200ByAnomalieIsNotNullOrderByIdDesc();
    Optional<PaiementAbonnement> findByReferenceInterne(String referenceInterne);
    Optional<PaiementAbonnement> findByIdAndStructureId(Long id, Long structureId);
    List<PaiementAbonnement> findByFactureIdOrderByIdDesc(Long factureId);
    List<PaiementAbonnement> findByStructureIdOrderByIdDesc(Long structureId);
    boolean existsByFactureIdAndStatut(Long factureId, PaiementAbonnement.Statut statut);
    List<PaiementAbonnement> findByStatutAndInitieLeBefore(PaiementAbonnement.Statut statut, Instant limite);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaiementAbonnement p where p.id = ?1")
    Optional<PaiementAbonnement> verrouiller(Long id);
}
