package Gestion.Clinique.Samake.Hospitalisation;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReglementSejourRepository extends JpaRepository<ReglementSejour, Long> {
    List<ReglementSejour> findBySejour_IdOrderByIdAsc(Long sejourId);
    List<ReglementSejour> findBySejour_IdInOrderByIdAsc(Collection<Long> sejours);

    /** Règlement passé par la caisse centrale (référence dérivée du reçu). */
    java.util.Optional<ReglementSejour> findFirstByReferenceSaisie(String referenceSaisie);
    List<Gestion.Clinique.Samake.Repository.ReglementFactureRepository.Encaissement>
        findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(Instant debut, Instant fin);

    @Query("select coalesce(sum(r.montant), 0) from ReglementSejour r where r.annuleLe is null")
    long totalEncaissements();
}
