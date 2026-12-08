package Gestion.Clinique.Samake.Assurance;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RecouvrementRepository extends JpaRepository<Recouvrement, Long> {
    List<Recouvrement> findByBordereau_IdOrderByIdAsc(Long bordereau);
    List<Recouvrement> findByAnnuleLeIsNull();
    List<Gestion.Clinique.Samake.Repository.ReglementFactureRepository.Encaissement>
        findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(Instant debut, Instant fin);

    @Query("select coalesce(sum(r.montant), 0) from Recouvrement r where r.annuleLe is null")
    long totalEncaissements();
}
