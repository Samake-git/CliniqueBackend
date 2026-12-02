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

public interface FactureAbonnementRepository extends JpaRepository<FactureAbonnement, Long> {
    List<FactureAbonnement> findByStructureIdOrderByIdDesc(Long structureId);
    Optional<FactureAbonnement> findByIdAndStructureId(Long id, Long structureId);
    List<FactureAbonnement> findByStructureIdAndStatutAndNatureIn(Long structureId, FactureAbonnement.Statut statut,
                                                                  Collection<FactureAbonnement.Nature> natures);
    List<FactureAbonnement> findByStatutAndNatureAndDateEcheanceBefore(FactureAbonnement.Statut statut,
                                                                       FactureAbonnement.Nature nature, LocalDate date);
    Optional<FactureAbonnement> findFirstByStructureIdAndNatureAndPeriodeDebutAndStatutNot(Long structureId,
        FactureAbonnement.Nature nature, java.time.LocalDate periodeDebut, FactureAbonnement.Statut statut);
    List<FactureAbonnement> findTop200ByOrderByIdDesc();
    List<FactureAbonnement> findTop200ByStatutOrderByIdDesc(FactureAbonnement.Statut statut);
    Optional<FactureAbonnement> findFirstByStructureIdAndStatutAndNatureInOrderByPayeeLeDesc(
        Long structureId, FactureAbonnement.Statut statut, Collection<FactureAbonnement.Nature> natures);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from FactureAbonnement f where f.id = ?1")
    Optional<FactureAbonnement> verrouiller(Long id);
}
