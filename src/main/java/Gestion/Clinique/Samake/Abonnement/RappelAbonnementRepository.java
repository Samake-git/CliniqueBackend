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

public interface RappelAbonnementRepository extends JpaRepository<RappelAbonnement, Long> {
    boolean existsByStructureIdAndEcheanceAndPalier(Long structureId, LocalDate echeance, int palier);
    List<RappelAbonnement> findTop10ByStructureIdOrderByIdDesc(Long structureId);
}
