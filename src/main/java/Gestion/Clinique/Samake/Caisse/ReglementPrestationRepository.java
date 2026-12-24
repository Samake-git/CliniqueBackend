package Gestion.Clinique.Samake.Caisse;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ReglementPrestationRepository extends JpaRepository<ReglementPrestation, Long> {
    List<ReglementPrestation> findByPrestation_IdOrderByIdAsc(Long prestationId);
    List<ReglementPrestation> findByPrestation_IdInAndAnnuleLeIsNull(java.util.Collection<Long> ids);

    Optional<ReglementPrestation> findFirstByReferenceSaisie(String referenceSaisie);

    List<Gestion.Clinique.Samake.Repository.ReglementFactureRepository.Encaissement>
        findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(Instant debut, Instant fin);

    @Query("select coalesce(sum(r.montant), 0) from ReglementPrestation r where r.annuleLe is null")
    long totalEncaissements();
}
