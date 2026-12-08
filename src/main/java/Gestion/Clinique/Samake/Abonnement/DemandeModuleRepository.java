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

public interface DemandeModuleRepository extends JpaRepository<DemandeModule, Long> {
    List<DemandeModule> findByStructureIdOrderByIdDesc(Long structureId);
    List<DemandeModule> findByStructureIdAndStatutIn(Long structureId, Collection<DemandeModule.Statut> statuts);
    Optional<DemandeModule> findByIdAndStructureId(Long id, Long structureId);
    Optional<DemandeModule> findByFactureId(Long factureId);
    List<DemandeModule> findByStatutAndDateEffetLessThanEqual(DemandeModule.Statut statut, LocalDate date);
}
