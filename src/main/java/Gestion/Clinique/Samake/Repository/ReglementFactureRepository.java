package Gestion.Clinique.Samake.Repository;

import Gestion.Clinique.Samake.Model.ReglementFacture;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.time.Instant;
import java.util.List;

public interface ReglementFactureRepository extends JpaRepository<ReglementFacture, Long> {
    interface Encaissement {
        Instant getDatePaiement();
        long getMontant();
    }

    List<Encaissement> findByAnnuleLeIsNullAndDatePaiementGreaterThanEqualAndDatePaiementLessThan(
            Instant debut, Instant fin);
    List<ReglementFacture> findByFacture_IdOrderByIdAsc(Long factureId);
    List<ReglementFacture> findByFacture_IdInOrderByIdAsc(java.util.Collection<Long> factures);

    /** Règlement passé par la caisse centrale (référence dérivée du reçu). */
    java.util.Optional<ReglementFacture> findFirstByReferenceSaisie(String referenceSaisie);

    @Query("select coalesce(sum(r.montant), 0) from ReglementFacture r where r.annuleLe is null")
    long totalEncaissements();
}
